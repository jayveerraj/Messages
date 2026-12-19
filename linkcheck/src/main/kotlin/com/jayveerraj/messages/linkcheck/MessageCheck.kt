package com.jayveerraj.messages.linkcheck

import com.jayveerraj.spamwall.rules.IndianSender
import com.jayveerraj.spamwall.rules.MessageType
import com.jayveerraj.spamwall.rules.SenderId
import java.util.Locale

/** How worried the reader should be about a message or a link. */
enum class Risk { NONE, CAUTION, DANGER }

/** Why a message or link looks risky. The app turns each into a sentence. */
enum class Reason(val risk: Risk) {
    /** The link downloads an Android app (`.apk`), the usual way scams take over a phone. */
    APP_DOWNLOAD(Risk.DANGER),
    /** The link is a bare number like `http://103.24.8.9/`, not a name; real businesses don't do that. */
    IP_ADDRESS(Risk.DANGER),
    /** The address has letters from another alphabet that look like Latin ones. */
    LOOKALIKE_LETTERS(Risk.DANGER),
    /** The address uses a brand's name ([Finding.subject]) but isn't the brand's website. */
    FAKE_BRAND(Risk.DANGER),
    /** Text before an `@` in the address hides the real site: `https://sbi.co.in@evil.xyz` opens evil.xyz. */
    HIDDEN_ADDRESS(Risk.DANGER),
    /** The site is on a scam list ([Finding.subject] names the list). */
    KNOWN_SCAM(Risk.DANGER),
    /** The message talks about a brand ([Finding.subject]) but its link goes somewhere else. */
    BRAND_MISMATCH(Risk.CAUTION),
    /** A link shortener hides where the link goes. */
    SHORT_LINK(Risk.CAUTION),
    /** The address ends in a cheap ending ([Finding.subject], e.g. `.xyz`) that scams favor. */
    RISKY_ENDING(Risk.CAUTION),
    /** The address contains bait words ([Finding.subject]) like "kyc", "reward" or "verify". */
    BAIT_WORDS(Risk.CAUTION),
    /** A free website service anyone can put a page on (`github.io`, `blogspot.com`...). */
    FREE_HOSTING(Risk.CAUTION),
    /** The link opens a WhatsApp or Telegram chat with a stranger. */
    CHAT_INVITE(Risk.CAUTION),
    /** A UPI payment link: opening it starts a payment, not a receipt. */
    PAYMENT_LINK(Risk.CAUTION),
    /** The text uses scam wording ([Finding.theme]). */
    SCAM_WORDS(Risk.CAUTION),
    /** The text threatens or lures, and asks to call a number ([Finding.subject]). */
    CALL_NUMBER(Risk.CAUTION),

    /** Context shown with other reasons: sent from an ordinary mobile number, not a registered business. */
    PERSONAL_NUMBER(Risk.NONE),
    /** Context: sent from a number in another country ([Finding.subject] is its country code). */
    FOREIGN_NUMBER(Risk.NONE),
    /** Context: a sender name that isn't a registered Indian business name. */
    UNVERIFIED_NAME(Risk.NONE),
}

data class Finding(val reason: Reason, val subject: String? = null, val theme: ScamTheme? = null, val risk: Risk = reason.risk)

/** Who a message comes from, as far as the address tells. */
enum class SenderKind {
    /** Someone in the phone's contacts. */
    CONTACT,
    /** An ordinary phone number in the home country. */
    PERSONAL,
    /** A phone number from another country. */
    FOREIGN,
    /** A registered Indian business sending service or transactional messages (`AD-HDFCBK-T`). */
    BUSINESS,
    /** A registered Indian business sending ads (`-P`). */
    PROMOTIONAL,
    /** A registered Indian government sender (`-G`). */
    GOVERNMENT,
    /** A short number such as 57575, used by operators and businesses. */
    SHORT_CODE,
    /** A sender name that isn't in the Indian business format; elsewhere names can be faked. */
    NAME;

    /** Registered senders can't be faked on Indian networks, and must have their links approved. */
    val registered: Boolean get() = this == BUSINESS || this == PROMOTIONAL || this == GOVERNMENT || this == SHORT_CODE

    companion object {
        fun of(address: String, isContact: Boolean, homeCountryCode: String = "91"): SenderKind {
            if (isContact) return CONTACT
            if (SenderId.isName(address)) {
                val indian = IndianSender.parse(address) ?: return NAME
                return when (indian.type) {
                    MessageType.PROMOTIONAL -> PROMOTIONAL
                    MessageType.GOVERNMENT -> GOVERNMENT
                    else -> BUSINESS
                }
            }
            val digits = address.filter { it.isDigit() }
            if (digits.length in 1..8) return SHORT_CODE
            val trimmed = address.trim()
            val international = trimmed.startsWith("+") || trimmed.startsWith("00")
            val number = if (trimmed.startsWith("00")) digits.drop(2) else digits
            return if (international && !number.startsWith(homeCountryCode)) FOREIGN else PERSONAL
        }
    }
}

/** What [MessageCheck] found about one link. */
data class LinkCheck(
    val link: WebLink,
    val risk: Risk,
    val findings: List<Finding>,
    /** The brand whose official website this is, when it is one. */
    val official: Brand?,
)

/** What [MessageCheck] found about a whole message. */
data class Assessment(
    val risk: Risk,
    /** The reasons, most serious first; context reasons ([Risk.NONE]) last. */
    val findings: List<Finding>,
    val links: List<LinkCheck>,
    val themes: Set<ScamTheme>,
    val sender: SenderKind,
) {
    fun linkAt(offset: Int): LinkCheck? = links.firstOrNull { offset >= it.link.start && offset < it.link.end }

    companion object {
        val NONE = Assessment(Risk.NONE, emptyList(), emptyList(), emptySet(), SenderKind.PERSONAL)
    }
}

/**
 * Decides whether a received message looks like a scam, on the phone and without opening any
 * link: opening one would tell the scammer the number is real, and scam pages show harmless
 * content to anything that doesn't look like a person anyway.
 */
object MessageCheck {
    private val baitWords = listOf(
        "kyc", "verify", "verification", "reward", "refund", "claim", "bonus", "prize", "login", "signin",
        "secure", "update", "wallet", "customercare", "helpdesk", "account", "unblock", "reactivate", "gift",
        "lucky", "redeem", "cashback", "parcel", "custom", "penalty", "challan", "electricity", "bill-pay",
    )

    private val freeHosting = listOf(
        "github.io", "netlify.app", "vercel.app", "web.app", "firebaseapp.com", "pages.dev", "workers.dev",
        "blogspot.com", "wixsite.com", "weebly.com", "glitch.me", "herokuapp.com", "000webhostapp.com",
        "ngrok.io", "ngrok-free.app", "trycloudflare.com", "duckdns.org", "onrender.com", "repl.co",
        "sites.google.com", "docs.google.com", "forms.gle", "r2.dev", "framer.website", "godaddysites.com", "wordpress.com",
    )

    private val appFile = Regex("""\.(?:apk|xapk|apks|apkm)$""", RegexOption.IGNORE_CASE)

    fun check(
        sender: String,
        body: String,
        senderIsContact: Boolean = false,
        homeCountryCode: String = "91",
        /** Domains the user said to trust: no warnings for links to them. */
        trustedDomains: Set<String> = emptySet(),
        /** Hosts or domains on a scam list, with the list's name. */
        knownScams: Map<String, String> = emptyMap(),
    ): Assessment {
        val kind = SenderKind.of(sender, senderIsContact, homeCountryCode)
        val links = LinkFinder.find(body).map { checkLink(it, kind, trustedDomains, knownScams) }
        val themes = ScamText.themes(body)
        val findings = mutableListOf<Finding>()
        links.forEach { link -> link.findings.forEach { if (it !in findings) findings += it } }

        val webLinks = links.filter { it.link.isWeb }
        if (kind != SenderKind.CONTACT && !kind.registered && webLinks.isNotEmpty()) {
            for (brand in Brands.mentionedIn(body)) {
                val goesThere = webLinks.any { it.official == brand || Domains.isRestricted(it.link.host) || isTrusted(it.link.host, trustedDomains) }
                if (!goesThere && findings.none { it.subject == brand.name }) findings += Finding(Reason.BRAND_MISMATCH, brand.name)
            }
        }

        // Registered businesses legitimately write "KYC", "reward points" or "urgent"; a contact
        // is someone the reader knows. Only the wording no honest sender uses counts for them.
        val counted = when {
            kind.registered -> emptySet()
            kind == SenderKind.CONTACT -> themes.filter { it.strong }.toSet()
            else -> themes
        }
        val lures = counted - ScamTheme.URGENCY
        var risk = findings.maxOfOrNull { it.risk } ?: Risk.NONE

        if (counted.any { it.strong }) risk = Risk.DANGER
        if (links.isNotEmpty() && lures.isNotEmpty()) risk = Risk.DANGER
        if (risk == Risk.CAUTION && counted.isNotEmpty()) risk = Risk.DANGER
        if (links.isEmpty() && lures.isNotEmpty()) {
            val callNumber = if (ScamText.asksToCall(body)) ScamText.callNumbers(body).firstOrNull() else null
            val threat = lures.any { it == ScamTheme.ACCOUNT_THREAT || it == ScamTheme.DISCONNECTION || it == ScamTheme.PARCEL }
            when {
                callNumber != null && threat -> {
                    findings += Finding(Reason.CALL_NUMBER, callNumber)
                    risk = Risk.DANGER
                }
                callNumber != null -> {
                    findings += Finding(Reason.CALL_NUMBER, callNumber)
                    risk = maxOf(risk, Risk.CAUTION)
                }
                lures.size >= 2 || ScamTheme.URGENCY in counted -> risk = maxOf(risk, Risk.CAUTION)
            }
        }
        if (risk > Risk.NONE) {
            counted.sortedBy { it == ScamTheme.URGENCY }.forEach { findings += Finding(Reason.SCAM_WORDS, theme = it) }
        }
        if (risk == Risk.NONE) return Assessment(Risk.NONE, emptyList(), links, themes, kind)

        when (kind) {
            SenderKind.PERSONAL -> findings += Finding(Reason.PERSONAL_NUMBER)
            SenderKind.FOREIGN -> findings += Finding(Reason.FOREIGN_NUMBER, countryCode(sender))
            SenderKind.NAME -> findings += Finding(Reason.UNVERIFIED_NAME, sender)
            else -> Unit
        }
        val ordered = findings.sortedByDescending { it.risk }
        return Assessment(risk, ordered, links, themes, kind)
    }

    fun checkLink(
        link: WebLink,
        kind: SenderKind = SenderKind.PERSONAL,
        trustedDomains: Set<String> = emptySet(),
        knownScams: Map<String, String> = emptyMap(),
    ): LinkCheck {
        val known = kind == SenderKind.CONTACT || kind.registered
        if (link.scheme == "upi") {
            val findings = if (kind.registered) emptyList() else listOf(Finding(Reason.PAYMENT_LINK))
            return LinkCheck(link, findings.maxOfOrNull { it.risk } ?: Risk.NONE, findings, null)
        }
        if (!link.isWeb) return LinkCheck(link, Risk.NONE, emptyList(), null)
        val host = link.host
        val official = Brands.ownerOf(host)
        if (isTrusted(host, trustedDomains)) return LinkCheck(link, Risk.NONE, emptyList(), official)

        val findings = mutableListOf<Finding>()
        (knownScams[host] ?: knownScams[link.domain])?.let { findings += Finding(Reason.KNOWN_SCAM, it) }
        if (!link.userInfo.isNullOrBlank()) findings += Finding(Reason.HIDDEN_ADDRESS, host)
        if (Domains.isIpAddress(host)) findings += Finding(Reason.IP_ADDRESS, host)
        if (Domains.hasLookalikeLetters(host)) findings += Finding(Reason.LOOKALIKE_LETTERS, Domains.unicode(host))
        val path = link.path.substringBefore('?').substringBefore('#')
        if (appFile.containsMatchIn(path)) findings += Finding(Reason.APP_DOWNLOAD, link.domain)
        if (!known && Domains.chatInvites.any { Domains.matches(host, it) }) findings += Finding(Reason.CHAT_INVITE)

        if (official == null && !Domains.isRestricted(host) && !Domains.isIpAddress(host)) {
            Brands.impersonated(host)?.let { (brand, lookalike) ->
                // A registered sender can't be faked, so a brand word in its link is more
                // likely a coincidence (a shop called "Bhima") unless the letters are disguised.
                val risk = if (kind.registered && !lookalike) Risk.CAUTION else Risk.DANGER
                findings += Finding(Reason.FAKE_BRAND, brand.name, risk = risk)
            }
            if (!known && (host.removePrefix("www.") in Domains.shorteners)) findings += Finding(Reason.SHORT_LINK, link.domain)
            val tld = Domains.tld(host)
            if (tld in Domains.riskyTlds) findings += Finding(Reason.RISKY_ENDING, ".$tld")
            val name = host.removeSuffix(".$tld").lowercase(Locale.ROOT)
            baitWords.firstOrNull { name.contains(it) }?.let { findings += Finding(Reason.BAIT_WORDS, it) }
        }
        // A free hosting service is never a brand's own page, even under a brand's domain (sites.google.com).
        freeHosting.firstOrNull { Domains.matches(host, it) }?.let { findings += Finding(Reason.FREE_HOSTING, it) }
        val risk = findings.maxOfOrNull { it.risk } ?: Risk.NONE
        return LinkCheck(link, risk, findings.sortedByDescending { it.risk }, official.takeIf { findings.isEmpty() })
    }

    private fun isTrusted(host: String, trusted: Set<String>) = trusted.any { Domains.matches(host, it) }

    /** "+1", "+44", "+971" for a foreign number; best effort, from the first digits. */
    fun countryCode(number: String): String {
        val digits = number.trim().removePrefix("+").removePrefix("00").filter { it.isDigit() }
        val code = CountryCodes.prefixOf(digits)
        return "+$code"
    }
}

/** International dialling codes, to name the country of a foreign sender. */
object CountryCodes {
    private val oneDigit = setOf("1", "7")
    private val twoDigit = setOf(
        "20", "27", "30", "31", "32", "33", "34", "36", "39", "40", "41", "43", "44", "45", "46", "47", "48", "49",
        "51", "52", "53", "54", "55", "56", "57", "58", "60", "61", "62", "63", "64", "65", "66", "81", "82", "84",
        "86", "90", "91", "92", "93", "94", "95", "98",
    )

    fun prefixOf(digits: String): String = when {
        digits.take(1) in oneDigit -> digits.take(1)
        digits.take(2) in twoDigit -> digits.take(2)
        else -> digits.take(3)
    }
}
