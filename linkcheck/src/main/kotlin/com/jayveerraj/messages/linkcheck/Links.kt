package com.jayveerraj.messages.linkcheck

import java.net.IDN
import java.util.Locale

/** A web address as found in a message, split into the parts the checks look at. */
data class WebLink(
    /** The text as it appears in the message, e.g. `bit.ly/3xYz` or `https://sbi.co.in/kyc`. */
    val text: String,
    /** Where [text] starts and ends in the message body, to make it tappable. */
    val start: Int,
    val end: Int,
    /** `http`, `https`, `upi`... An address written without one is treated as `http`. */
    val scheme: String,
    /** Lower case host as written: `sbi.co.in`, `xn--hdfcbnk-xyz.com`, `192.168.1.1` or Unicode letters. */
    val host: String,
    /** Path, query and fragment, e.g. `/app.apk?ref=1`; empty when there's none. */
    val path: String,
    /** Something written before an `@` in the address (`https://sbi.co.in@evil.xyz`), which browsers ignore. */
    val userInfo: String?,
) {
    /** The part of the host someone registered: `onlinesbi.sbi`, `sbi.co.in`, `bit.ly`. */
    val domain: String get() = Domains.registrable(host)

    /** The address to open in a browser, with a scheme. */
    val url: String
        get() = if (text.contains("://") || scheme == "upi") text else "http://$text"

    val isWeb: Boolean get() = scheme == "http" || scheme == "https"
}

/** Finds web addresses (and UPI payment links) in a message's text. */
object LinkFinder {
    private val tlds = Domains.knownTlds.joinToString("|")

    /**
     * Addresses with a scheme; `www.` addresses; and bare addresses like `bit.ly/abc` or
     * `sbi-kyc.xyz`, which only count when they end in a known top-level domain so that `Rs.500`
     * or `e.g.` aren't taken for links.
     */
    private val pattern = Regex(
        """(?:(?:https?|upi)://[^\s<>"'`]+)""" +
            """|(?:\bwww\.[^\s<>"'`]+)""" +
            """|(?:(?<![@\w.-])(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+(?:$tlds)\b(?::\d{2,5})?(?:/[^\s<>"'`]*)?)""" +
            """|(?:(?<![\w.])\d{1,3}(?:\.\d{1,3}){3}(?::\d{2,5})?/[^\s<>"'`]*)""",
        RegexOption.IGNORE_CASE,
    )

    private const val TRAILING = ".,;:!?'\"»)]}>…।"

    fun find(body: String): List<WebLink> = pattern.findAll(body).mapNotNull { match ->
        var text = match.value
        // Punctuation after an address belongs to the sentence, except a ")" closing a "(" in it.
        while (text.isNotEmpty() && text.last() in TRAILING) {
            if (text.last() == ')' && text.count { it == '(' } >= text.count { it == ')' }) break
            text = text.dropLast(1)
        }
        // An e-mail address: "name@bank.co.in" is not a link.
        if (match.range.last + 1 < body.length && body[match.range.last + 1] == '@' && text.length == match.value.length) return@mapNotNull null
        if (!looksLikeAddress(text)) return@mapNotNull null
        parse(text, match.range.first)
    }.toList()

    /** Endings that are also everyday words, so "pending.Do it" or "my SBI.It will" aren't links. */
    private val wordTlds = setOf("it", "is", "do", "to", "at", "no", "us", "my", "am", "be", "so", "go", "id", "re", "la", "sh", "one", "pro", "fun", "win")

    /**
     * An address written without `http://` or `www.` only counts with a lower-case ending (people
     * joining sentences write "done.Thanks"), and one ending in a common word also needs a path.
     */
    private fun looksLikeAddress(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        if (lower.contains("://") || lower.startsWith("www.") || text.first().isDigit() && Domains.isIpAddress(text.substringBefore('/').substringBefore(':'))) return true
        val host = text.substringBefore('/').substringBefore(':')
        val tld = host.substringAfterLast('.')
        if (tld != tld.lowercase(Locale.ROOT)) return false
        val hasPath = text.length > host.length + 1 && text.contains('/')
        return hasPath || tld !in wordTlds
    }

    /** Splits [text] into a [WebLink]; null when it has no usable host. */
    fun parse(text: String, start: Int = 0): WebLink? {
        val schemeEnd = text.indexOf("://")
        val scheme = if (schemeEnd > 0) text.substring(0, schemeEnd).lowercase(Locale.ROOT) else "http"
        if (scheme == "upi") {
            return WebLink(text, start, start + text.length, scheme, host = "", path = text.substring(schemeEnd + 3), userInfo = null)
        }
        val rest = if (schemeEnd > 0) text.substring(schemeEnd + 3) else text
        val authorityEnd = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
        val authority = rest.substring(0, authorityEnd)
        val path = rest.substring(authorityEnd)
        val at = authority.lastIndexOf('@')
        val userInfo = if (at >= 0) authority.substring(0, at) else null
        val hostPort = if (at >= 0) authority.substring(at + 1) else authority
        val host = hostPort.substringBefore(':').trimEnd('.').lowercase(Locale.ROOT)
        if (host.isEmpty() || !host.contains('.')) return null
        return WebLink(text, start, start + text.length, scheme, host, path, userInfo)
    }
}

/** Facts about domain names: which part is registrable, which endings are risky, which are short links. */
object Domains {
    /** Endings under which people register names one level down: `sbi.co.in`, `bbc.co.uk`. */
    private val secondLevel = setOf(
        "co.in", "net.in", "org.in", "gov.in", "nic.in", "ac.in", "edu.in", "res.in", "gen.in", "firm.in",
        "ind.in", "bank.in", "fin.in", "mil.in",
        "co.uk", "org.uk", "gov.uk", "ac.uk", "me.uk",
        "com.au", "net.au", "org.au", "gov.au", "co.nz", "com.sg", "gov.sg", "com.my", "co.id", "com.ph",
        "com.pk", "gov.pk", "com.bd", "gov.bd", "com.np", "gov.np", "com.lk", "co.jp", "co.kr", "co.za",
        "com.br", "com.cn", "com.hk", "com.tw", "com.tr", "com.mx", "com.ar", "com.ng", "co.ke", "ae.org",
        "co.ae", "gov.ae", "com.sa", "gov.sa", "com.qa", "com.kw", "com.om", "com.eg",
        // Free subdomain hosts: each customer's name is its own site.
        "github.io", "netlify.app", "vercel.app", "web.app", "firebaseapp.com", "pages.dev", "workers.dev",
        "blogspot.com", "wixsite.com", "weebly.com", "glitch.me", "herokuapp.com", "000webhostapp.com",
        "ngrok.io", "ngrok-free.app", "trycloudflare.com", "duckdns.org", "onrender.com", "repl.co",
    )

    /**
     * Endings only a vetted organization can register: Indian government (`gov.in`, `nic.in`),
     * banks (`bank.in`, required of Indian banks from 2025), and brand endings like `.sbi`.
     */
    private val restricted = listOf("gov.in", "nic.in", "bank.in", "fin.in", "mil.in", "sbi", "gov", "mil", "edu", "gov.uk")

    /**
     * Endings that cost next to nothing and are used far more by scams than by real businesses
     * (Spamhaus and Interisle studies of abused top-level domains).
     */
    val riskyTlds = setOf(
        "xyz", "top", "click", "link", "live", "icu", "buzz", "cfd", "sbs", "rest", "monster", "quest", "bond",
        "cyou", "lol", "mom", "tk", "ml", "ga", "cf", "gq", "pw", "work", "loan", "win", "bid", "vip", "fun",
        "online", "site", "website", "space", "store", "shop", "club", "today", "support", "help", "zip", "mov",
        "rocks", "beauty", "hair", "skin", "makeup", "boats", "autos", "yachts", "homes", "motorcycles", "lat",
        "cam", "uno", "gdn", "kim", "men", "date", "racing", "review", "stream", "download", "trade", "party",
        "science", "accountant", "cricket", "faith", "su",
    )

    /** Link shorteners hide where a link really goes. */
    val shorteners = setOf(
        "bit.ly", "bitly.com", "tinyurl.com", "t.co", "goo.gl", "ow.ly", "is.gd", "v.gd", "cutt.ly", "rb.gy",
        "shorturl.at", "tiny.cc", "rebrand.ly", "s.id", "t.ly", "bl.ink", "buff.ly", "surl.li", "clck.ru",
        "u.to", "x.co", "adf.ly", "shorte.st", "ouo.io", "short.gy", "shrtco.de", "tinu.be", "lnkd.in",
        "qrco.de", "urlz.fr", "2u.pm", "cutt.us", "shorturl.asia", "linktr.ee", "ln.run", "l.ead.me",
        "1kx.in", "smsg.io", "wa.link", "trk.li", "zurl.co", "dub.sh", "tiny.one", "tny.im", "s.yam.com",
        "ow.ly", "mcaf.ee", "snip.ly", "bit.do", "soo.gd", "lc.cx", "tinyurl.ae", "shorturl.ws",
    )

    /** Links that open a chat with a stranger, the usual next step of job and investment scams. */
    val chatInvites = setOf("wa.me", "chat.whatsapp.com", "api.whatsapp.com", "t.me", "telegram.me", "telegram.dog")

    /** Top-level domains [LinkFinder] accepts in addresses written without `http://` or `www.`. */
    val knownTlds: List<String> = (
        listOf(
            "com", "net", "org", "info", "biz", "in", "co", "io", "me", "ly", "gl", "gd", "to", "cc", "tv", "app",
            "dev", "page", "gov", "edu", "mobi", "pro", "asia", "life", "world", "digital", "cloud", "tech",
            "one", "sbi", "bank", "ai", "uk", "us", "au", "ca", "de", "fr", "nl", "sg", "ae", "pk", "bd", "np",
            "lk", "my", "id", "ph", "vn", "th", "hk", "tw", "jp", "kr", "cn", "ru", "ws", "news", "media",
            "network", "money", "finance", "services", "solutions", "agency", "email", "eu", "it", "es",
            "ch", "se", "no", "fi", "pl", "cz", "tr", "ir", "sa", "qa", "kw", "om", "ng", "ke", "za", "br",
            "mx", "ar", "nz", "ie", "be", "at", "dk", "pt", "gr", "ro", "hu", "ua", "il", "eg", "ma", "gg",
            "fm", "am", "ac", "sh", "la", "su", "re", "do", "run", "pm", "ink", "is", "fr",
        ) + riskyTlds
        ).distinct().sortedByDescending { it.length }

    /** The registrable part of [host]: `www.onlinesbi.sbi` -> `onlinesbi.sbi`, `a.b.co.in` -> `b.co.in`. */
    fun registrable(host: String): String {
        val labels = host.lowercase(Locale.ROOT).trimEnd('.').split('.')
        if (labels.size <= 2) return labels.joinToString(".")
        val lastTwo = labels.takeLast(2).joinToString(".")
        return labels.takeLast(if (lastTwo in secondLevel) 3 else 2).joinToString(".")
    }

    /** `.xyz` for `sbi-kyc.xyz`. */
    fun tld(host: String): String = host.substringAfterLast('.')

    fun isRestricted(host: String): Boolean = restricted.any { host == it || host.endsWith(".$it") }

    fun isIpAddress(host: String): Boolean =
        host.split('.').let { parts -> parts.size == 4 && parts.all { p -> p.isNotEmpty() && p.length <= 3 && p.all(Char::isDigit) } } ||
            host.startsWith("[")

    /**
     * True when [host] is written in or encodes non-Latin letters (`xn--` punycode), which can
     * make a fake address look exactly like a real one: `һdfcbank.com` with a Cyrillic `һ`.
     */
    fun hasLookalikeLetters(host: String): Boolean {
        if (host.split('.').any { it.startsWith("xn--") }) return true
        return host.any { it.code > 127 }
    }

    /** [host] in Unicode, so `xn--...` shows the letters a browser would show. */
    fun unicode(host: String): String = runCatching { IDN.toUnicode(host, IDN.ALLOW_UNASSIGNED) }.getOrDefault(host)

    fun matches(host: String, domain: String): Boolean = host == domain || host.endsWith(".$domain")
}
