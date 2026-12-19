package com.jayveerraj.messages.sms

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Telephony.Sms
import android.telephony.PhoneNumberUtils
import android.telephony.SmsManager
import android.telephony.SmsMessage
import com.jayveerraj.messages.app
import com.jayveerraj.messages.notify.Notifications

/** Sends SMS through Android and keeps the system store's copy up to date. */
class SmsSender(private val context: Context) {
    private val store get() = context.app.store

    /** Stores and sends [text] to [address]; false when it couldn't even be handed to Android. */
    fun send(address: String, text: String, subId: Int): Boolean {
        val uri = store.insertOutgoing(address, text, subId) ?: return false
        return dispatch(uri, address, text, subId)
    }

    /** Sends a failed SMS again. */
    fun retry(uri: Uri, address: String, text: String, subId: Int): Boolean {
        store.setSmsType(uri, Sms.MESSAGE_TYPE_OUTBOX)
        return dispatch(uri, address, text, subId)
    }

    private fun dispatch(uri: Uri, address: String, text: String, subId: Int): Boolean {
        return try {
            val manager = manager(subId)
            val parts = manager.divideMessage(text)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            val sent = ArrayList<PendingIntent>(parts.size)
            val delivered = ArrayList<PendingIntent?>(parts.size)
            val reports = context.app.settings.current.deliveryReports
            parts.indices.forEach { i ->
                // The message's uri as data keeps the PendingIntents of different messages apart.
                sent += PendingIntent.getBroadcast(context, i, statusIntent(ACTION_SENT, uri), flags)
                delivered += if (reports && i == parts.lastIndex) PendingIntent.getBroadcast(context, i, statusIntent(ACTION_DELIVERED, uri), flags) else null
            }
            manager.sendMultipartTextMessage(PhoneNumberUtils.stripSeparators(address), null, parts, sent, delivered)
            true
        } catch (_: RuntimeException) {
            store.setSmsType(uri, Sms.MESSAGE_TYPE_FAILED)
            false
        }
    }

    private fun statusIntent(action: String, uri: Uri) = Intent(action, uri, context, SmsStatusReceiver::class.java)

    companion object {
        const val ACTION_SENT = "com.jayveerraj.messages.action.SMS_SENT"
        const val ACTION_DELIVERED = "com.jayveerraj.messages.action.SMS_DELIVERED"

        fun manager(context: Context, subId: Int): SmsManager =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val base = context.getSystemService(SmsManager::class.java)
                if (subId >= 0) base.createForSubscriptionId(subId) else base
            } else {
                @Suppress("DEPRECATION")
                if (subId >= 0) SmsManager.getSmsManagerForSubscriptionId(subId) else SmsManager.getDefault()
            }
    }

    private fun manager(subId: Int) = manager(context, subId)
}

/** Android's answers for sent SMS: sent or failed, and delivered when reports are on. */
class SmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val uri = intent.data ?: return
        val result = resultCode
        val pending = goAsync()
        context.app.io {
            try {
                val store = context.app.store
                when (intent.action) {
                    SmsSender.ACTION_SENT -> if (result == Activity.RESULT_OK) {
                        store.markSmsSent(uri)
                    } else {
                        store.setSmsType(uri, Sms.MESSAGE_TYPE_FAILED)
                        store.message(uri)?.let { Notifications.showFailed(context, it) }
                    }
                    SmsSender.ACTION_DELIVERED -> {
                        val pdu = intent.getByteArrayExtra("pdu")
                        val format = intent.getStringExtra("format")
                        val status = pdu?.let { runCatching { SmsMessage.createFromPdu(it, format).status }.getOrNull() }
                        if (status != null) store.setSmsStatus(uri, deliveryStatus(status))
                    }
                }
                store.changed()
            } finally {
                pending.finish()
            }
        }
    }

    /** TP-Status of a delivery report: below 0x20 delivered, 0x20–0x3F still trying, from 0x40 failed. */
    private fun deliveryStatus(tpStatus: Int): Int = when {
        tpStatus < 0x20 -> Sms.STATUS_COMPLETE
        tpStatus >= 0x40 -> Sms.STATUS_FAILED
        else -> Sms.STATUS_PENDING
    }
}
