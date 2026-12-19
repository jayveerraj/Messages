package com.jayveerraj.messages.data

import com.jayveerraj.messages.linkcheck.SenderKind

/** Finds one-time codes ("OTP", "verification code") in messages. No Android dependency. */
object Otp {
    private val keyword = Regex(
        """\b(?:otp|one[- ]time (?:password|code|pin)|verification code|security code|login code|auth(?:entication|orization)? code|passcode|confirmation code|code is|is your code|your code)\b|ओटीपी|ઓટીપી""",
        RegexOption.IGNORE_CASE,
    )
    private val candidate = Regex("""(?<![\dA-Za-z])(?:[A-Z]{1,2}-)?(\d{4,8})(?![\d])""")
    private val notACode = Regex("""(?:rs\.?|inr|₹|usd|\$|a/c|acct?|account|card|ending|xx|\*\*|no\.?|amt|amount|ref|txn|upi ref)\s*[:.]?\s*$""", RegexOption.IGNORE_CASE)

    /** The code in [text], or null when it isn't a one-time code message. */
    fun find(text: String): String? {
        val hit = keyword.find(text) ?: return null
        val codes = candidate.findAll(text).filter { match ->
            val before = text.substring(maxOf(0, match.range.first - 12), match.range.first)
            val after = text.substring(match.range.last + 1, minOf(text.length, match.range.last + 4))
            // A year, a time or a decimal amount isn't a code.
            !notACode.containsMatchIn(before) && !Regex("""^[.:/,]\d""").containsMatchIn(after) &&
                !Regex("""\d[:/.]$""").containsMatchIn(before)
        }.toList()
        if (codes.isEmpty()) return null
        val center = hit.range.first
        return codes.minBy { kotlin.math.abs(it.range.first - center) }.groupValues[1]
    }
}

/** The tabs of the conversation list. */
enum class Category { PERSONAL, BUSINESS, PROMOTIONS }

object Categories {
    fun of(addresses: List<String>, isContact: Boolean, homeCountryCode: String): Category {
        if (addresses.size != 1) return Category.PERSONAL
        return when (SenderKind.of(addresses.first(), isContact, homeCountryCode)) {
            SenderKind.PROMOTIONAL -> Category.PROMOTIONS
            SenderKind.BUSINESS, SenderKind.GOVERNMENT, SenderKind.SHORT_CODE, SenderKind.NAME -> Category.BUSINESS
            SenderKind.CONTACT, SenderKind.PERSONAL, SenderKind.FOREIGN -> Category.PERSONAL
        }
    }
}

/** How long an SMS is: its parts and the characters left in the last one. */
object SmsLength {
    private val gsm7 = (
        "@£\$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§" +
            "¿abcdefghijklmnopqrstuvwxyzäöñüà"
        ).toSet()
    private val gsm7Extended = "^{}\\[~]|€\u000C".toSet()

    data class Count(val parts: Int, val remaining: Int, val unicode: Boolean)

    fun count(text: String): Count {
        if (text.isEmpty()) return Count(0, 160, false)
        val unicode = text.any { it !in gsm7 && it !in gsm7Extended }
        return if (unicode) {
            val units = text.length
            if (units <= 70) Count(1, 70 - units, true) else {
                val parts = (units + 66) / 67
                Count(parts, parts * 67 - units, true)
            }
        } else {
            val septets = text.sumOf { if (it in gsm7Extended) 2L else 1L }.toInt()
            if (septets <= 160) Count(1, 160 - septets, false) else {
                val parts = (septets + 152) / 153
                Count(parts, parts * 153 - septets, false)
            }
        }
    }
}
