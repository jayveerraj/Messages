package com.jayveerraj.messages.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.graphics.drawable.IconCompat
import com.jayveerraj.messages.R
import com.jayveerraj.messages.app
import com.jayveerraj.messages.data.Message
import com.jayveerraj.messages.data.Otp
import com.jayveerraj.messages.linkcheck.Risk
import com.jayveerraj.messages.sms.sendText
import com.jayveerraj.messages.ui.MainActivity
import com.jayveerraj.messages.ui.Warnings

object Notifications {
    private const val CHANNEL_MESSAGES = "messages"
    private const val CHANNEL_SILENCED = "silenced"
    private const val CHANNEL_FAILED = "failed"
    private const val TAG_THREAD = "thread"
    private const val TAG_FAILED = "failed"
    const val KEY_REPLY = "reply"

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_MESSAGES, context.getString(R.string.channel_messages), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = context.getString(R.string.channel_messages_info)
                },
                NotificationChannel(CHANNEL_SILENCED, context.getString(R.string.channel_silenced), NotificationManager.IMPORTANCE_LOW).apply {
                    description = context.getString(R.string.channel_silenced_info)
                },
                NotificationChannel(CHANNEL_FAILED, context.getString(R.string.channel_failed), NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }

    /** Shows (or updates) the notification of a thread with its unread messages. Blocking. */
    fun showThread(context: Context, threadId: Long, silent: Boolean = false) {
        val app = context.app
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val unread = app.store.unread(threadId)
        if (unread.isEmpty()) {
            cancelThread(context, threadId)
            return
        }
        val addresses = app.store.threadAddresses(threadId).ifEmpty { listOf(unread.last().address) }
        val group = addresses.size > 1
        val me = Person.Builder().setName(context.getString(R.string.you)).build()
        val style = NotificationCompat.MessagingStyle(me)
        if (group) {
            style.setGroupConversation(true)
            style.conversationTitle = addresses.joinToString(", ") { app.contacts.displayName(it) }
        }
        val people = HashMap<String, Person>()
        var worst = Risk.NONE
        var worstReason: String? = null
        for (message in unread) {
            val person = people.getOrPut(message.address) { person(context, message.address) }
            val assessment = app.scamChecker.assess(message)
            var text = notificationText(context, message)
            if (assessment.risk > Risk.NONE) {
                text = "⚠ $text"
                if (assessment.risk > worst) {
                    worst = assessment.risk
                    worstReason = assessment.findings.firstOrNull()?.let { Warnings.sentence(context, it) }
                }
            }
            style.addMessage(NotificationCompat.MessagingStyle.Message(text, message.date, person))
        }
        val latest = unread.last()
        val code = if (worst == Risk.NONE) Otp.find(latest.body) else null
        val title = if (group) style.conversationTitle.toString() else app.contacts.displayName(latest.address)

        val builder = NotificationCompat.Builder(context, if (silent) CHANNEL_SILENCED else CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setStyle(style)
            .setContentTitle(title)
            .setContentText(notificationText(context, latest))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setWhen(latest.date)
            .setShowWhen(true)
            .setNumber(unread.size)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, CHANNEL_MESSAGES)
                    .setSmallIcon(R.drawable.ic_stat_message)
                    .setContentTitle(context.getString(if (code != null) R.string.notification_code_hidden else R.string.notification_new_message))
                    .build(),
            )
            .setContentIntent(openThread(context, threadId))
            .setDeleteIntent(action(context, NotificationActionReceiver.ACTION_DISMISS, threadId))
        if (silent) builder.setSubText(context.getString(R.string.notification_silenced))
        when (worst) {
            Risk.DANGER -> builder.setSubText(context.getString(R.string.warning_danger_short)).setColor(0xFFD93B30.toInt())
            Risk.CAUTION -> builder.setSubText(context.getString(R.string.warning_caution_short)).setColor(0xFFE08A00.toInt())
            Risk.NONE -> Unit
        }
        if (worstReason != null) builder.setContentText(worstReason)

        if (code != null) {
            builder.addAction(
                NotificationCompat.Action.Builder(0, context.getString(R.string.copy_code_value, code), action(context, NotificationActionReceiver.ACTION_COPY, threadId, code)).build(),
            )
        }
        // Business sender names can't be replied to.
        if (addresses.none { address -> address.any { it.isLetter() } }) {
            val remote = RemoteInput.Builder(KEY_REPLY).setLabel(context.getString(R.string.reply)).build()
            builder.addAction(
                NotificationCompat.Action.Builder(0, context.getString(R.string.reply), action(context, NotificationActionReceiver.ACTION_REPLY, threadId, mutable = true))
                    .addRemoteInput(remote)
                    .setAllowGeneratedReplies(worst == Risk.NONE)
                    .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                    .setShowsUserInterface(false)
                    .build(),
            )
        }
        builder.addAction(
            NotificationCompat.Action.Builder(0, context.getString(R.string.mark_read), action(context, NotificationActionReceiver.ACTION_READ, threadId))
                .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
                .setShowsUserInterface(false)
                .build(),
        )
        try {
            manager.notify(TAG_THREAD, threadId.toInt(), builder.build())
        } catch (_: SecurityException) {
            // Notifications not allowed.
        }
    }

    fun cancelThread(context: Context, threadId: Long) {
        NotificationManagerCompat.from(context).cancel(TAG_THREAD, threadId.toInt())
    }

    fun showFailed(context: Context, message: Message) {
        val manager = NotificationManagerCompat.from(context)
        val name = context.app.contacts.displayName(message.address)
        val notification = NotificationCompat.Builder(context, CHANNEL_FAILED)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle(context.getString(R.string.notification_not_sent))
            .setContentText(context.getString(R.string.notification_not_sent_to, name))
            .setAutoCancel(true)
            .setContentIntent(openThread(context, message.threadId))
            .build()
        try {
            manager.notify(TAG_FAILED, message.threadId.toInt(), notification)
        } catch (_: SecurityException) {
        }
    }

    private fun notificationText(context: Context, message: Message): String = when {
        message.body.isNotBlank() -> message.body
        message.pendingDownload -> context.getString(R.string.mms_waiting)
        message.attachments.any { it.isImage } -> context.getString(R.string.attachment_picture)
        message.attachments.isNotEmpty() -> context.getString(R.string.attachment_file)
        else -> ""
    }

    private fun person(context: Context, address: String): Person {
        val app = context.app
        val contact = app.contacts.lookup(address)
        val builder = Person.Builder()
            .setName(contact?.name?.takeIf { it.isNotBlank() } ?: app.contacts.format(address))
            .setKey(address)
        contact?.lookupUri?.let { builder.setUri(it.toString()) }
        contact?.photo?.let { uri -> loadBitmap(context, uri)?.let { builder.setIcon(IconCompat.createWithAdaptiveBitmap(it)) } }
        return builder.build()
    }

    private fun loadBitmap(context: Context, uri: Uri): Bitmap? =
        runCatching { context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } }.getOrNull()

    private fun openThread(context: Context, threadId: Long): PendingIntent = PendingIntent.getActivity(
        context, threadId.toInt(), MainActivity.threadIntent(context, threadId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun action(context: Context, action: String, threadId: Long, code: String? = null, mutable: Boolean = false): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(action)
            .setData(Uri.fromParts("thread", threadId.toString(), null))
            .putExtra(NotificationActionReceiver.EXTRA_THREAD, threadId)
        if (code != null) intent.putExtra(NotificationActionReceiver.EXTRA_CODE, code)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, 0, intent, flags)
    }

    /** Copies [code] so the clipboard marks it sensitive (hidden from the clipboard preview) on Android 13+. */
    fun copy(context: Context, label: String, text: String, sensitive: Boolean) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val clip = ClipData.newPlainText(label, text)
        if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        }
        clipboard.setPrimaryClip(clip)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
    }
}

/** Reply, Mark as read and Copy code on message notifications. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val threadId = intent.getLongExtra(EXTRA_THREAD, -1)
        if (threadId < 0) return
        val app = context.app
        when (intent.action) {
            ACTION_COPY -> {
                val code = intent.getStringExtra(EXTRA_CODE) ?: return
                Notifications.copy(context, context.getString(R.string.code), code, sensitive = true)
                return
            }
            ACTION_DISMISS -> return
        }
        val reply = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notifications.KEY_REPLY)?.toString()
        val pending = goAsync()
        app.io {
            try {
                if (intent.action == ACTION_REPLY && !reply.isNullOrBlank()) {
                    val addresses = app.store.threadAddresses(threadId)
                    app.sendText(addresses, reply, subId = app.store.messages(threadId, 20).lastOrNull()?.subId ?: -1)
                }
                app.store.markRead(threadId)
                Notifications.cancelThread(context, threadId)
                app.store.changed()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REPLY = "com.jayveerraj.messages.action.REPLY"
        const val ACTION_READ = "com.jayveerraj.messages.action.MARK_READ"
        const val ACTION_COPY = "com.jayveerraj.messages.action.COPY_CODE"
        const val ACTION_DISMISS = "com.jayveerraj.messages.action.DISMISS"
        const val EXTRA_THREAD = "thread_id"
        const val EXTRA_CODE = "code"
    }
}
