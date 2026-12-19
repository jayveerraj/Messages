package com.jayveerraj.messages.mms

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Telephony
import android.provider.Telephony.Mms
import android.telephony.SmsManager
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.jayveerraj.messages.app
import com.jayveerraj.messages.data.HeldKind
import com.jayveerraj.messages.notify.Notifications
import com.jayveerraj.messages.sms.Incoming
import com.jayveerraj.messages.sms.SmsSender
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.random.Random

/** Files Android's MMS service reads PDUs from and writes downloads to. */
object MmsFiles {
    fun authority(context: Context) = "${context.packageName}.mmsfiles"

    fun newFile(context: Context, prefix: String): Pair<File, Uri> {
        val dir = File(context.cacheDir, "mms").apply { mkdirs() }
        val file = File(dir, "$prefix-${System.currentTimeMillis()}-${Random.nextInt(1_000_000)}.pdu")
        file.createNewFile()
        return file to FileProvider.getUriForFile(context, authority(context), file)
    }
}

/** Sends MMS: pictures, files and group messages. */
class MmsSender(private val context: Context) {
    private val mmsStore = MmsStore(context)

    /** Stores and sends an MMS; false when it couldn't be handed to Android. */
    fun send(recipients: List<String>, text: String, subId: Int, attachments: List<Uri>, subject: String? = null): Boolean {
        val maxSize = maxMessageSize(subId)
        val media = attachments.mapNotNull { readAttachment(it, maxSize / maxOf(1, attachments.size)) }
        val parts = buildParts(text, media)
        val transactionId = "T" + java.lang.Long.toHexString(System.currentTimeMillis()) + Random.nextInt(0x1000).toString(16)
        val uri = mmsStore.insertOutgoing(recipients, parts, subId, transactionId, subject) ?: return false
        return dispatch(uri, recipients, parts, subId, transactionId, subject)
    }

    /** Sends a failed MMS again, from what the store kept of it. */
    fun retry(uri: Uri, recipients: List<String>, subId: Int): Boolean {
        val id = uri.lastPathSegment?.toLongOrNull() ?: return false
        val stored = context.app.store.mmsParts(id)
        val parts = stored.filterNot { it.isSmil }.mapNotNull { part ->
            val data = if (part.isText) part.text.orEmpty().toByteArray() else
                runCatching { context.contentResolver.openInputStream(part.uri)?.use { it.readBytes() } }.getOrNull() ?: return@mapNotNull null
            PduPart(part.contentType, data, part.name ?: "part", contentId = part.name ?: "part${part.id}", contentLocation = part.name, charset = if (part.isText) MmsPdu.CHARSET_UTF8 else null)
        }
        val withSmil = listOf(smil(parts)) + parts
        context.app.store.setMmsBox(uri, Mms.MESSAGE_BOX_OUTBOX)
        val transactionId = "T" + java.lang.Long.toHexString(System.currentTimeMillis())
        return dispatch(uri, recipients, withSmil, subId, transactionId, null)
    }

    private fun dispatch(uri: Uri, recipients: List<String>, parts: List<PduPart>, subId: Int, transactionId: String, subject: String?): Boolean {
        return try {
            val pdu = PduWriter.sendReq(transactionId, recipients, subject, parts)
            val (file, fileUri) = MmsFiles.newFile(context, "send")
            file.writeBytes(pdu)
            val sent = PendingIntent.getBroadcast(
                context, 0,
                Intent(MmsSentReceiver.ACTION, uri, context, MmsSentReceiver::class.java).putExtra(MmsSentReceiver.EXTRA_FILE, file.absolutePath),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            SmsSender.manager(context, subId).sendMultimediaMessage(context, fileUri, null, null, sent)
            true
        } catch (_: RuntimeException) {
            context.app.store.setMmsBox(uri, Mms.MESSAGE_BOX_FAILED)
            false
        }
    }

    private class Media(val contentType: String, val name: String, val data: ByteArray)

    private fun buildParts(text: String, media: List<Media>): List<PduPart> {
        val parts = mutableListOf<PduPart>()
        media.forEachIndexed { i, m ->
            val name = m.name.ifBlank { "file$i" }
            parts += PduPart(m.contentType, m.data, name, contentId = name, contentLocation = name)
        }
        if (text.isNotBlank()) {
            parts += PduPart("text/plain", text.toByteArray(Charsets.UTF_8), "text.txt", contentId = "text", contentLocation = "text.txt", charset = MmsPdu.CHARSET_UTF8)
        }
        return listOf(smil(parts)) + parts
    }

    /** The SMIL layout: each picture on its own slide with the text below the last one. */
    private fun smil(parts: List<PduPart>): PduPart {
        val body = StringBuilder()
        val text = parts.firstOrNull { it.contentType == "text/plain" }
        val media = parts.filter { it.contentType != "text/plain" }
        if (media.isEmpty() && text != null) body.append("<par dur=\"5000ms\"><text src=\"${text.contentLocation}\" region=\"Text\"/></par>")
        media.forEachIndexed { i, part ->
            val tag = when {
                part.contentType.startsWith("image/") -> "img"
                part.contentType.startsWith("video/") -> "video"
                part.contentType.startsWith("audio/") -> "audio"
                else -> "ref"
            }
            body.append("<par dur=\"5000ms\"><$tag src=\"${part.contentLocation}\" region=\"Image\"/>")
            if (i == media.lastIndex && text != null) body.append("<text src=\"${text.contentLocation}\" region=\"Text\"/>")
            body.append("</par>")
        }
        val smil = "<smil><head><layout><root-layout/>" +
            "<region id=\"Image\" fit=\"meet\" top=\"0\" left=\"0\" height=\"80%\" width=\"100%\"/>" +
            "<region id=\"Text\" top=\"80%\" left=\"0\" height=\"20%\" width=\"100%\"/>" +
            "</layout></head><body>$body</body></smil>"
        return PduPart("application/smil", smil.toByteArray(Charsets.UTF_8), "smil.xml", contentId = "smil", contentLocation = "smil.xml")
    }

    /** Reads an attachment, shrinking pictures until they fit [maxBytes]; null when it can't be read. */
    private fun readAttachment(uri: Uri, maxBytes: Int): Media? = runCatching {
        val resolver = context.contentResolver
        val type = resolver.getType(uri) ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(MimeTypeMap.getFileExtensionFromUrl(uri.toString())) ?: "application/octet-stream"
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment ?: "file"
        val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(40)
        val raw = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (type.startsWith("image/") && type != "image/gif" && raw.size > maxBytes) {
            val jpeg = shrink(uri, raw, maxBytes) ?: return null
            Media("image/jpeg", safeName.substringBeforeLast('.') + ".jpg", jpeg)
        } else {
            Media(type, safeName, raw)
        }
    }.getOrNull()

    private fun shrink(uri: Uri, raw: ByteArray, maxBytes: Int): ByteArray? {
        var bitmap: Bitmap = runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > MAX_SIDE) {
                    val scale = MAX_SIDE.toFloat() / longest
                    decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull() ?: BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return null
        var quality = 85
        while (true) {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (out.size() <= maxBytes || (quality <= 30 && bitmap.width <= 320)) return out.toByteArray()
            if (quality > 40) quality -= 15 else {
                bitmap = Bitmap.createScaledBitmap(bitmap, bitmap.width * 3 / 4, bitmap.height * 3 / 4, true)
            }
        }
    }

    private fun maxMessageSize(subId: Int): Int = runCatching {
        SmsSender.manager(context, subId).carrierConfigValues.getInt(SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE, DEFAULT_MAX)
    }.getOrDefault(DEFAULT_MAX).let { if (it <= 0) DEFAULT_MAX else it } - 8 * 1024

    private companion object {
        const val DEFAULT_MAX = 300 * 1024
        const val MAX_SIDE = 1600
    }
}

/** Android's answer for a sent MMS. */
class MmsSentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val uri = intent.data ?: return
        val ok = resultCode == Activity.RESULT_OK
        val response = intent.getByteArrayExtra(SmsManager.EXTRA_MMS_DATA)
        val pending = goAsync()
        context.app.io {
            try {
                intent.getStringExtra(EXTRA_FILE)?.let { File(it).delete() }
                val conf = response?.let { runCatching { PduParser(it).parse() as? Pdu.SendConf }.getOrNull() }
                val store = context.app.store
                if (ok && (conf == null || conf.responseStatus == MmsPdu.RESPONSE_OK)) {
                    store.setMmsBox(uri, Mms.MESSAGE_BOX_SENT, conf?.messageId)
                } else {
                    store.setMmsBox(uri, Mms.MESSAGE_BOX_FAILED)
                    store.message(uri)?.let { Notifications.showFailed(context, it) }
                }
                store.changed()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION = "com.jayveerraj.messages.action.MMS_SENT"
        const val EXTRA_FILE = "file"
    }
}

/** MMS announcements, delivered only to the default SMS app (WAP_PUSH_DELIVER). */
class MmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        val data = intent.getByteArrayExtra("data") ?: return
        val subId = intent.getIntExtra("subscription", -1)
        val pending = goAsync()
        context.app.io {
            try {
                val pdu = runCatching { PduParser(data).parse() }.getOrNull()
                if (pdu is Pdu.NotificationInd) MmsDownloads.announced(context, pdu, subId)
            } finally {
                pending.finish()
            }
        }
    }
}

object MmsDownloads {
    fun announced(context: Context, ind: Pdu.NotificationInd, subId: Int) {
        val app = context.app
        val mmsStore = MmsStore(context)
        if (mmsStore.hasNotification(ind.contentLocation)) return
        val from = ind.from.orEmpty()
        val delivery = Incoming.screen(context, from, ind.subject.orEmpty(), System.currentTimeMillis(), subId)
        if (delivery == Incoming.Delivery.BLOCKED) {
            app.store.changed()
            return
        }
        val uri = mmsStore.insertNotification(ind, subId) ?: return
        app.store.changed()
        if (app.settings.current.autoDownloadMms) {
            download(context, uri, ind.contentLocation, ind.transactionId, subId, silent = delivery == Incoming.Delivery.SILENT)
        } else {
            app.store.message(uri)?.let { Incoming.afterReceived(context, it.threadId, delivery) }
        }
    }

    /** Asks Android to download an announced MMS; [MmsDownloadedReceiver] stores it. */
    fun download(context: Context, notificationUri: Uri, contentLocation: String, transactionId: String?, subId: Int, silent: Boolean = false): Boolean = try {
        val (file, fileUri) = MmsFiles.newFile(context, "download")
        val intent = Intent(MmsDownloadedReceiver.ACTION, notificationUri, context, MmsDownloadedReceiver::class.java)
            .putExtra(MmsDownloadedReceiver.EXTRA_FILE, file.absolutePath)
            .putExtra(MmsDownloadedReceiver.EXTRA_LOCATION, contentLocation)
            .putExtra(MmsDownloadedReceiver.EXTRA_TRANSACTION, transactionId)
            .putExtra(MmsDownloadedReceiver.EXTRA_SUB, subId)
            .putExtra(MmsDownloadedReceiver.EXTRA_SILENT, silent)
        val downloaded = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        SmsSender.manager(context, subId).downloadMultimediaMessage(context, contentLocation, fileUri, null, downloaded)
        true
    } catch (_: RuntimeException) {
        false
    }

    /** Downloads an MMS the user tapped in a conversation. */
    fun retry(context: Context, notificationUri: Uri): Boolean {
        val (location, transaction, subId) = MmsStore(context).notificationInfo(notificationUri) ?: return false
        if (location.isBlank()) return false
        return download(context, notificationUri, location, transaction, subId)
    }
}

/** A finished MMS download: stores the message in place of its announcement and notifies. */
class MmsDownloadedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val notificationUri = intent.data ?: return
        val ok = resultCode == Activity.RESULT_OK
        val pending = goAsync()
        context.app.io {
            try {
                handle(context, intent, notificationUri, ok)
            } finally {
                pending.finish()
            }
        }
    }

    private fun handle(context: Context, intent: Intent, notificationUri: Uri, ok: Boolean) {
        val app = context.app
        val file = intent.getStringExtra(EXTRA_FILE)?.let(::File)
        val bytes = file?.takeIf { ok && it.exists() }?.readBytes()
        file?.delete()
        val subId = intent.getIntExtra(EXTRA_SUB, -1)
        val conf = bytes?.let { runCatching { PduParser(it).parse() as? Pdu.RetrieveConf }.getOrNull() }
        if (conf == null) {
            // The announcement stays, so the message can be downloaded later from the conversation.
            app.store.message(notificationUri)?.let { Incoming.afterReceived(context, it.threadId, Incoming.Delivery.NOTIFY) }
            app.store.changed()
            return
        }
        val mmsStore = MmsStore(context)
        val location = intent.getStringExtra(EXTRA_LOCATION)
        val text = conf.parts.filter { it.contentType.startsWith("text/plain") }.joinToString("\n") { it.text }
        val word = app.settings.current.blockedWordIn(text + " " + conf.subject.orEmpty())
        if (word != null) {
            mmsStore.delete(notificationUri)
            app.held.add(HeldKind.BLOCKED, conf.from.orEmpty(), text, System.currentTimeMillis(), Telephony.Sms.MESSAGE_TYPE_INBOX, subId, "word:$word")
            app.spamWall.log(conf.from.orEmpty(), "Blocked word: $word")
        } else {
            val stored = mmsStore.insertReceived(conf, subId, location)
            if (stored != null) mmsStore.delete(notificationUri)
            val silent = intent.getBooleanExtra(EXTRA_SILENT, false)
            stored?.let { (_, threadId) -> Incoming.afterReceived(context, threadId, if (silent) Incoming.Delivery.SILENT else Incoming.Delivery.NOTIFY) }
        }
        app.store.changed()
        // Tells the server the message arrived, so it doesn't announce it again.
        val transaction = intent.getStringExtra(EXTRA_TRANSACTION) ?: conf.transactionId
        if (transaction != null) runCatching {
            val (respFile, respUri) = MmsFiles.newFile(context, "notifyresp")
            respFile.writeBytes(PduWriter.notifyResp(transaction))
            SmsSender.manager(context, subId).sendMultimediaMessage(context, respUri, null, null, null)
        }
    }

    companion object {
        const val ACTION = "com.jayveerraj.messages.action.MMS_DOWNLOADED"
        const val EXTRA_FILE = "file"
        const val EXTRA_LOCATION = "location"
        const val EXTRA_TRANSACTION = "transaction"
        const val EXTRA_SUB = "sub"
        const val EXTRA_SILENT = "silent"
    }
}
