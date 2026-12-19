package com.jayveerraj.messages.linkcheck

import java.util.Locale

/** The kinds of pressure and bait scam messages use. */
enum class ScamTheme(
    /** True when the theme alone, even without a link, is a near-certain scam. */
    val strong: Boolean = false,
) {
    /** "Your account will be blocked, update KYC / PAN now." */
    ACCOUNT_THREAT,
    /** "Your electricity will be disconnected tonight." */
    DISCONNECTION,
    /** "Congratulations, you won a prize / reward points expire today." */
    PRIZE,
    /** "Your parcel is on hold, pay the customs fee / update the address." */
    PARCEL,
    /** "Part-time job, earn ₹5000 daily by liking videos." */
    JOB,
    /** "Guaranteed returns, crypto, stock tips group." */
    INVESTMENT,
    /** "Pre-approved instant loan." */
    LOAN,
    /** "Digital arrest", a case against you with the police, CBI, customs or TRAI. */
    AUTHORITY(strong = true),
    /** "Enter your UPI PIN / scan this QR code to receive money": a PIN is only ever needed to pay. */
    PAY_TO_RECEIVE(strong = true),
    /** "Share the OTP" with someone. */
    OTP_REQUEST(strong = true),
    /** "Your tax refund / refund is pending." */
    REFUND,
    /** "Install AnyDesk / TeamViewer / this app": remote control of the phone. */
    REMOTE_APP(strong = true),
    /** "Urgent", "within 24 hours", "last chance": pressure not to think. */
    URGENCY,
}

/** Finds [ScamTheme]s in a message's text, in English, Hinglish, Hindi and Gujarati. */
object ScamText {
    private fun words(vararg patterns: String) = Regex(patterns.joinToString("|") { "(?:$it)" }, RegexOption.IGNORE_CASE)

    private val themes: Map<ScamTheme, Regex> = mapOf(
        ScamTheme.ACCOUNT_THREAT to words(
            """\b(?:e-?)?kyc\b""",
            """\b(?:account|a/c|acct|card|sim|wallet|yono|net ?banking)\b[^.!\n]{0,40}\b(?:blocked|block|suspend\w*|deactivat\w*|clos\w*|frozen|freez\w*|expir\w*|hold)\b""",
            """\bpan\b[^.!\n]{0,25}\b(?:update|link|expir\w*|block\w*|invalid)""",
            """\baadha+r\b[^.!\n]{0,25}\b(?:update|link|expir\w*|block\w*|suspend\w*)""",
            """\b(?:update|verify|re-?activate|unblock)\b[^.!\n]{0,25}\b(?:account|kyc|pan|details|card)\b""",
            """khata\s+band""", "केवाईसी", "खाता\\s*बंद", "ખાતું\\s*બંધ",
        ),
        ScamTheme.DISCONNECTION to words(
            """\b(?:electricity|power|bijli|light|connection|gas)\b[^.!\n]{0,40}\b(?:disconnect\w*|cut|kat\w*|band)\b""",
            """\bdisconnect\w*\b[^.!\n]{0,25}\b(?:tonight|today|9[.:]30)""",
            """\b(?:previous|last) month\b[^.!\n]{0,20}\bbill\b[^.!\n]{0,20}\b(?:not|un)\s?(?:paid|update)""",
            "बिजली", "વીજળી", "વીજ\\s*જોડાણ",
        ),
        ScamTheme.PRIZE to words(
            """\b(?:you(?:'ve| have)? won|winner|lottery|lucky draw|jackpot|kbc|scratch card)\b""",
            """\bcongratulations?\b[^\n]{0,60}\b(?:won|selected|reward|prize|gift|cash)""",
            """\breward points?\b[^.!\n]{0,40}\b(?:expir\w*|redeem|worth)""",
            """\bredeem\b[^.!\n]{0,30}\b(?:now|today|before)""",
            "इनाम", "लॉटरी", "ઇનામ", "લોટરી", "inaam",
        ),
        ScamTheme.PARCEL to words(
            """\b(?:parcel|package|shipment|courier|consignment|delivery)\b[^.!\n]{0,50}\b(?:held|pending|on hold|undeliver\w*|fail\w*|return\w*|incomplete|stuck|seized)\b""",
            """\bcustoms?\s+(?:duty|fee|charge|clearance)""",
            """\b(?:update|confirm|incomplete)\b[^.!\n]{0,20}\baddress\b""",
        ),
        ScamTheme.JOB to words(
            """\bpart[- ]?time\b""", """\bwork from home\b""", """\bdaily (?:income|earning|salary|payout)""",
            """\bearn\b[^.!\n]{0,20}(?:rs\.?|₹|inr)?\s?\d[\d,]*\s*(?:/-)?\s*(?:per|a|/)\s*(?:day|daily|hour)""",
            """\b(?:like|subscribe|rate)\b[^.!\n]{0,20}\b(?:videos?|youtube|hotels?|reviews?)\b[^.!\n]{0,30}\b(?:earn|pay|income|salary)""",
            """\b(?:simple|easy) tasks?\b""", """\bhr\b[^.!\n]{0,20}\bwhatsapp\b""",
        ),
        ScamTheme.INVESTMENT to words(
            """\b(?:guaranteed|assured|double|fixed)\b[^.!\n]{0,15}\b(?:returns?|profits?|income|money)\b""",
            """\bcrypto\w*\b""", """\b(?:trading|stock|share market)\s+(?:tips|group|signals?)\b""",
            """\bipo\b[^.!\n]{0,20}\ballot\w*""", """\b\d{2,4}\s?%\s*(?:returns?|profit)""",
        ),
        ScamTheme.LOAN to words(
            """\b(?:pre-?approved|instant|guaranteed)\s+(?:personal\s+)?loan""",
            """\bloan\b[^.!\n]{0,20}\b(?:approved|sanctioned|disbursed without)""",
        ),
        ScamTheme.AUTHORITY to words(
            """\bdigital(?:ly)?\s+arrest""",
            """\b(?:cbi|police|customs|narcotics|ncb|trai|cyber ?cell|cyber ?crime|ed officer|enforcement directorate)\b[^\n]{0,60}\b(?:case (?:registered|filed|against)|arrest\w*|warrant|fir|legal action|illegal|money laundering|suspend\w*)\b""",
            """\b(?:mobile|sim|number)\b[^.!\n]{0,30}\b(?:will be )?(?:blocked|disconnected|suspended)\b[^.!\n]{0,30}\b(?:2|two)\s*hours""",
            "डिजिटल\\s*अरेस्ट",
        ),
        ScamTheme.PAY_TO_RECEIVE to words(
            """(?<!never |not |n't |dont )\b(?:enter|type|use)\b[^.!\n]{0,20}\b(?:upi\s*)?pin\b[^.!\n]{0,30}\b(?:(?:receive|claim|credit|accept)\w*\b|get\b[^.!\n]{0,15}(?:money|payment|amount|rs\b|₹|refund|cashback))""",
            """\bscan\b[^.!\n]{0,20}\bqr\b[^.!\n]{0,30}\b(?:receive|claim|credit)\w*\b""",
            """\bapprove\b[^.!\n]{0,30}\b(?:request|collect)\b[^.!\n]{0,30}\b(?:receive|get|refund|credit)""",
        ),
        ScamTheme.OTP_REQUEST to words(
            """(?<!not |never |n't |dont |do not )\b(?:share|send|tell|forward)\b[^.!\n]{0,15}\b(?:the |your |this )?(?:otp|code|pin)\b[^.!\n]{0,30}\b(?:to|with|on)\b[^.!\n]{0,20}\b(?:us|me|agent|executive|officer|this number|whatsapp)\b""",
        ),
        ScamTheme.REFUND to words(
            """\b(?:tax|income tax|itr|gst|electricity|excess|cashback)\s+refund""",
            """\brefund\b[^.!\n]{0,40}\b(?:pending|approved|initiated|claim|click|link)""",
        ),
        ScamTheme.REMOTE_APP to words(
            """\b(?:anydesk|teamviewer|quick ?support|rustdesk|airdroid|ultraviewer|alpemix)\b""",
            """\b(?:download|install)\b[^.!\n]{0,20}\b(?:\w+\.)?apk\b""",
        ),
        ScamTheme.URGENCY to words(
            """\burgent\w*\b""", """\bimmediate\w*\b""", """\bwithin\s+(?:\d+|24|48)\s*(?:hours?|hrs?|mins?|minutes)""",
            """\b(?:today|tonight)\s+(?:only|itself|before)""", """\blast\s+(?:date|chance|warning|reminder|day)\b""",
            """\bfinal\s+(?:notice|warning|reminder)""", """\bexpir\w*\s+(?:today|tonight|soon)""",
            "तुरंत", "તાત્કાલિક", "turant",
        ),
    )

    /** Every [ScamTheme] [text] uses, in declaration order. */
    fun themes(text: String): Set<ScamTheme> {
        val normalized = text.replace('\u00A0', ' ')
        return themes.filter { (_, regex) -> regex.containsMatchIn(normalized) }.keys
    }

    /** Phone numbers to call written in the text: "call 9876543210", "+91 98765 43210". */
    fun callNumbers(text: String): List<String> =
        Regex("""(?<!\d)(?:\+?\d[\d -]{8,14}\d)(?!\d)""").findAll(text)
            .map { it.value.filter { c -> c.isDigit() || c == '+' } }
            .filter { it.count(Char::isDigit) in 10..13 }
            .toList()

    /** True when [text] tells the reader to call a number ("call us on", "contact immediately"). */
    fun asksToCall(text: String): Boolean =
        Regex("""\b(?:call|contact|dial|whatsapp)\b[^.!\n]{0,25}(?:\+?\d[\d -]{8,14}\d)""", RegexOption.IGNORE_CASE)
            .containsMatchIn(text.lowercase(Locale.ROOT))
}
