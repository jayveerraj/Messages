package com.jayveerraj.messages.mms

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/**
 * MMS messages travel as PDUs in the binary format of OMA MMS Encapsulation (WAP-209) with WSP
 * encodings (WAP-230). Android downloads and uploads them; the default SMS app reads and writes
 * them. This is the small part of that format Messages needs, written from the specifications.
 */
object MmsPdu {
    const val TYPE_SEND_REQ = 0x80
    const val TYPE_SEND_CONF = 0x81
    const val TYPE_NOTIFICATION_IND = 0x82
    const val TYPE_NOTIFYRESP_IND = 0x83
    const val TYPE_RETRIEVE_CONF = 0x84
    const val TYPE_DELIVERY_IND = 0x86

    /** MMS 1.2, as `(major << 4) | minor`. */
    const val VERSION_1_2 = 0x12
    const val STATUS_RETRIEVED = 0x81
    const val RESPONSE_OK = 0x80

    // Header field codes (without the high bit).
    internal const val BCC = 0x01
    internal const val CC = 0x02
    internal const val CONTENT_LOCATION = 0x03
    internal const val CONTENT_TYPE = 0x04
    internal const val DATE = 0x05
    internal const val DELIVERY_REPORT = 0x06
    internal const val EXPIRY = 0x08
    internal const val FROM = 0x09
    internal const val MESSAGE_CLASS = 0x0A
    internal const val MESSAGE_ID = 0x0B
    internal const val MESSAGE_TYPE = 0x0C
    internal const val MMS_VERSION = 0x0D
    internal const val MESSAGE_SIZE = 0x0E
    internal const val PRIORITY = 0x0F
    internal const val READ_REPORT = 0x10
    internal const val REPORT_ALLOWED = 0x11
    internal const val RESPONSE_STATUS = 0x12
    internal const val STATUS = 0x15
    internal const val SUBJECT = 0x16
    internal const val TO = 0x17
    internal const val TRANSACTION_ID = 0x18

    /** WSP well-known content types (WAP-230 table 40), by their assigned number. */
    internal val contentTypes = listOf(
        "*/*", "text/*", "text/html", "text/plain", "text/x-hdml", "text/x-ttml", "text/x-vcalendar", "text/x-vcard",
        "text/vnd.wap.wml", "text/vnd.wap.wmlscript", "text/vnd.wap.wta-event", "multipart/*", "multipart/mixed",
        "multipart/form-data", "multipart/byterantes", "multipart/alternative", "application/*", "application/java-vm",
        "application/x-www-form-urlencoded", "application/x-hdmlc", "application/vnd.wap.wmlc",
        "application/vnd.wap.wmlscriptc", "application/vnd.wap.wta-eventc", "application/vnd.wap.uaprof",
        "application/vnd.wap.wtls-ca-certificate", "application/vnd.wap.wtls-user-certificate",
        "application/x-x509-ca-cert", "application/x-x509-user-cert", "image/*", "image/gif", "image/jpeg", "image/tiff",
        "image/png", "image/vnd.wap.wbmp", "application/vnd.wap.multipart.*", "application/vnd.wap.multipart.mixed",
        "application/vnd.wap.multipart.form-data", "application/vnd.wap.multipart.byteranges",
        "application/vnd.wap.multipart.alternative", "application/xml", "text/xml", "application/vnd.wap.wbxml",
        "application/x-x968-cross-cert", "application/x-x968-ca-cert", "application/x-x968-user-cert", "text/vnd.wap.si",
        "application/vnd.wap.sic", "text/vnd.wap.sl", "application/vnd.wap.slc", "text/vnd.wap.co", "application/vnd.wap.coc",
        "application/vnd.wap.multipart.related", "application/vnd.wap.sia", "text/vnd.wap.connectivity-xml",
        "application/vnd.wap.connectivity-wbxml", "application/pkcs7-mime", "application/vnd.wap.hashed-certificate",
        "application/vnd.wap.signed-certificate", "application/vnd.wap.cert-response", "application/xhtml+xml",
        "application/wml+xml", "text/css", "application/vnd.wap.mms-message",
    )

    const val MULTIPART_RELATED = "application/vnd.wap.multipart.related"
    const val MULTIPART_MIXED = "application/vnd.wap.multipart.mixed"
    const val CHARSET_UTF8 = 106

    fun charset(mib: Int?): Charset = when (mib) {
        3 -> Charsets.US_ASCII
        4 -> Charsets.ISO_8859_1
        1000, 1015, 1013 -> Charsets.UTF_16BE
        1014 -> Charsets.UTF_16LE
        17 -> runCatching { Charset.forName("Shift_JIS") }.getOrDefault(Charsets.UTF_8)
        2026 -> runCatching { Charset.forName("Big5") }.getOrDefault(Charsets.UTF_8)
        113, 2025 -> runCatching { Charset.forName("GBK") }.getOrDefault(Charsets.UTF_8)
        else -> Charsets.UTF_8
    }

    /** An address as MMS writes it, `+919876543210/TYPE=PLMN`, back to the number. */
    fun plainAddress(address: String): String = address.substringBefore("/TYPE=").trim()
}

/** A part of an MMS body: the SMIL layout, text, a picture... */
class PduPart(
    val contentType: String,
    val data: ByteArray,
    val name: String? = null,
    val contentId: String? = null,
    val contentLocation: String? = null,
    val charset: Int? = null,
) {
    val text: String get() = String(data, MmsPdu.charset(charset))
}

sealed class Pdu {
    data class NotificationInd(
        val transactionId: String?,
        val from: String?,
        val subject: String?,
        val contentLocation: String,
        val messageSize: Long,
        /** When the server forgets the message, in seconds since the epoch; null if unknown. */
        val expiry: Long?,
        val messageClass: String?,
    ) : Pdu()

    class RetrieveConf(
        val transactionId: String?,
        val messageId: String?,
        /** Seconds since the epoch; 0 when absent. */
        val date: Long,
        val from: String?,
        val to: List<String>,
        val cc: List<String>,
        val subject: String?,
        val contentType: String,
        val parts: List<PduPart>,
    ) : Pdu()

    data class SendConf(val responseStatus: Int, val messageId: String?) : Pdu()

    data class DeliveryInd(val messageId: String?, val status: Int?) : Pdu()

    data class Other(val type: Int) : Pdu()
}

class PduFormatException(message: String) : Exception(message)

/** Reads the PDUs Messages receives. */
class PduParser(private val bytes: ByteArray) {
    private var pos = 0

    fun parse(): Pdu {
        var type = -1
        var transactionId: String? = null
        var messageId: String? = null
        var date = 0L
        var from: String? = null
        val to = mutableListOf<String>()
        val cc = mutableListOf<String>()
        var subject: String? = null
        var contentLocation: String? = null
        var size = 0L
        var expiry: Long? = null
        var messageClass: String? = null
        var responseStatus = 0
        var status: Int? = null
        var contentType: ContentType? = null

        while (pos < bytes.size) {
            val b = peek()
            if (b < 0x80) {
                // An application header: name and value as text.
                readText()
                readText()
                continue
            }
            val field = read() and 0x7F
            when (field) {
                MmsPdu.MESSAGE_TYPE -> type = read()
                MmsPdu.TRANSACTION_ID -> transactionId = readText()
                MmsPdu.MESSAGE_ID -> messageId = readText()
                MmsPdu.DATE -> date = readLongInteger()
                MmsPdu.FROM -> from = readFrom()
                MmsPdu.TO -> to += MmsPdu.plainAddress(readEncodedString())
                MmsPdu.CC -> cc += MmsPdu.plainAddress(readEncodedString())
                MmsPdu.BCC -> readEncodedString()
                MmsPdu.SUBJECT -> subject = readEncodedString()
                MmsPdu.CONTENT_LOCATION -> contentLocation = readText()
                MmsPdu.MESSAGE_SIZE -> size = readLongInteger()
                MmsPdu.EXPIRY -> expiry = readExpiry()
                MmsPdu.MESSAGE_CLASS -> messageClass = if (peek() >= 0x80) when (read()) {
                    0x80 -> "personal"
                    0x81 -> "advertisement"
                    0x82 -> "informational"
                    else -> "auto"
                } else readText()
                MmsPdu.RESPONSE_STATUS -> responseStatus = read()
                MmsPdu.STATUS -> status = read()
                MmsPdu.CONTENT_TYPE -> {
                    contentType = readContentType()
                    break
                }
                else -> skipValue()
            }
        }

        return when (type) {
            MmsPdu.TYPE_NOTIFICATION_IND -> Pdu.NotificationInd(
                transactionId, from, subject,
                contentLocation ?: throw PduFormatException("Notification without content location"),
                size, expiry, messageClass,
            )
            MmsPdu.TYPE_RETRIEVE_CONF -> {
                val ct = contentType ?: ContentType("text/plain", emptyMap())
                val parts = if (ct.type.startsWith("application/vnd.wap.multipart") || ct.type.startsWith("multipart/")) {
                    readMultipart()
                } else {
                    listOf(PduPart(ct.type, bytes.copyOfRange(pos, bytes.size), ct.name, charset = ct.charset))
                }
                Pdu.RetrieveConf(transactionId, messageId, date, from, to, cc, subject, ct.type, parts)
            }
            MmsPdu.TYPE_SEND_CONF -> Pdu.SendConf(responseStatus, messageId)
            MmsPdu.TYPE_DELIVERY_IND -> Pdu.DeliveryInd(messageId, status)
            -1 -> throw PduFormatException("No message type")
            else -> Pdu.Other(type)
        }
    }

    private class ContentType(val type: String, val params: Map<String, String>) {
        val charset: Int? get() = params["charset"]?.toIntOrNull()
        val name: String? get() = params["name"] ?: params["filename"]
    }

    private fun readMultipart(): List<PduPart> {
        val count = readUintvar().toInt()
        val parts = mutableListOf<PduPart>()
        repeat(count) {
            val headersLength = readUintvar().toInt()
            val dataLength = readUintvar().toInt()
            val headersEnd = pos + headersLength
            val type = readContentType()
            var contentId: String? = null
            var contentLocation: String? = null
            while (pos < headersEnd) {
                val b = peek()
                if (b >= 0x80) {
                    when (read() and 0x7F) {
                        0x0E -> contentLocation = readText()
                        0x40 -> contentId = readText()
                        else -> skipValue()
                    }
                } else {
                    val name = readText()
                    val value = readText()
                    when (name.lowercase()) {
                        "content-id" -> contentId = value
                        "content-location" -> contentLocation = value
                    }
                }
            }
            pos = headersEnd
            if (pos + dataLength > bytes.size) throw PduFormatException("Part longer than message")
            val data = bytes.copyOfRange(pos, pos + dataLength)
            pos += dataLength
            parts += PduPart(type.type, data, type.name ?: contentLocation, contentId?.trim('"', '<', '>'), contentLocation, type.charset)
        }
        return parts
    }

    private fun readContentType(): ContentType {
        val b = peek()
        if (b >= 0x80) return ContentType(wellKnownType(read() and 0x7F), emptyMap())
        if (b >= 0x20) return ContentType(readText().lowercase(), emptyMap())
        val length = readValueLength()
        val end = pos + length
        val media = when {
            peek() >= 0x80 -> wellKnownType(read() and 0x7F)
            peek() < 0x20 -> wellKnownType(readLongInteger().toInt())
            else -> readText().lowercase()
        }
        val params = HashMap<String, String>()
        while (pos < end) {
            if (peek() >= 0x80) {
                when (read() and 0x7F) {
                    0x01 -> params["charset"] = readCharset()
                    0x03, 0x09 -> params["type"] = if (peek() >= 0x80) wellKnownType(read() and 0x7F) else readText()
                    0x05, 0x17 -> params["name"] = readText()
                    0x06, 0x18 -> params["filename"] = readText()
                    0x0A, 0x19 -> params["start"] = readText()
                    else -> skipValue()
                }
            } else {
                val name = readText().lowercase()
                val value = when {
                    peek() >= 0x80 -> (read() and 0x7F).toString()
                    peek() <= 30 -> readLongInteger().toString()
                    else -> readText()
                }
                params[name] = value
            }
        }
        pos = end
        return ContentType(media, params)
    }

    private fun readCharset(): String = when {
        peek() >= 0x80 -> (read() and 0x7F).toString()
        peek() <= 30 -> readLongInteger().toString()
        else -> when (readText().lowercase()) {
            "utf-8" -> "106"
            "us-ascii" -> "3"
            "iso-8859-1" -> "4"
            "iso-10646-ucs-2", "utf-16" -> "1000"
            else -> "106"
        }
    }

    private fun wellKnownType(index: Int): String = MmsPdu.contentTypes.getOrNull(index) ?: "application/octet-stream"

    private fun readFrom(): String? {
        val length = readValueLength()
        val end = pos + length
        val token = read()
        val address = if (token == 0x80) MmsPdu.plainAddress(readEncodedString()) else null
        pos = end
        return address
    }

    private fun readExpiry(): Long? {
        val length = readValueLength()
        val end = pos + length
        val token = read()
        val value = readIntegerValue()
        pos = end
        return if (token == 0x80) value else System.currentTimeMillis() / 1000 + value
    }

    private fun readEncodedString(): String {
        val b = peek()
        // 0-30 is a length and 31 announces a longer one; text starts at 32.
        if (b >= 32) return readText()
        val length = readValueLength()
        val end = pos + length
        val charset = readIntegerValue().toInt()
        if (pos < end && peek() == 127) pos++
        val start = pos
        var textEnd = pos
        while (textEnd < end && bytes[textEnd].toInt() != 0) textEnd++
        val text = String(bytes, start, maxOf(0, textEnd - start), MmsPdu.charset(charset))
        pos = end
        return text
    }

    private fun readText(): String {
        if (peek() == 127) pos++
        val start = pos
        while (pos < bytes.size && bytes[pos].toInt() != 0) pos++
        val text = String(bytes, start, pos - start, Charsets.UTF_8)
        if (pos < bytes.size) pos++
        return text
    }

    private fun readIntegerValue(): Long = if (peek() >= 0x80) (read() and 0x7F).toLong() else readLongInteger()

    private fun readLongInteger(): Long {
        val length = read()
        if (length > 8) throw PduFormatException("Integer too long")
        var value = 0L
        repeat(length) { value = (value shl 8) or read().toLong() }
        return value
    }

    private fun readValueLength(): Int {
        val b = read()
        return when {
            b <= 30 -> b
            b == 31 -> readUintvar().toInt()
            else -> throw PduFormatException("Bad value length")
        }
    }

    private fun readUintvar(): Long {
        var value = 0L
        repeat(5) {
            val b = read()
            value = (value shl 7) or (b and 0x7F).toLong()
            if (b and 0x80 == 0) return value
        }
        throw PduFormatException("Uintvar too long")
    }

    /** Skips a header value whose meaning Messages doesn't need; every WSP value says how long it is. */
    private fun skipValue() {
        val b = peek()
        when {
            b <= 30 || b == 31 -> pos += readValueLength()
            b >= 0x80 -> pos++
            else -> readText()
        }
    }

    private fun peek(): Int {
        if (pos >= bytes.size) throw PduFormatException("Unexpected end")
        return bytes[pos].toInt() and 0xFF
    }

    private fun read(): Int = peek().also { pos++ }
}

/** Writes the PDUs Messages sends. */
class PduWriter {
    private val out = ByteArrayOutputStream()

    fun toByteArray(): ByteArray = out.toByteArray()

    private fun byte(b: Int) = out.write(b and 0xFF)
    private fun bytes(b: ByteArray) = out.write(b)

    private fun header(field: Int) = byte(field or 0x80)
    private fun shortInteger(value: Int) = byte(value or 0x80)

    private fun uintvar(value: Long) {
        var v = value
        val stack = ArrayList<Int>()
        stack += (v and 0x7F).toInt()
        v = v shr 7
        while (v > 0) {
            stack += ((v and 0x7F) or 0x80).toInt()
            v = v shr 7
        }
        stack.asReversed().forEach { byte(it) }
    }

    private fun valueLength(length: Int) {
        if (length <= 30) byte(length) else {
            byte(31)
            uintvar(length.toLong())
        }
    }

    private fun text(value: String) {
        val data = value.toByteArray(Charsets.UTF_8)
        if (data.isNotEmpty() && (data[0].toInt() and 0xFF) >= 0x80) byte(127)
        bytes(data)
        byte(0)
    }

    private fun quoted(value: String) {
        byte(34)
        bytes(value.toByteArray(Charsets.UTF_8))
        byte(0)
    }

    /** Plain text when it's ASCII, otherwise marked as UTF-8. */
    private fun encodedString(value: String) {
        if (value.all { it.code in 0x20..0x7E }) {
            text(value)
            return
        }
        val data = value.toByteArray(Charsets.UTF_8)
        val inner = PduWriter().apply {
            shortInteger(MmsPdu.CHARSET_UTF8)
            if (data.isNotEmpty() && (data[0].toInt() and 0xFF) >= 0x80) byte(127)
            bytes(data)
            byte(0)
        }.toByteArray()
        valueLength(inner.size)
        bytes(inner)
    }

    private fun mediaType(type: String) {
        val index = MmsPdu.contentTypes.indexOf(type.lowercase())
        if (index >= 0) shortInteger(index) else text(type)
    }

    /** Content-type-value in the general form: the type followed by its parameters. */
    private fun contentType(type: String, params: PduWriter.() -> Unit) {
        val inner = PduWriter().apply {
            mediaType(type)
            params()
        }.toByteArray()
        valueLength(inner.size)
        bytes(inner)
    }

    companion object {
        /** An m-send-req for [recipients] with [parts], the first of which is the SMIL layout. */
        fun sendReq(transactionId: String, recipients: List<String>, subject: String?, parts: List<PduPart>): ByteArray = PduWriter().run {
            header(MmsPdu.MESSAGE_TYPE); byte(MmsPdu.TYPE_SEND_REQ)
            header(MmsPdu.TRANSACTION_ID); text(transactionId)
            header(MmsPdu.MMS_VERSION); shortInteger(MmsPdu.VERSION_1_2)
            // From: "insert address", the network fills in the sender's number.
            header(MmsPdu.FROM); byte(1); byte(0x81)
            recipients.forEach { address ->
                header(MmsPdu.TO)
                encodedString(if (address.contains('@')) address else address.filter { it.isDigit() || it == '+' } + "/TYPE=PLMN")
            }
            if (!subject.isNullOrBlank()) {
                header(MmsPdu.SUBJECT); encodedString(subject)
            }
            header(MmsPdu.MESSAGE_CLASS); byte(0x80)
            header(MmsPdu.PRIORITY); byte(0x81)
            header(MmsPdu.DELIVERY_REPORT); byte(0x81)
            header(MmsPdu.READ_REPORT); byte(0x81)
            val smil = parts.firstOrNull { it.contentType == "application/smil" }
            header(MmsPdu.CONTENT_TYPE)
            contentType(MmsPdu.MULTIPART_RELATED) {
                if (smil != null) {
                    byte(0x8A); text("<${smil.contentId}>")
                    byte(0x89); text("application/smil")
                }
            }
            uintvar(parts.size.toLong())
            parts.forEach { part ->
                val headers = PduWriter().apply {
                    contentType(part.contentType) {
                        if (part.charset != null) {
                            byte(0x81); shortInteger(part.charset)
                        }
                        if (part.name != null) {
                            byte(0x85); text(part.name)
                        }
                    }
                    if (part.contentId != null) {
                        byte(0xC0); quoted("<${part.contentId}>")
                    }
                    if (part.contentLocation != null) {
                        byte(0x8E); text(part.contentLocation)
                    }
                }.toByteArray()
                uintvar(headers.size.toLong())
                uintvar(part.data.size.toLong())
                bytes(headers)
                bytes(part.data)
            }
            toByteArray()
        }

        /** The m-notifyresp-ind telling the server a message was downloaded. */
        fun notifyResp(transactionId: String, status: Int = MmsPdu.STATUS_RETRIEVED): ByteArray = PduWriter().run {
            header(MmsPdu.MESSAGE_TYPE); byte(MmsPdu.TYPE_NOTIFYRESP_IND)
            header(MmsPdu.TRANSACTION_ID); text(transactionId)
            header(MmsPdu.MMS_VERSION); shortInteger(MmsPdu.VERSION_1_2)
            header(MmsPdu.STATUS); byte(status)
            header(MmsPdu.REPORT_ALLOWED); byte(0x81)
            toByteArray()
        }

        /** A notification as an MMS server sends it; used by tests. */
        fun notificationInd(transactionId: String, from: String, contentLocation: String, size: Long): ByteArray = PduWriter().run {
            header(MmsPdu.MESSAGE_TYPE); byte(MmsPdu.TYPE_NOTIFICATION_IND)
            header(MmsPdu.TRANSACTION_ID); text(transactionId)
            header(MmsPdu.MMS_VERSION); shortInteger(MmsPdu.VERSION_1_2)
            val address = PduWriter().apply { byte(0x80); encodedString("$from/TYPE=PLMN") }.toByteArray()
            header(MmsPdu.FROM); valueLength(address.size); bytes(address)
            header(MmsPdu.MESSAGE_CLASS); byte(0x80)
            header(MmsPdu.MESSAGE_SIZE); longInteger(size)
            header(MmsPdu.EXPIRY); valueLength(2); byte(0x81); shortInteger(100)
            header(MmsPdu.CONTENT_LOCATION); text(contentLocation)
            toByteArray()
        }
    }

    private fun longInteger(value: Long) {
        var v = value
        val digits = ArrayList<Int>()
        do {
            digits += (v and 0xFF).toInt()
            v = v shr 8
        } while (v > 0)
        byte(digits.size)
        digits.asReversed().forEach { byte(it) }
    }
}
