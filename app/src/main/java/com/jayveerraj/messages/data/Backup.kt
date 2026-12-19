package com.jayveerraj.messages.data

import android.content.Context
import android.net.Uri
import android.provider.Telephony.Sms
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import com.jayveerraj.messages.app
import java.io.InputStreamReader
import java.io.OutputStreamWriter

/**
 * Saves all SMS to a JSON file the user picks, and reads such a file back. Pictures and other MMS
 * content aren't included. Restoring skips messages that are already there.
 */
object Backup {
    /** Returns how many messages were written. Blocking. */
    fun export(context: Context, target: Uri): Int {
        val messages = context.app.store.allSms()
        context.contentResolver.openOutputStream(target, "wt")?.use { stream ->
            JsonWriter(OutputStreamWriter(stream, Charsets.UTF_8)).use { json ->
                json.setIndent(" ")
                json.beginObject()
                json.name("app").value("com.jayveerraj.messages")
                json.name("version").value(1)
                json.name("sms").beginArray()
                for (m in messages.sortedBy { it.date }) {
                    json.beginObject()
                    json.name("address").value(m.address)
                    json.name("body").value(m.body)
                    json.name("date").value(m.date)
                    json.name("type").value(if (m.incoming) Sms.MESSAGE_TYPE_INBOX else Sms.MESSAGE_TYPE_SENT)
                    json.name("read").value(m.read)
                    json.name("sub").value(m.subId)
                    json.endObject()
                }
                json.endArray()
                json.endObject()
            }
        } ?: return -1
        return messages.size
    }

    /** Returns how many messages were added, or -1 when the file isn't a backup. Blocking. */
    fun import(context: Context, source: Uri): Int {
        val store = context.app.store
        var added = 0
        val ok = runCatching {
            context.contentResolver.openInputStream(source)?.use { stream ->
                JsonReader(InputStreamReader(stream, Charsets.UTF_8)).use { json ->
                    json.beginObject()
                    while (json.hasNext()) {
                        if (json.nextName() != "sms") {
                            json.skipValue()
                            continue
                        }
                        json.beginArray()
                        while (json.hasNext()) {
                            var address = ""
                            var body = ""
                            var date = 0L
                            var type = Sms.MESSAGE_TYPE_INBOX
                            var read = true
                            var sub = -1
                            json.beginObject()
                            while (json.hasNext()) {
                                val name = json.nextName()
                                if (json.peek() == JsonToken.NULL) {
                                    json.skipValue()
                                    continue
                                }
                                when (name) {
                                    "address" -> address = json.nextString()
                                    "body" -> body = json.nextString()
                                    "date" -> date = json.nextLong()
                                    "type" -> type = json.nextInt()
                                    "read" -> read = json.nextBoolean()
                                    "sub" -> sub = json.nextInt()
                                    else -> json.skipValue()
                                }
                            }
                            json.endObject()
                            if (address.isNotBlank() && date > 0 && !store.hasSms(address, body, date)) {
                                if (store.insertBackup(address, body, date, type, read, sub)) added++
                            }
                        }
                        json.endArray()
                    }
                    json.endObject()
                }
            } != null
        }.getOrDefault(false)
        store.changed()
        return if (ok) added else -1
    }
}
