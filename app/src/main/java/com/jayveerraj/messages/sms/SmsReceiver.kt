package com.jayveerraj.messages.sms

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.provider.Telephony
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import com.jayveerraj.messages.app
import com.jayveerraj.messages.data.HeldKind
import com.jayveerraj.messages.data.Otp
import com.jayveerraj.messages.data.SystemBlocking
import com.jayveerraj.messages.notify.Notifications
import com.jayveerraj.spamwall.rules.RuleAction

/** Received SMS, delivered only to the default SMS app (SMS_DELIVER). */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val parts = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent) }.getOrNull()
        if (parts.isNullOrEmpty()) return
        val address = parts.first().displayOriginatingAddress ?: parts.first().originatingAddress ?: return
        val body = parts.joinToString("") { it.displayMessageBody ?: it.messageBody.orEmpty() }
        val sentAt = parts.first().timestampMillis
        val subId = intent.getIntExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, intent.getIntExtra("subscription", -1))
        val pending = goAsync()
        context.app.io {
            try {
                Incoming.receiveSms(context, address, body, sentAt, subId)
            } finally {
                pending.finish()
            }
        }
    }
}

/** What happens to every received message: screening, storing, notifying. */
object Incoming {
    /** How a message got past screening. */
    enum class Delivery { NOTIFY, SILENT, BLOCKED }

    /** Screens a message from [address]; stores it in the blocked list when it's blocked. */
    fun screen(context: Context, address: String, body: String, date: Long, subId: Int): Delivery {
        val app = context.app
        if (SystemBlocking.isBlocked(context, address)) {
            app.held.add(HeldKind.BLOCKED, address, body, date, Telephony.Sms.MESSAGE_TYPE_INBOX, subId, "blocked_number")
            return Delivery.BLOCKED
        }
        app.settings.current.blockedWordIn(body)?.let { word ->
            app.held.add(HeldKind.BLOCKED, address, body, date, Telephony.Sms.MESSAGE_TYPE_INBOX, subId, "word:$word")
            app.spamWall.log(address, "Blocked word: $word")
            return Delivery.BLOCKED
        }
        val verdict = runCatching { app.spamWall.screen(address) }.getOrNull()
        return when (verdict?.action) {
            RuleAction.BLOCK -> {
                app.held.add(HeldKind.BLOCKED, address, body, date, Telephony.Sms.MESSAGE_TYPE_INBOX, subId, "spamwall:" + verdict.ruleLabel.orEmpty())
                Delivery.BLOCKED
            }
            RuleAction.SILENCE -> Delivery.SILENT
            else -> Delivery.NOTIFY
        }
    }

    fun receiveSms(context: Context, address: String, body: String, sentAt: Long, subId: Int) {
        val app = context.app
        val delivery = screen(context, address, body, System.currentTimeMillis(), subId)
        if (delivery == Delivery.BLOCKED) {
            app.store.changed()
            return
        }
        val uri = app.store.insertReceived(address, body, sentAt, subId, read = false) ?: return
        val threadId = app.store.message(uri)?.threadId ?: app.store.threadId(listOf(address))
        afterReceived(context, threadId, delivery)
    }

    /** Unarchives the thread, notifies and tidies up after a message was stored. */
    fun afterReceived(context: Context, threadId: Long, delivery: Delivery) {
        val app = context.app
        if (app.threads.isArchived(threadId)) app.threads.setArchived(threadId, false)
        app.store.changed()
        if (!app.threads.isMuted(threadId)) Notifications.showThread(context, threadId, silent = delivery == Delivery.SILENT)
        if (app.settings.current.deleteOldCodes) deleteOldCodes(context)
    }

    /** Deletes one-time code messages older than a day, when that setting is on. */
    fun deleteOldCodes(context: Context) {
        val store = context.app.store
        val old = store.receivedSms(System.currentTimeMillis() - DAY_MS) { Otp.find(it) != null }
        old.forEach { store.delete(it) }
        if (old.isNotEmpty()) store.changed()
    }

    private const val DAY_MS = 24L * 60 * 60 * 1000
}

/**
 * "Respond via message" from the incoming call screen of any dialer: sends the chosen reply
 * without opening Messages. Only Android may start it (SEND_RESPOND_VIA_MESSAGE).
 */
class HeadlessSmsSendService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == TelephonyManager.ACTION_RESPOND_VIA_MESSAGE) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val recipients = intent.data?.schemeSpecificPart.orEmpty().split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
            val subId = intent.getIntExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, -1)
            if (text.isNotBlank() && recipients.isNotEmpty()) {
                app.io {
                    recipients.forEach { app.smsSender.send(it, text, subId) }
                    app.store.changed()
                }
            }
        }
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
