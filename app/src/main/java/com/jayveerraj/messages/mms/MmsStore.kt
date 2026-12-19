package com.jayveerraj.messages.mms

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.Telephony.Mms
import android.telephony.SubscriptionManager
import com.jayveerraj.messages.app
import com.jayveerraj.messages.data.Addresses
import com.jayveerraj.messages.data.MessageStore

/** Writes MMS into the system store: received ones, sent ones and announced-but-not-downloaded ones. */
class MmsStore(private val context: Context) {
    private val resolver = context.contentResolver

    /** Stores the announcement of an MMS, shown as "tap to download" until it's downloaded. */
    fun insertNotification(ind: Pdu.NotificationInd, subId: Int): Uri? {
        val from = ind.from.orEmpty()
        val values = ContentValues().apply {
            put(Mms.THREAD_ID, context.app.store.threadId(listOf(from.ifBlank { "unknown" })))
            put(Mms.DATE, System.currentTimeMillis() / 1000)
            put(Mms.MESSAGE_BOX, Mms.MESSAGE_BOX_INBOX)
            put(Mms.READ, 0)
            put(Mms.SEEN, 0)
            put(Mms.MESSAGE_TYPE, MessageStore.MMS_NOTIFICATION_IND)
            put(Mms.MMS_VERSION, MmsPdu.VERSION_1_2)
            put(Mms.CONTENT_LOCATION, ind.contentLocation)
            put(Mms.TRANSACTION_ID, ind.transactionId)
            put(Mms.MESSAGE_SIZE, ind.messageSize)
            ind.expiry?.let { put(Mms.EXPIRY, it) }
            ind.subject?.let { putSubject(this, it) }
            ind.messageClass?.let { put(Mms.MESSAGE_CLASS, it) }
            put(Mms.SUBSCRIPTION_ID, subId)
        }
        val uri = runCatching { resolver.insert(Mms.Inbox.CONTENT_URI, values) }.getOrNull() ?: return null
        if (from.isNotBlank()) addAddress(uri, from, MessageStore.MMS_ADDR_FROM)
        return uri
    }

    /** True when an MMS with this download address is already stored (servers repeat announcements). */
    fun hasNotification(contentLocation: String): Boolean =
        runCatching {
            resolver.query(Mms.CONTENT_URI, arrayOf(Mms._ID), "${Mms.CONTENT_LOCATION} = ?", arrayOf(contentLocation), null)?.use { it.count > 0 }
        }.getOrNull() ?: false

    /** Download details of a stored announcement. */
    fun notificationInfo(uri: Uri): Triple<String, String?, Int>? = runCatching {
        resolver.query(uri, arrayOf(Mms.CONTENT_LOCATION, Mms.TRANSACTION_ID, Mms.SUBSCRIPTION_ID), null, null, null)?.use { c ->
            if (c.moveToFirst()) Triple(c.getString(0).orEmpty(), c.getString(1), if (c.isNull(2)) -1 else c.getInt(2)) else null
        }
    }.getOrNull()

    /** Stores a downloaded MMS; returns its uri and thread. */
    fun insertReceived(conf: Pdu.RetrieveConf, subId: Int, contentLocation: String?): Pair<Uri, Long>? {
        val from = conf.from.orEmpty()
        val mine = ownNumbers()
        val others = (listOf(from) + conf.to + conf.cc).filter { it.isNotBlank() }.distinctBy { Addresses.key(it) }
            .filterNot { address -> mine.any { Addresses.same(address, it) } }
        // One recipient is this phone itself: a one-to-one message even if the phone's own number is unknown.
        val recipients = if (conf.to.size + conf.cc.size <= 1) listOf(from) else others.ifEmpty { listOf(from) }
        val threadId = context.app.store.threadId(recipients.ifEmpty { listOf("unknown") })
        val values = ContentValues().apply {
            put(Mms.THREAD_ID, threadId)
            put(Mms.DATE, System.currentTimeMillis() / 1000)
            if (conf.date > 0) put(Mms.DATE_SENT, conf.date)
            put(Mms.MESSAGE_BOX, Mms.MESSAGE_BOX_INBOX)
            put(Mms.READ, 0)
            put(Mms.SEEN, 0)
            put(Mms.MESSAGE_TYPE, MessageStore.MMS_RETRIEVE_CONF)
            put(Mms.MMS_VERSION, MmsPdu.VERSION_1_2)
            put(Mms.CONTENT_TYPE, conf.contentType)
            conf.messageId?.let { put(Mms.MESSAGE_ID, it) }
            conf.transactionId?.let { put(Mms.TRANSACTION_ID, it) }
            contentLocation?.let { put(Mms.CONTENT_LOCATION, it) }
            conf.subject?.let { putSubject(this, it) }
            put(Mms.SUBSCRIPTION_ID, subId)
            put(Mms.TEXT_ONLY, if (conf.parts.all { it.contentType.startsWith("text/") || it.contentType == "application/smil" }) 1 else 0)
        }
        val uri = runCatching { resolver.insert(Mms.Inbox.CONTENT_URI, values) }.getOrNull() ?: return null
        addParts(uri, conf.parts)
        if (from.isNotBlank()) addAddress(uri, from, MessageStore.MMS_ADDR_FROM)
        conf.to.forEach { addAddress(uri, it, MessageStore.MMS_ADDR_TO) }
        conf.cc.forEach { addAddress(uri, it, MessageStore.MMS_ADDR_CC) }
        return uri to threadId
    }

    /** Stores an MMS about to be sent, in the outbox. */
    fun insertOutgoing(recipients: List<String>, parts: List<PduPart>, subId: Int, transactionId: String, subject: String?): Uri? {
        val threadId = context.app.store.threadId(recipients)
        val values = ContentValues().apply {
            put(Mms.THREAD_ID, threadId)
            put(Mms.DATE, System.currentTimeMillis() / 1000)
            put(Mms.MESSAGE_BOX, Mms.MESSAGE_BOX_OUTBOX)
            put(Mms.READ, 1)
            put(Mms.SEEN, 1)
            put(Mms.MESSAGE_TYPE, MessageStore.MMS_SEND_REQ)
            put(Mms.MMS_VERSION, MmsPdu.VERSION_1_2)
            put(Mms.CONTENT_TYPE, MmsPdu.MULTIPART_RELATED)
            put(Mms.TRANSACTION_ID, transactionId)
            put(Mms.MESSAGE_CLASS, "personal")
            put(Mms.PRIORITY, 0x81)
            put(Mms.DELIVERY_REPORT, 0x81)
            put(Mms.READ_REPORT, 0x81)
            subject?.let { putSubject(this, it) }
            if (subId >= 0) put(Mms.SUBSCRIPTION_ID, subId)
            put(Mms.MESSAGE_SIZE, parts.sumOf { it.data.size })
        }
        val uri = runCatching { resolver.insert(Mms.Outbox.CONTENT_URI, values) }.getOrNull() ?: return null
        addParts(uri, parts)
        addAddress(uri, MessageStore.MMS_INSERT_ADDRESS_TOKEN, MessageStore.MMS_ADDR_FROM)
        recipients.forEach { addAddress(uri, it, MessageStore.MMS_ADDR_TO) }
        return uri
    }

    fun delete(uri: Uri) {
        runCatching { resolver.delete(uri, null, null) }
    }

    private fun addParts(messageUri: Uri, parts: List<PduPart>) {
        val partUri = Uri.parse("$messageUri/part")
        parts.forEachIndexed { index, part ->
            // The store keeps only these inline; any other type (vCard...) goes in a file written below.
            val textual = part.contentType == "text/plain" || part.contentType == "application/smil"
            val values = ContentValues().apply {
                put("ct", part.contentType)
                put("seq", if (part.contentType == "application/smil") -1 else index)
                part.name?.let { put("name", it); put("fn", it) }
                part.contentId?.let { put("cid", "<${it.trim('<', '>')}>") }
                part.contentLocation?.let { put("cl", it) }
                if (textual) {
                    put("chset", MmsPdu.CHARSET_UTF8)
                    put("text", part.text)
                }
            }
            val uri = runCatching { resolver.insert(partUri, values) }.getOrNull() ?: return@forEachIndexed
            if (!textual) {
                runCatching { resolver.openOutputStream(uri)?.use { it.write(part.data) } }
            }
        }
    }

    private fun addAddress(messageUri: Uri, address: String, type: Int) {
        val values = ContentValues().apply {
            put("address", address)
            put("type", type)
            put("charset", MmsPdu.CHARSET_UTF8)
        }
        runCatching { resolver.insert(Uri.parse("$messageUri/addr"), values) }
    }

    /** The store keeps subjects as ISO-8859-1 characters of their UTF-8 bytes, as AOSP does. */
    private fun putSubject(values: ContentValues, subject: String) {
        values.put(Mms.SUBJECT, String(subject.toByteArray(Charsets.UTF_8), Charsets.ISO_8859_1))
        values.put(Mms.SUBJECT_CHARSET, MmsPdu.CHARSET_UTF8)
    }

    /** This phone's own numbers, so a group MMS doesn't list the phone among its people. */
    private fun ownNumbers(): List<String> = runCatching {
        val manager = context.getSystemService(SubscriptionManager::class.java)
        @Suppress("MissingPermission")
        val subs = manager.activeSubscriptionInfoList.orEmpty()
        subs.mapNotNull { info ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                @Suppress("MissingPermission")
                manager.getPhoneNumber(info.subscriptionId).takeIf { it.isNotBlank() }
            } else {
                @Suppress("DEPRECATION")
                info.number?.takeIf { it.isNotBlank() }
            }
        }
    }.getOrDefault(emptyList())
}
