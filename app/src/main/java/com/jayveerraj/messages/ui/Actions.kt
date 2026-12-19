package com.jayveerraj.messages.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Telephony.Sms
import androidx.core.content.FileProvider
import com.jayveerraj.messages.app
import com.jayveerraj.messages.data.HeldKind
import com.jayveerraj.messages.data.HeldMessage
import com.jayveerraj.messages.data.Message
import com.jayveerraj.messages.data.MmsPart
import com.jayveerraj.messages.data.SystemBlocking
import com.jayveerraj.messages.mms.MmsFiles
import com.jayveerraj.messages.notify.Notifications
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Things done from the conversation list and a conversation alike. Blocking: call off the main thread. */
object Actions {
    /** Moves a conversation to the recycle bin (its SMS text) and deletes it from the store. */
    fun deleteThread(context: Context, threadId: Long) {
        val app = context.app
        app.store.messages(threadId, Int.MAX_VALUE).forEach { keep(context, it) }
        app.store.deleteThread(threadId)
        app.threads.forget(threadId)
        Notifications.cancelThread(context, threadId)
        app.store.changed()
    }

    fun deleteMessage(context: Context, message: Message) {
        val app = context.app
        if (message.scheduledId != 0L) {
            app.scheduler.cancel(message.scheduledId)
            return
        }
        keep(context, message)
        app.store.delete(message)
        app.store.changed()
    }

    private fun keep(context: Context, message: Message) {
        if (message.scheduledId != 0L || (message.isMms && message.body.isBlank())) return
        context.app.held.add(
            HeldKind.DELETED, message.address, message.body, message.date,
            if (message.incoming) Sms.MESSAGE_TYPE_INBOX else Sms.MESSAGE_TYPE_SENT, message.subId, null,
        )
    }

    fun restore(context: Context, held: HeldMessage) {
        val app = context.app
        app.store.restore(held)
        app.held.remove(held.id)
        app.store.changed()
    }

    /** Blocks [address] in Android's list (which Messages checks for sender names too) and, when connected, in SpamWall. */
    fun block(context: Context, address: String): Boolean {
        val system = SystemBlocking.block(context, address)
        val spamWall = runCatching { context.app.spamWall.block(address, "Blocked in Messages") }.getOrDefault(false)
        return system || spamWall
    }

    fun unblock(context: Context, address: String) = SystemBlocking.unblock(context, address)

    fun isBlocked(context: Context, address: String) = SystemBlocking.isBlocked(context, address)

    fun addContactIntent(address: String): Intent = Intent(Intent.ACTION_INSERT_OR_EDIT)
        .setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE)
        .putExtra(ContactsContract.Intents.Insert.PHONE, address)

    fun dialIntent(number: String): Intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))

    /** A copy of an MMS part other apps can open, shared through Messages' own file provider. */
    fun shareableUri(context: Context, part: MmsPart): Uri? = runCatching {
        val dir = File(context.cacheDir, "mms").apply { mkdirs() }
        val name = (part.name ?: "part${part.id}").replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = File(dir, "view-${part.id}-$name")
        if (!file.exists()) {
            context.contentResolver.openInputStream(part.uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
        }
        FileProvider.getUriForFile(context, MmsFiles.authority(context), file)
    }.getOrNull()

    /** Copies the part (which may be a large video) off the main thread, then opens it. */
    fun viewPart(context: Context, part: MmsPart) {
        context.app.io {
            val uri = shareableUri(context, part) ?: return@io
            withContext(Dispatchers.Main) { view(context, part, uri) }
        }
    }

    private fun view(context: Context, part: MmsPart, uri: Uri) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, part.contentType)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    fun share(context: Context, message: Message) {
        val parts = message.attachments.mapNotNull { shareableUri(context, it) }
        val intent = when {
            parts.isEmpty() -> Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message.body)
            parts.size == 1 -> Intent(Intent.ACTION_SEND).setType(message.attachments.first().contentType)
                .putExtra(Intent.EXTRA_STREAM, parts.first()).putExtra(Intent.EXTRA_TEXT, message.body)
            else -> Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(parts)).putExtra(Intent.EXTRA_TEXT, message.body)
        }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
