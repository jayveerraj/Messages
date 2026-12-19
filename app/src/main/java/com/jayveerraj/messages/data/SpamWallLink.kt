package com.jayveerraj.messages.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.BlockedNumberContract
import android.telephony.SubscriptionManager
import com.jayveerraj.spamwall.client.SpamWallClient
import com.jayveerraj.spamwall.client.SpamWallContract
import com.jayveerraj.spamwall.client.SpamWallVerdict
import com.jayveerraj.spamwall.rules.Channel
import com.jayveerraj.spamwall.rules.RuleAction
import com.jayveerraj.spamwall.rules.RuleScope
import com.jayveerraj.spamwall.rules.SenderId
import com.jayveerraj.spamwall.rules.SenderPattern
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Messages' connection to SpamWall: approval state, verdicts for senders, block rules and scam
 * website lists. Everything degrades to "nothing" when SpamWall is missing or hasn't approved
 * Messages, and Messages keeps blocking with Android's own blocked numbers.
 */
class SpamWallLink(context: Context) {
    val client = SpamWallClient(context)
    private val appContext = context.applicationContext

    data class Status(val installed: Boolean = false, val approved: Boolean = false)

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    suspend fun refresh(): Status = withContext(Dispatchers.IO) { refreshBlocking() }

    @Volatile private var checkedAt = 0L

    fun refreshBlocking(): Status {
        val installed = client.isInstalled()
        val next = Status(installed = installed, approved = installed && client.isApproved())
        _status.value = next
        checkedAt = System.currentTimeMillis()
        return next
    }

    /** The status, asked again when it's older than a few minutes (e.g. in a receiver's fresh process). */
    private fun current(): Status =
        if (System.currentTimeMillis() - checkedAt > STATUS_MAX_AGE_MS) refreshBlocking() else _status.value

    fun requestAccessIntent(): Intent = client.requestAccessIntent()

    fun openIntent(): Intent? = appContext.packageManager.getLaunchIntentForPackage(SpamWallContract.PACKAGE)

    /** SpamWall's verdict for a message from [address], recorded in its history. Blocking call. */
    fun screen(address: String): SpamWallVerdict? {
        if (!current().approved) return null
        return client.check(Channel.MESSAGE, address, record = true)
    }

    /** A message Messages blocked by its own logic (a blocked word), shown in SpamWall's history. */
    fun log(address: String, label: String) {
        if (current().approved) client.log(Channel.MESSAGE, address, RuleAction.BLOCK, label)
    }

    /** Adds an "always block" rule for [address]; Indian sender names match through any operator. */
    fun block(address: String, label: String): Boolean {
        if (!current().approved) return false
        val pattern = if (SenderId.isName(address)) SenderPattern.forSender(address) else
            client.check(Channel.MESSAGE, address)?.display ?: return false
        val scope = if (SenderId.isName(address)) RuleScope.MESSAGES else RuleScope.BOTH
        return runCatching { client.addRule(pattern, RuleAction.BLOCK, label, scope) }.getOrNull() != null
    }

    /**
     * Hosts among [hosts] that a scam website list subscribed in SpamWall contains, with the
     * list's name. Empty when SpamWall is missing, not approved, or too old to have lists.
     */
    fun scamSites(hosts: Collection<String>): Map<String, String> {
        if (hosts.isEmpty() || !current().approved) return emptyMap()
        return client.checkSites(hosts.toList()) ?: emptyMap()
    }

    private companion object {
        const val STATUS_MAX_AGE_MS = 5 * 60 * 1000L
    }
}

/** Android's own blocked numbers, which every app and the network stack respect. */
object SystemBlocking {
    fun canBlock(context: Context): Boolean = runCatching { BlockedNumberContract.canCurrentUserBlockNumbers(context) }.getOrDefault(false)

    fun isBlocked(context: Context, address: String): Boolean =
        runCatching { BlockedNumberContract.isBlocked(context, address) }.getOrDefault(false)

    fun block(context: Context, address: String): Boolean = runCatching {
        val values = ContentValues().apply { put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, address) }
        context.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values) != null
    }.getOrDefault(false)

    fun unblock(context: Context, address: String): Boolean =
        runCatching { BlockedNumberContract.unblock(context, address) > 0 }.getOrDefault(false)
}

/** The phone's active SIMs. */
object Sims {
    fun active(context: Context): List<Sim> = runCatching {
        val manager = context.getSystemService(SubscriptionManager::class.java)
        @Suppress("MissingPermission")
        manager.activeSubscriptionInfoList.orEmpty().map { info ->
            Sim(info.subscriptionId, info.simSlotIndex, info.displayName?.toString()?.takeIf { it.isNotBlank() } ?: "SIM ${info.simSlotIndex + 1}")
        }.sortedBy { it.slot }
    }.getOrDefault(emptyList())

    fun defaultSmsSubId(): Int = SubscriptionManager.getDefaultSmsSubscriptionId()
}
