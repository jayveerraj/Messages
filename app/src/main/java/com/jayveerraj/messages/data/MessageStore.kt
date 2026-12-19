package com.jayveerraj.messages.data

import android.content.ContentValues
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.provider.Telephony.Mms
import android.provider.Telephony.Sms
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Reads and writes the system's SMS and MMS store. As the default SMS app, Messages is the one
 * writing received and sent messages there; other apps (backup tools, the dialer's quick replies)
 * read them from it too. All methods block: call them off the main thread.
 */
class MessageStore(context: Context) {
    private val context = context.applicationContext
    private val resolver = context.contentResolver

    private val _version = MutableStateFlow(0)
    /** Goes up whenever anything in the store changes, to reload what's on screen. */
    val version: StateFlow<Int> = _version.asStateFlow()

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            _version.value++
        }
    }

    init {
        runCatching { resolver.registerContentObserver(Uri.parse("content://mms-sms/"), true, observer) }
        runCatching { resolver.registerContentObserver(Sms.CONTENT_URI, true, observer) }
        runCatching { resolver.registerContentObserver(Mms.CONTENT_URI, true, observer) }
    }

    fun changed() {
        _version.value++
    }

    // ---- Conversations ----

    fun conversations(): List<Conversation> {
        val unread = unreadByThread()
        val addresses = canonicalAddresses()
        val uri = Telephony.Threads.CONTENT_URI.buildUpon().appendQueryParameter("simple", "true").build()
        val projection = arrayOf(
            Telephony.Threads._ID, Telephony.Threads.DATE, Telephony.Threads.MESSAGE_COUNT, Telephony.Threads.RECIPIENT_IDS,
            Telephony.Threads.SNIPPET, Telephony.Threads.HAS_ATTACHMENT,
        )
        val result = mutableListOf<Conversation>()
        query(uri, projection, null, null, "${Telephony.Threads.DATE} DESC")?.use { c ->
            while (c.moveToNext()) {
                if (c.getInt(2) == 0) continue
                val threadId = c.getLong(0)
                val recipients = c.getString(3).orEmpty().split(' ').mapNotNull { id -> id.toLongOrNull()?.let { addresses[it] } }
                if (recipients.isEmpty()) continue
                result += Conversation(
                    threadId = threadId,
                    addresses = recipients,
                    snippet = c.getString(4).orEmpty(),
                    date = c.getLong(1),
                    unread = unread[threadId] ?: 0,
                    hasAttachment = c.getInt(5) == 1,
                )
            }
        }
        return result
    }

    fun conversation(threadId: Long): Conversation? = conversations().firstOrNull { it.threadId == threadId }

    /** The addresses of a thread, also for a thread without messages yet. */
    fun threadAddresses(threadId: Long): List<String> {
        conversation(threadId)?.let { return it.addresses }
        val addresses = canonicalAddresses()
        val uri = Telephony.Threads.CONTENT_URI.buildUpon().appendQueryParameter("simple", "true").build()
        query(uri, arrayOf(Telephony.Threads._ID, Telephony.Threads.RECIPIENT_IDS), "${Telephony.Threads._ID} = ?", arrayOf(threadId.toString()), null)?.use { c ->
            if (c.moveToFirst()) return c.getString(1).orEmpty().split(' ').mapNotNull { it.toLongOrNull()?.let { id -> addresses[id] } }
        }
        return emptyList()
    }

    private fun canonicalAddresses(): Map<Long, String> {
        val map = HashMap<Long, String>()
        query(Uri.parse("content://mms-sms/canonical-addresses"), arrayOf("_id", "address"), null, null, null)?.use { c ->
            while (c.moveToNext()) map[c.getLong(0)] = c.getString(1).orEmpty()
        }
        return map
    }

    private fun unreadByThread(): Map<Long, Int> {
        val counts = HashMap<Long, Int>()
        query(Sms.CONTENT_URI, arrayOf(Sms.THREAD_ID), "${Sms.READ} = 0 AND ${Sms.TYPE} = ${Sms.MESSAGE_TYPE_INBOX}", null, null)?.use { c ->
            while (c.moveToNext()) counts.merge(c.getLong(0), 1, Int::plus)
        }
        query(Mms.CONTENT_URI, arrayOf(Mms.THREAD_ID), "${Mms.READ} = 0 AND ${Mms.MESSAGE_BOX} = ${Mms.MESSAGE_BOX_INBOX}", null, null)?.use { c ->
            while (c.moveToNext()) counts.merge(c.getLong(0), 1, Int::plus)
        }
        return counts
    }

    fun threadId(addresses: Collection<String>): Long =
        Telephony.Threads.getOrCreateThreadId(context, addresses.toSet())

    // ---- Messages ----

    /** The newest [limit] messages of a thread, oldest first. */
    fun messages(threadId: Long, limit: Int = 1500): List<Message> {
        val list = mutableListOf<Message>()
        list += sms("${Sms.THREAD_ID} = ?", arrayOf(threadId.toString()), limit)
        list += mms("${Mms.THREAD_ID} = ?", arrayOf(threadId.toString()), limit)
        return list.sortedBy { it.date }.takeLast(limit)
    }

    fun message(uri: Uri): Message? = when {
        uri.toString().startsWith("content://sms") -> sms("${Sms._ID} = ?", arrayOf(uri.lastPathSegment.orEmpty()), 1).firstOrNull()
        else -> mms("${Mms._ID} = ?", arrayOf(uri.lastPathSegment.orEmpty()), 1).firstOrNull()
    }

    /** Unread received messages of a thread, oldest first, for its notification. */
    fun unread(threadId: Long, limit: Int = 8): List<Message> {
        val list = sms("${Sms.THREAD_ID} = ? AND ${Sms.READ} = 0 AND ${Sms.TYPE} = ${Sms.MESSAGE_TYPE_INBOX}", arrayOf(threadId.toString()), limit) +
            mms("${Mms.THREAD_ID} = ? AND ${Mms.READ} = 0 AND ${Mms.MESSAGE_BOX} = ${Mms.MESSAGE_BOX_INBOX}", arrayOf(threadId.toString()), limit)
        return list.sortedBy { it.date }.takeLast(limit)
    }

    /** Threads with unread received messages. */
    fun unreadThreads(): Set<Long> = unreadByThread().keys

    fun search(text: String, limit: Int = 200): List<Message> {
        val q = text.trim()
        if (q.isEmpty()) return emptyList()
        val like = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        return sms("${Sms.BODY} LIKE ? ESCAPE '\\'", arrayOf(like), limit).sortedByDescending { it.date }
    }

    private fun sms(selection: String, args: Array<String>, limit: Int): List<Message> {
        val projection = arrayOf(
            Sms._ID, Sms.THREAD_ID, Sms.ADDRESS, Sms.BODY, Sms.DATE, Sms.TYPE, Sms.STATUS, Sms.READ, Sms.SUBSCRIPTION_ID, Sms.SUBJECT,
        )
        val result = mutableListOf<Message>()
        query(Sms.CONTENT_URI, projection, selection, args, "${Sms.DATE} DESC LIMIT $limit")?.use { c ->
            while (c.moveToNext()) {
                val type = c.getInt(5)
                if (type == Sms.MESSAGE_TYPE_DRAFT) continue
                val status = c.getInt(6)
                result += Message(
                    id = c.getLong(0),
                    isMms = false,
                    threadId = c.getLong(1),
                    address = c.getString(2).orEmpty(),
                    body = c.getString(3).orEmpty(),
                    date = c.getLong(4),
                    incoming = type == Sms.MESSAGE_TYPE_INBOX,
                    status = smsStatus(type, status),
                    read = c.getInt(7) == 1,
                    subId = c.getIntOrNull(8) ?: -1,
                    subject = c.getString(9),
                )
            }
        }
        return result
    }

    private fun smsStatus(type: Int, status: Int): MessageStatus = when (type) {
        Sms.MESSAGE_TYPE_INBOX -> MessageStatus.RECEIVED
        Sms.MESSAGE_TYPE_FAILED -> MessageStatus.FAILED
        Sms.MESSAGE_TYPE_OUTBOX, Sms.MESSAGE_TYPE_QUEUED -> MessageStatus.SENDING
        else -> when (status) {
            Sms.STATUS_COMPLETE -> MessageStatus.DELIVERED
            Sms.STATUS_FAILED -> MessageStatus.FAILED
            else -> MessageStatus.SENT
        }
    }

    private fun mms(selection: String, args: Array<String>, limit: Int): List<Message> {
        val projection = arrayOf(
            Mms._ID, Mms.THREAD_ID, Mms.DATE, Mms.MESSAGE_BOX, Mms.READ, Mms.SUBSCRIPTION_ID, Mms.SUBJECT, Mms.MESSAGE_TYPE,
            Mms.SUBJECT_CHARSET,
        )
        val rows = mutableListOf<Message>()
        query(Mms.CONTENT_URI, projection, selection, args, "${Mms.DATE} DESC LIMIT $limit")?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val box = c.getInt(3)
                val type = c.getInt(7)
                val incoming = box == Mms.MESSAGE_BOX_INBOX
                val parts = mmsParts(id)
                val text = parts.filter { it.isText }.joinToString("\n") { it.text.orEmpty() }
                rows += Message(
                    id = id,
                    isMms = true,
                    threadId = c.getLong(1),
                    address = mmsAddress(id, incoming),
                    body = text,
                    date = c.getLong(2) * 1000,
                    incoming = incoming,
                    status = when (box) {
                        Mms.MESSAGE_BOX_INBOX -> MessageStatus.RECEIVED
                        Mms.MESSAGE_BOX_OUTBOX -> MessageStatus.SENDING
                        Mms.MESSAGE_BOX_FAILED -> MessageStatus.FAILED
                        else -> MessageStatus.SENT
                    },
                    read = c.getInt(4) == 1,
                    subId = c.getIntOrNull(5) ?: -1,
                    parts = parts,
                    subject = c.getString(6)?.let { decodeSubject(it) }?.takeIf { it.isNotBlank() },
                    pendingDownload = type == MMS_NOTIFICATION_IND,
                )
            }
        }
        return rows
    }

    /** Subjects are stored as ISO-8859-1 bytes of the original encoding (usually UTF-8). */
    private fun decodeSubject(raw: String): String =
        runCatching { String(raw.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8) }.getOrDefault(raw)
            .takeIf { !it.contains('\uFFFD') } ?: raw

    fun mmsParts(messageId: Long): List<MmsPart> {
        val parts = mutableListOf<MmsPart>()
        query(Uri.parse("content://mms/part"), arrayOf("_id", "ct", "name", "text", "cl", "fn"), "mid = ?", arrayOf(messageId.toString()), "seq ASC")?.use { c ->
            while (c.moveToNext()) {
                parts += MmsPart(
                    id = c.getLong(0),
                    contentType = c.getString(1).orEmpty().lowercase(),
                    name = c.getString(2) ?: c.getString(5) ?: c.getString(4),
                    text = c.getString(3),
                )
            }
        }
        return parts
    }

    private fun mmsAddress(messageId: Long, incoming: Boolean): String {
        val type = if (incoming) MMS_ADDR_FROM else MMS_ADDR_TO
        query(Uri.parse("content://mms/$messageId/addr"), arrayOf("address", "type"), "type = ?", arrayOf(type.toString()), null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0).orEmpty().takeIf { it != MMS_INSERT_ADDRESS_TOKEN }.orEmpty()
        }
        return ""
    }

    // ---- Writing ----

    /** Stores a received SMS; returns its uri. */
    fun insertReceived(address: String, body: String, sentAt: Long, subId: Int, read: Boolean): Uri? {
        val values = ContentValues().apply {
            put(Sms.ADDRESS, address)
            put(Sms.BODY, body)
            put(Sms.DATE, System.currentTimeMillis())
            put(Sms.DATE_SENT, sentAt)
            put(Sms.READ, if (read) 1 else 0)
            put(Sms.SEEN, if (read) 1 else 0)
            put(Sms.TYPE, Sms.MESSAGE_TYPE_INBOX)
            put(Sms.SUBSCRIPTION_ID, subId)
            put(Sms.THREAD_ID, threadId(listOf(address)))
        }
        return runCatching { resolver.insert(Sms.Inbox.CONTENT_URI, values) }.getOrNull()
    }

    /** Stores an SMS about to be sent, in the outbox; returns its uri. */
    fun insertOutgoing(address: String, body: String, subId: Int, threadId: Long = threadId(listOf(address))): Uri? {
        val values = ContentValues().apply {
            put(Sms.ADDRESS, address)
            put(Sms.BODY, body)
            put(Sms.DATE, System.currentTimeMillis())
            put(Sms.READ, 1)
            put(Sms.SEEN, 1)
            put(Sms.TYPE, Sms.MESSAGE_TYPE_OUTBOX)
            if (subId >= 0) put(Sms.SUBSCRIPTION_ID, subId)
            put(Sms.THREAD_ID, threadId)
        }
        return runCatching { resolver.insert(Sms.CONTENT_URI, values) }.getOrNull()
    }

    /** A sent copy of a message to several people sent as separate SMS, for the group's conversation. */
    fun insertGroupCopy(addresses: List<String>, body: String, subId: Int): Uri? {
        val values = ContentValues().apply {
            put(Sms.ADDRESS, addresses.joinToString(", "))
            put(Sms.BODY, body)
            put(Sms.DATE, System.currentTimeMillis())
            put(Sms.READ, 1)
            put(Sms.SEEN, 1)
            put(Sms.TYPE, Sms.MESSAGE_TYPE_SENT)
            if (subId >= 0) put(Sms.SUBSCRIPTION_ID, subId)
            put(Sms.THREAD_ID, threadId(addresses))
        }
        return runCatching { resolver.insert(Sms.CONTENT_URI, values) }.getOrNull()
    }

    /** Restores a message from the recycle bin or the blocked list into the store. */
    fun restore(held: HeldMessage): Uri? {
        val values = ContentValues().apply {
            put(Sms.ADDRESS, held.address)
            put(Sms.BODY, held.body)
            put(Sms.DATE, held.date)
            put(Sms.READ, 1)
            put(Sms.SEEN, 1)
            put(Sms.TYPE, held.type)
            if (held.subId >= 0) put(Sms.SUBSCRIPTION_ID, held.subId)
            put(Sms.THREAD_ID, threadId(listOf(held.address)))
        }
        return runCatching { resolver.insert(Sms.CONTENT_URI, values) }.getOrNull()
    }

    fun setSmsType(uri: Uri, type: Int) {
        runCatching { resolver.update(uri, ContentValues().apply { put(Sms.TYPE, type) }, null, null) }
    }

    /** Marks a sent SMS as sent unless one of its parts already failed. */
    fun markSmsSent(uri: Uri) {
        runCatching {
            resolver.update(uri, ContentValues().apply { put(Sms.TYPE, Sms.MESSAGE_TYPE_SENT) }, "${Sms.TYPE} = ?", arrayOf(Sms.MESSAGE_TYPE_OUTBOX.toString()))
        }
    }

    fun setSmsStatus(uri: Uri, status: Int) {
        runCatching { resolver.update(uri, ContentValues().apply { put(Sms.STATUS, status) }, null, null) }
    }

    fun setMmsBox(uri: Uri, box: Int, messageId: String? = null) {
        runCatching {
            resolver.update(uri, ContentValues().apply {
                put(Mms.MESSAGE_BOX, box)
                if (messageId != null) put(Mms.MESSAGE_ID, messageId)
            }, null, null)
        }
    }

    fun markRead(threadId: Long) {
        val values = ContentValues().apply {
            put(Sms.READ, 1)
            put(Sms.SEEN, 1)
        }
        runCatching { resolver.update(Sms.CONTENT_URI, values, "${Sms.THREAD_ID} = ? AND ${Sms.READ} = 0", arrayOf(threadId.toString())) }
        runCatching { resolver.update(Mms.CONTENT_URI, values, "${Mms.THREAD_ID} = ? AND ${Mms.READ} = 0", arrayOf(threadId.toString())) }
    }

    fun markUnread(threadId: Long) {
        // The newest received message becomes unread, like other messaging apps do.
        val newest = messages(threadId, 50).lastOrNull { it.incoming } ?: return
        val values = ContentValues().apply { put(Sms.READ, 0) }
        runCatching { resolver.update(newest.uri, values, null, null) }
    }

    fun delete(message: Message) {
        runCatching { resolver.delete(message.uri, null, null) }
    }

    fun deleteThread(threadId: Long) {
        runCatching { resolver.delete(Uri.parse("content://mms-sms/conversations/$threadId"), null, null) }
    }

    /** Received SMS older than [before] whose bodies [matches], e.g. old one-time codes. */
    fun receivedSms(before: Long, matches: (String) -> Boolean): List<Message> =
        sms("${Sms.TYPE} = ${Sms.MESSAGE_TYPE_INBOX} AND ${Sms.DATE} < ?", arrayOf(before.toString()), 2000).filter { matches(it.body) }

    /** Every SMS, for a backup. */
    fun allSms(): List<Message> = sms("1 = 1", emptyArray(), Int.MAX_VALUE)

    /** True when the store already has this SMS (restoring a backup twice adds nothing). */
    fun hasSms(address: String, body: String, date: Long): Boolean =
        query(Sms.CONTENT_URI, arrayOf(Sms._ID), "${Sms.ADDRESS} = ? AND ${Sms.BODY} = ? AND ${Sms.DATE} = ?", arrayOf(address, body, date.toString()), null)
            ?.use { it.count > 0 } ?: false

    fun insertBackup(address: String, body: String, date: Long, type: Int, read: Boolean, subId: Int): Boolean {
        val values = ContentValues().apply {
            put(Sms.ADDRESS, address)
            put(Sms.BODY, body)
            put(Sms.DATE, date)
            put(Sms.READ, if (read) 1 else 0)
            put(Sms.SEEN, 1)
            put(Sms.TYPE, type)
            if (subId >= 0) put(Sms.SUBSCRIPTION_ID, subId)
            put(Sms.THREAD_ID, threadId(listOf(address)))
        }
        return runCatching { resolver.insert(Sms.CONTENT_URI, values) }.getOrNull() != null
    }

    private fun query(uri: Uri, projection: Array<String>, selection: String?, args: Array<String>?, sort: String?): Cursor? =
        try {
            resolver.query(uri, projection, selection, args, sort)
        } catch (_: RuntimeException) {
            // No READ_SMS yet (not the default app), or a vendor store that rejects a column.
            null
        }

    private fun Cursor.getIntOrNull(index: Int): Int? = if (isNull(index)) null else getInt(index)

    companion object {
        /** m-notification-ind: an MMS announced but not downloaded yet. */
        const val MMS_NOTIFICATION_IND = 130
        const val MMS_RETRIEVE_CONF = 132
        const val MMS_SEND_REQ = 128
        const val MMS_ADDR_FROM = 137
        const val MMS_ADDR_TO = 151
        const val MMS_ADDR_CC = 130
        const val MMS_INSERT_ADDRESS_TOKEN = "insert-address-token"
    }
}
