package com.jayveerraj.messages.linkcheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkFinderTest {
    @Test
    fun findsAddressesWithAndWithoutScheme() {
        val links = LinkFinder.find("Pay at https://sbi.co.in/pay?x=1, or bit.ly/3xYz. Also www.hdfcbank.com!")
        assertEquals(listOf("https://sbi.co.in/pay?x=1", "bit.ly/3xYz", "www.hdfcbank.com"), links.map { it.text })
        assertEquals("sbi.co.in", links[0].domain)
        assertEquals("http://bit.ly/3xYz", links[1].url)
    }

    @Test
    fun ignoresAmountsAbbreviationsAndEmail() {
        assertTrue(LinkFinder.find("Rs.500 debited e.g. at 10 a.m. Mail care@hdfcbank.com").isEmpty())
    }

    @Test
    fun keepsBalancedBracketsAndDropsSentencePunctuation() {
        val links = LinkFinder.find("See (https://en.wikipedia.org/wiki/Foo_(bar)).")
        assertEquals("https://en.wikipedia.org/wiki/Foo_(bar)", links.single().text)
    }

    @Test
    fun readsUserInfoAndIpHosts() {
        val hidden = LinkFinder.find("https://sbi.co.in@evil.xyz/login").single()
        assertEquals("evil.xyz", hidden.host)
        assertEquals("sbi.co.in", hidden.userInfo)
        assertEquals("103.24.8.9", LinkFinder.find("go to 103.24.8.9/kyc now").single().host)
    }

    @Test
    fun registrableDomainKnowsIndianEndings() {
        assertEquals("sbi.co.in", Domains.registrable("retail.onlinesbi.sbi.co.in"))
        assertEquals("uidai.gov.in", Domains.registrable("myaadhaar.uidai.gov.in"))
        assertEquals("evil.xyz", Domains.registrable("a.b.evil.xyz"))
        assertEquals("scam.github.io", Domains.registrable("scam.github.io"))
    }
}

class MessageCheckTest {
    private fun check(sender: String, body: String, contact: Boolean = false) =
        MessageCheck.check(sender, body, senderIsContact = contact)

    @Test
    fun kycScamFromMobileNumberIsDanger() {
        val result = check("+919876543210", "Dear SBI customer your YONO account will be blocked today. Update PAN: http://sbi-kyc-update.xyz/in")
        assertEquals(Risk.DANGER, result.risk)
        val reasons = result.findings.map { it.reason }
        assertTrue(Reason.FAKE_BRAND in reasons)
        assertTrue(Reason.RISKY_ENDING in reasons)
        assertTrue(Reason.PERSONAL_NUMBER in reasons)
        assertEquals(Reason.PERSONAL_NUMBER, reasons.last())
    }

    @Test
    fun bankAlertWithOfficialLinkIsFine() {
        val result = check("AD-HDFCBK-S", "Rs.500 debited from a/c **1234. Not you? Call 18002586161 or visit https://www.hdfcbank.com/block. KYC due, update urgently")
        assertEquals(Risk.NONE, result.risk)
        assertEquals("HDFC Bank", result.links.single().official?.name)
    }

    @Test
    fun registeredSenderShortLinkIsFine() {
        assertEquals(Risk.NONE, check("VM-AMAZON-P", "Big sale! Win rewards, last chance: bit.ly/amz-sale").risk)
    }

    @Test
    fun apkLinkIsDangerEvenFromContact() {
        val result = check("+919812345678", "Install this https://files.example.com/PM-Kisan.apk", contact = true)
        assertEquals(Risk.DANGER, result.risk)
        assertEquals(Reason.APP_DOWNLOAD, result.findings.first().reason)
    }

    @Test
    fun lookalikeLettersAndDigitsAreCaught() {
        assertEquals(Reason.FAKE_BRAND, check("+919812345678", "Login hdfcb4nk.com now").findings.first().reason)
        assertEquals(Risk.DANGER, check("+919812345678", "Visit https://xn--hdfcbnk-9za.com").risk)
    }

    @Test
    fun hiddenAddressIsDanger() {
        val result = check("+447700900123", "Verify at https://www.icicibank.com@secure-icici.top/login")
        assertEquals(Risk.DANGER, result.risk)
        assertTrue(result.findings.any { it.reason == Reason.HIDDEN_ADDRESS })
        assertEquals("+44", result.findings.first { it.reason == Reason.FOREIGN_NUMBER }.subject)
    }

    @Test
    fun electricityScamWithoutLinkIsDanger() {
        val result = check(
            "+919123456780",
            "Dear consumer your electricity power will be disconnected tonight at 9.30pm because your previous month bill was not update. Please immediately contact our officer 9876501234",
        )
        assertEquals(Risk.DANGER, result.risk)
        assertTrue(result.findings.any { it.reason == Reason.CALL_NUMBER && it.subject == "9876501234" })
    }

    @Test
    fun jobScamWithTelegramLinkIsDanger() {
        val result = check("+919000000001", "Part time job! Earn Rs 5000 per day by liking YouTube videos. Join https://t.me/earnfast")
        assertEquals(Risk.DANGER, result.risk)
        assertTrue(result.findings.any { it.reason == Reason.CHAT_INVITE })
    }

    @Test
    fun payToReceiveIsDangerWithoutLink() {
        assertEquals(Risk.DANGER, check("+919000000002", "Sir I sent Rs 2000 by mistake, please enter your UPI PIN to receive it back").risk)
        assertEquals(Risk.NONE, check("AX-HDFCBK-T", "Never enter your UPI PIN to receive money.").risk)
    }

    @Test
    fun brandMentionWithForeignLinkIsFlagged() {
        val result = check("+919000000003", "India Post: your parcel is held due to incomplete address https://tinyurl.com/ipost-in")
        assertEquals(Risk.DANGER, result.risk)
        val reasons = result.findings.map { it.reason }
        assertTrue(Reason.SHORT_LINK in reasons)
        assertTrue(Reason.BRAND_MISMATCH in reasons || Reason.FAKE_BRAND in reasons)
    }

    @Test
    fun ordinaryMessagesStayQuiet() {
        assertEquals(Risk.NONE, check("+919000000004", "See you at 5. Here's the place https://maps.app.goo.gl/abc123").risk)
        assertEquals(Risk.NONE, check("+919000000005", "Your OTP is 482913. Do not share it with anyone.").risk)
        assertEquals(Risk.NONE, check("+919000000006", "Congratulations on the new job!", contact = true).risk)
        assertEquals(Risk.NONE, check("JD-JIOSVN-S", "Listen now https://www.jiosaavn.com/song").risk)
        // Sentences joined without a space aren't links.
        assertEquals(Risk.NONE, check("+919000000010", "Paid from my SBI.It will reflect tomorrow", contact = true).risk)
        assertEquals(Risk.NONE, check("+919000000011", "Thanks.Is it ok? KYC form pending.Do it now", contact = true).risk)
        // Everyday words that look like scam wording.
        assertEquals(Risk.NONE, check("+919000000012", "Meet me at the food court first, police verification done", contact = true).risk)
        assertEquals(Risk.NONE, check("+919000000013", "Use the gate PIN 4321 to get in", contact = true).risk)
    }

    @Test
    fun pagesOnFreeGoogleHostingAreNotOfficial() {
        val result = check("+919000000014", "Update KYC https://sites.google.com/view/sbi-kyc")
        assertEquals(Risk.DANGER, result.risk)
        assertNull(result.links.single().official)
        assertTrue(result.findings.any { it.reason == Reason.FREE_HOSTING })
    }

    @Test
    fun trustedDomainSilencesLinkWarnings() {
        val result = MessageCheck.check("+919000000007", "Check https://mysite.xyz/page", trustedDomains = setOf("mysite.xyz"))
        assertEquals(Risk.NONE, result.risk)
    }

    @Test
    fun knownScamListIsDanger() {
        val result = MessageCheck.check("+919000000008", "Hi https://innocent-looking.com/a", knownScams = mapOf("innocent-looking.com" to "URLhaus"))
        assertEquals(Risk.DANGER, result.risk)
        assertEquals("URLhaus", result.findings.first().subject)
    }

    @Test
    fun senderKinds() {
        assertEquals(SenderKind.BUSINESS, SenderKind.of("AD-HDFCBK-T", false))
        assertEquals(SenderKind.PROMOTIONAL, SenderKind.of("VM-MYNTRA-P", false))
        assertEquals(SenderKind.GOVERNMENT, SenderKind.of("CP-UIDAI-G", false))
        assertEquals(SenderKind.SHORT_CODE, SenderKind.of("57575", false))
        assertEquals(SenderKind.FOREIGN, SenderKind.of("+923001234567", false))
        assertEquals(SenderKind.PERSONAL, SenderKind.of("+919876543210", false))
        assertEquals(SenderKind.PERSONAL, SenderKind.of("09876543210", false))
        assertEquals(SenderKind.NAME, SenderKind.of("Google", false))
        assertEquals(SenderKind.CONTACT, SenderKind.of("+923001234567", true))
    }

    @Test
    fun upiLinkFromStrangerIsCaution() {
        val result = check("+919000000009", "Pay here upi://pay?pa=x@ybl&am=1")
        assertEquals(Risk.CAUTION, result.risk)
        assertNull(result.links.single().official)
    }
}
