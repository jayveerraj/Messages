package com.jayveerraj.messages.sms

import android.net.Uri
import com.jayveerraj.messages.MessagesApp
import com.jayveerraj.messages.data.GroupSending

/** Sends a message the way the settings and its content require. Blocking. */
fun MessagesApp.sendText(addresses: List<String>, text: String, subId: Int, attachments: List<Uri> = emptyList()): Boolean {
    if (addresses.isEmpty() || (text.isBlank() && attachments.isEmpty())) return false
    val asMms = attachments.isNotEmpty() || (addresses.size > 1 && settings.current.groupSending == GroupSending.MMS)
    val ok = if (asMms) {
        mmsSender.send(addresses, text, subId, attachments)
    } else {
        // Separate SMS land in each person's own conversation; the group's keeps one copy to show.
        if (addresses.size > 1) store.insertGroupCopy(addresses, text, subId)
        addresses.map { smsSender.send(it, text, subId) }.all { it }
    }
    store.changed()
    return ok
}
