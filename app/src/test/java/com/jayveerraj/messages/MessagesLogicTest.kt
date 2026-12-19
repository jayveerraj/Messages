package com.jayveerraj.messages

import com.jayveerraj.messages.data.Addresses
import com.jayveerraj.messages.data.Categories
import com.jayveerraj.messages.data.Category
import com.jayveerraj.messages.data.Otp
import com.jayveerraj.messages.data.SmsLength
import com.jayveerraj.messages.mms.MmsPdu
import com.jayveerraj.messages.mms.Pdu
import com.jayveerraj.messages.mms.PduParser
import com.jayveerraj.messages.mms.PduPart
import com.jayveerraj.messages.mms.PduWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OtpTest {
    @Test
    fun findsCodes() {
        assertEquals("482913", Otp.find("482913 is your OTP for login. Do not share it with anyone."))
        assertEquals("5531", Otp.find("Your verification code is 5531. Valid for 10 minutes."))
        assertEquals("739201", Otp.find("G-739201 is your Google verification code."))
        assertEquals("123456", Otp.find("OTP for txn of Rs.2,500.00 at AMAZON on card XX1234 is 123456. Valid till 10:45"))
    }

    @Test
    fun ignoresMessagesWithoutCodes() {
        assertNull(Otp.find("Rs.5000 debited from a/c XX1234 on 12-12-24"))
        assertNull(Otp.find("Meeting at 1730 tomorrow"))
    }
}

class TextLogicTest {
    @Test
    fun smsLengthCountsParts() {
        assertEquals(SmsLength.Count(1, 155, false), SmsLength.count("Hello"))
        assertEquals(2, SmsLength.count("a".repeat(161)).parts)
        assertEquals(SmsLength.Count(1, 64, true), SmsLength.count("नमस्ते"))
        assertEquals(2, SmsLength.count("न".repeat(71)).parts)
    }

    @Test
    fun addressKeysMatchFormatsAndOperators() {
        assertTrue(Addresses.same("+91 98765 43210", "098765-43210"))
        assertTrue(Addresses.same("AD-HDFCBK-S", "VM-HDFCBK-S"))
        assertEquals(listOf("98765 43210", "+44 7700 900123"), Addresses.splitRecipients("98765 43210, +44 7700 900123;"))
        assertTrue(Addresses.isDialable("+91 (987) 654-3210"))
        assertTrue(!Addresses.isDialable("Ann"))
    }

    @Test
    fun categories() {
        assertEquals(Category.PROMOTIONS, Categories.of(listOf("VM-MYNTRA-P"), false, "91"))
        assertEquals(Category.BUSINESS, Categories.of(listOf("AD-HDFCBK-T"), false, "91"))
        assertEquals(Category.PERSONAL, Categories.of(listOf("+919876543210"), false, "91"))
        assertEquals(Category.PERSONAL, Categories.of(listOf("AD-HDFCBK-T", "+919876543210"), false, "91"))
    }
}

class PduTest {
    @Test
    fun readsNotification() {
        val bytes = PduWriter.notificationInd("T123", "+919876543210", "http://mmsc.example/abc", 51234)
        val pdu = PduParser(bytes).parse() as Pdu.NotificationInd
        assertEquals("T123", pdu.transactionId)
        assertEquals("+919876543210", pdu.from)
        assertEquals("http://mmsc.example/abc", pdu.contentLocation)
        assertEquals(51234L, pdu.messageSize)
        assertEquals("personal", pdu.messageClass)
    }

    @Test
    fun sendRequestCarriesPartsAndRecipients() {
        val image = ByteArray(300) { it.toByte() }
        val parts = listOf(
            PduPart("application/smil", "<smil/>".toByteArray(), "smil.xml", "smil", "smil.xml"),
            PduPart("image/jpeg", image, "photo.jpg", "photo.jpg", "photo.jpg"),
            PduPart("text/plain", "नमस्ते 👋".toByteArray(), "text.txt", "text", "text.txt", MmsPdu.CHARSET_UTF8),
        )
        val bytes = PduWriter.sendReq("T1", listOf("+919876543210", "98765 00000"), "Hi ✓", parts)
        // A send request reads like a downloaded message: same headers and body format.
        bytes[1] = MmsPdu.TYPE_RETRIEVE_CONF.toByte()
        val conf = PduParser(bytes).parse() as Pdu.RetrieveConf
        assertEquals(listOf("+919876543210", "9876500000"), conf.to)
        assertEquals("Hi ✓", conf.subject)
        assertEquals(MmsPdu.MULTIPART_RELATED, conf.contentType)
        assertEquals(listOf("application/smil", "image/jpeg", "text/plain"), conf.parts.map { it.contentType })
        assertArrayEquals(image, conf.parts[1].data)
        assertEquals("photo.jpg", conf.parts[1].name)
        assertEquals("नमस्ते 👋", conf.parts[2].text)
        assertEquals("text", conf.parts[2].contentId)
    }

    @Test
    fun longSubjectsSurvive() {
        val subject = "दिवाली की शुभकामनाएं, पूरे परिवार को"
        val parts = listOf(PduPart("text/plain", "hi".toByteArray(), "text.txt", "text", "text.txt", MmsPdu.CHARSET_UTF8))
        val bytes = PduWriter.sendReq("T2", listOf("+919876543210"), subject, parts)
        bytes[1] = MmsPdu.TYPE_RETRIEVE_CONF.toByte()
        assertEquals(subject, (PduParser(bytes).parse() as Pdu.RetrieveConf).subject)
    }

    @Test
    fun notifyResponse() {
        val bytes = PduWriter.notifyResp("T9")
        assertEquals(0x80 or 0x0C, bytes[0].toInt() and 0xFF)
        assertEquals(MmsPdu.TYPE_NOTIFYRESP_IND, bytes[1].toInt() and 0xFF)
        val pdu = PduParser(bytes).parse() as Pdu.Other
        assertEquals(MmsPdu.TYPE_NOTIFYRESP_IND, pdu.type)
    }

    @Test
    fun readsSendConfirmation() {
        // m-send-conf: type, transaction id "T1", version 1.2, response status OK, message id "M42".
        val bytes = byteArrayOf(0x8C.toByte(), 0x81.toByte(), 0x98.toByte(), 'T'.code.toByte(), '1'.code.toByte(), 0, 0x8D.toByte(), 0x92.toByte(), 0x92.toByte(), 0x80.toByte(), 0x8B.toByte(), 'M'.code.toByte(), '4'.code.toByte(), '2'.code.toByte(), 0)
        val conf = PduParser(bytes).parse() as Pdu.SendConf
        assertEquals(MmsPdu.RESPONSE_OK, conf.responseStatus)
        assertEquals("M42", conf.messageId)
    }
}
