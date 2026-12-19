package com.jayveerraj.messages.data

import android.net.Uri

/** One thread of the system's SMS/MMS store, as the conversation list shows it. */
data class Conversation(
    val threadId: Long,
    /** The other people in the thread, as the store has them (numbers or sender names). */
    val addresses: List<String>,
    val snippet: String,
    val date: Long,
    val unread: Int,
    val hasAttachment: Boolean,
) {
    val isGroup: Boolean get() = addresses.size > 1
    val address: String get() = addresses.firstOrNull().orEmpty()
}

enum class MessageStatus { RECEIVED, SENDING, SENT, DELIVERED, FAILED, SCHEDULED }

/** A part of an MMS: text, a picture, a video, a contact card... */
data class MmsPart(
    val id: Long,
    val contentType: String,
    val name: String?,
    val text: String?,
) {
    val uri: Uri get() = Uri.parse("content://mms/part/$id")
    val isText: Boolean get() = contentType.startsWith("text/plain")
    val isImage: Boolean get() = contentType.startsWith("image/")
    val isVideo: Boolean get() = contentType.startsWith("video/")
    val isAudio: Boolean get() = contentType.startsWith("audio/")
    val isVcard: Boolean get() = contentType.equals("text/x-vcard", ignoreCase = true) || contentType.equals("text/vcard", ignoreCase = true)
    val isSmil: Boolean get() = contentType.equals("application/smil", ignoreCase = true)
}

data class Message(
    val id: Long,
    val isMms: Boolean,
    val threadId: Long,
    /** The sender of a received message; the recipient of a sent one. */
    val address: String,
    val body: String,
    val date: Long,
    val incoming: Boolean,
    val status: MessageStatus,
    val read: Boolean,
    /** SIM subscription the message went through; -1 when unknown. */
    val subId: Int,
    val parts: List<MmsPart> = emptyList(),
    val subject: String? = null,
    /** An MMS the phone hasn't downloaded yet: tap to download. */
    val pendingDownload: Boolean = false,
    /** Set when this row is a scheduled message waiting to be sent (not in the system store). */
    val scheduledId: Long = 0,
) {
    /** Unique among SMS and MMS rows, for list keys. */
    val key: String get() = if (scheduledId != 0L) "sch$scheduledId" else if (isMms) "mms$id" else "sms$id"
    val uri: Uri get() = Uri.parse(if (isMms) "content://mms/$id" else "content://sms/$id")
    val attachments: List<MmsPart> get() = parts.filter { !it.isText && !it.isSmil }
}

/** A message kept out of the system store: deleted (recycle bin) or blocked. */
data class HeldMessage(
    val id: Long,
    val kind: HeldKind,
    val address: String,
    val body: String,
    val date: Long,
    /** Telephony.Sms.MESSAGE_TYPE_*: inbox or sent. */
    val type: Int,
    val subId: Int,
    /** Why it was blocked: "SpamWall: Telemarketing", "Blocked word: lottery". */
    val reason: String?,
    /** When it went into the bin or was blocked. */
    val heldAt: Long,
)

enum class HeldKind { DELETED, BLOCKED }

/** A contact name and photo for an address. */
data class ContactInfo(val name: String, val photo: Uri?, val lookupUri: Uri?)

/** A phone number of a contact, for picking recipients. */
data class ContactNumber(val name: String, val number: String, val label: String, val photo: Uri?)

data class Sim(val subId: Int, val slot: Int, val label: String)
