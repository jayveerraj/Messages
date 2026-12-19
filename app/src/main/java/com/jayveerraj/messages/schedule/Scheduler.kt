package com.jayveerraj.messages.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import com.jayveerraj.messages.MessagesApp
import com.jayveerraj.messages.app
import com.jayveerraj.messages.data.Message
import com.jayveerraj.messages.data.MessageStatus
import com.jayveerraj.messages.sms.sendText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class ScheduledMessage(
    val id: Long,
    val threadId: Long,
    val addresses: List<String>,
    val text: String,
    val subId: Int,
    val time: Long,
) {
    /** How the conversation shows it: a pending bubble with its time. */
    fun asMessage() = Message(
        id = id, isMms = false, threadId = threadId, address = addresses.firstOrNull().orEmpty(), body = text, date = time,
        incoming = false, status = MessageStatus.SCHEDULED, read = true, subId = subId, scheduledId = id,
    )
}

/**
 * Messages written now and sent later. Messages doesn't ask for the exact alarms permission, so
 * Android may send one a few minutes late, as with Phone's call back reminders.
 */
class Scheduler(private val app: MessagesApp) {
    private val prefs = app.getSharedPreferences("scheduled", Context.MODE_PRIVATE)
    private val _items = MutableStateFlow(read())
    val items: StateFlow<List<ScheduledMessage>> = _items.asStateFlow()

    fun forThread(threadId: Long) = _items.value.filter { it.threadId == threadId }

    fun add(threadId: Long, addresses: List<String>, text: String, subId: Int, time: Long) {
        val item = ScheduledMessage(System.currentTimeMillis(), threadId, addresses, text, subId, time)
        write(_items.value + item)
        arm(item)
    }

    fun cancel(id: Long) {
        _items.value.firstOrNull { it.id == id }?.let { disarm(it) }
        write(_items.value.filterNot { it.id == id })
    }

    /** Sends everything that is due. Blocking. */
    fun sendDue() {
        val now = System.currentTimeMillis()
        val due = _items.value.filter { it.time <= now + 30_000 }
        if (due.isEmpty()) return
        write(_items.value - due.toSet())
        due.forEach { app.sendText(it.addresses, it.text, it.subId) }
    }

    /** Arms the alarms again, e.g. after a restart. */
    fun rescheduleAll() = _items.value.forEach { arm(it) }

    private fun arm(item: ScheduledMessage) {
        val alarms = app.getSystemService(AlarmManager::class.java)
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.time, pending(item))
    }

    private fun disarm(item: ScheduledMessage) {
        app.getSystemService(AlarmManager::class.java).cancel(pending(item))
    }

    private fun pending(item: ScheduledMessage): PendingIntent = PendingIntent.getBroadcast(
        app, item.id.toInt(),
        Intent(app, ScheduleReceiver::class.java).setAction(ScheduleReceiver.ACTION_SEND).putExtra("id", item.id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun write(items: List<ScheduledMessage>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id).put("thread", item.threadId).put("addresses", JSONArray(item.addresses))
                    .put("text", item.text).put("sub", item.subId).put("time", item.time),
            )
        }
        prefs.edit { putString(KEY, array.toString()) }
        _items.value = items.sortedBy { it.time }
    }

    private fun read(): List<ScheduledMessage> = runCatching {
        val array = JSONArray(prefs.getString(KEY, "[]"))
        List(array.length()) { i ->
            val o = array.getJSONObject(i)
            val addresses = o.getJSONArray("addresses").let { a -> List(a.length()) { a.getString(it) } }
            ScheduledMessage(o.getLong("id"), o.getLong("thread"), addresses, o.getString("text"), o.getInt("sub"), o.getLong("time"))
        }.sortedBy { it.time }
    }.getOrDefault(emptyList())

    private companion object {
        const val KEY = "items"
    }
}

/** Sends scheduled messages when their alarm goes off, and re-arms alarms after a restart. */
class ScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.app
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                app.scheduler.rescheduleAll()
                app.io { app.scheduler.sendDue() }
            }
            ACTION_SEND -> {
                val pending = goAsync()
                app.io {
                    try {
                        app.scheduler.sendDue()
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_SEND = "com.jayveerraj.messages.action.SEND_SCHEDULED"
    }
}
