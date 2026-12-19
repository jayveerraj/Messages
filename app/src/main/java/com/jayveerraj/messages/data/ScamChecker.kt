package com.jayveerraj.messages.data

import android.util.LruCache
import com.jayveerraj.messages.MessagesApp
import com.jayveerraj.messages.linkcheck.Assessment
import com.jayveerraj.messages.linkcheck.LinkFinder
import com.jayveerraj.messages.linkcheck.MessageCheck

/**
 * Runs [MessageCheck] on received messages with what the app knows: whether the sender is a
 * contact, the SIM's country, the sites the user trusts and SpamWall's scam website lists.
 */
class ScamChecker(private val app: MessagesApp) {
    private val cache = LruCache<String, Assessment>(400)

    fun clear() = cache.evictAll()

    /** Blocking (contacts and SpamWall). Sent messages and warnings turned off give [Assessment.NONE]. */
    fun assess(message: Message): Assessment {
        if (!message.incoming) return Assessment.NONE
        return assess(message.address, message.body)
    }

    /** Cached by sender and text, so the conversation list can ask for every conversation. */
    fun assess(address: String, body: String): Assessment {
        if (!app.settings.current.scamWarnings || body.isBlank()) return Assessment.NONE
        val key = address + "\u0000" + body
        cache.get(key)?.let { return it }
        return check(address, body).also { cache.put(key, it) }
    }

    private fun check(address: String, body: String): Assessment {
        val hosts = LinkFinder.find(body).filter { it.isWeb }.flatMap { listOf(it.host, it.domain) }.distinct()
        val scams = runCatching { app.spamWall.scamSites(hosts) }.getOrDefault(emptyMap())
        return MessageCheck.check(
            sender = address,
            body = body,
            senderIsContact = app.contacts.isContact(address),
            homeCountryCode = app.contacts.countryCode,
            trustedDomains = app.settings.current.trustedSites.toSet(),
            knownScams = scams,
        )
    }
}
