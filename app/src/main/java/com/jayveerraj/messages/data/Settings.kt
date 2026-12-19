package com.jayveerraj.messages.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/** How a message to several people is sent. */
enum class GroupSending {
    /** One MMS everyone gets, and everyone sees the replies (needs mobile data). */
    MMS,
    /** A separate SMS to each person; replies come back in each person's own conversation. */
    SEPARATE_SMS,
}

data class SettingsState(
    /** Check received messages and their links for scams and show warnings. */
    val scamWarnings: Boolean = true,
    /** Promotional senders (Indian `-P` names) get their own tab instead of filling "All". */
    val separatePromotions: Boolean = true,
    /** Ask the network to confirm delivery of each sent SMS. */
    val deliveryReports: Boolean = false,
    val groupSending: GroupSending = GroupSending.MMS,
    /** Download pictures and other MMS as soon as they're announced. */
    val autoDownloadMms: Boolean = true,
    /** Delete one-time codes a day after they arrive. */
    val deleteOldCodes: Boolean = false,
    /** Bigger message text, for reading without glasses. */
    val largeText: Boolean = false,
    /** Messages containing one of these words are blocked. */
    val blockedWords: List<String> = emptyList(),
    /** Websites the user said to trust: their links never get warnings. */
    val trustedSites: List<String> = emptyList(),
) {
    /** The blocked word [body] contains, if any. */
    fun blockedWordIn(body: String): String? = blockedWords.firstOrNull { it.isNotBlank() && body.contains(it, ignoreCase = true) }
}

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<SettingsState> = _state.asStateFlow()
    val current: SettingsState get() = _state.value

    fun update(transform: (SettingsState) -> SettingsState) {
        val next = transform(_state.value)
        prefs.edit {
            putBoolean(KEY_SCAM_WARNINGS, next.scamWarnings)
            putBoolean(KEY_SEPARATE_PROMOTIONS, next.separatePromotions)
            putBoolean(KEY_DELIVERY_REPORTS, next.deliveryReports)
            putString(KEY_GROUP_SENDING, next.groupSending.name)
            putBoolean(KEY_AUTO_DOWNLOAD, next.autoDownloadMms)
            putBoolean(KEY_DELETE_CODES, next.deleteOldCodes)
            putBoolean(KEY_LARGE_TEXT, next.largeText)
            putString(KEY_BLOCKED_WORDS, JSONArray(next.blockedWords).toString())
            putString(KEY_TRUSTED_SITES, JSONArray(next.trustedSites).toString())
        }
        _state.value = next
    }

    private fun read(): SettingsState {
        val d = SettingsState()
        return SettingsState(
            scamWarnings = prefs.getBoolean(KEY_SCAM_WARNINGS, d.scamWarnings),
            separatePromotions = prefs.getBoolean(KEY_SEPARATE_PROMOTIONS, d.separatePromotions),
            deliveryReports = prefs.getBoolean(KEY_DELIVERY_REPORTS, d.deliveryReports),
            groupSending = GroupSending.entries.firstOrNull { it.name == prefs.getString(KEY_GROUP_SENDING, null) } ?: d.groupSending,
            autoDownloadMms = prefs.getBoolean(KEY_AUTO_DOWNLOAD, d.autoDownloadMms),
            deleteOldCodes = prefs.getBoolean(KEY_DELETE_CODES, d.deleteOldCodes),
            largeText = prefs.getBoolean(KEY_LARGE_TEXT, d.largeText),
            blockedWords = readList(KEY_BLOCKED_WORDS),
            trustedSites = readList(KEY_TRUSTED_SITES),
        )
    }

    private fun readList(key: String): List<String> = prefs.getString(key, null)?.let { json ->
        runCatching { JSONArray(json).let { array -> List(array.length()) { array.getString(it) } } }.getOrNull()
    }.orEmpty()

    private companion object {
        const val KEY_SCAM_WARNINGS = "scam_warnings"
        const val KEY_SEPARATE_PROMOTIONS = "separate_promotions"
        const val KEY_DELIVERY_REPORTS = "delivery_reports"
        const val KEY_GROUP_SENDING = "group_sending"
        const val KEY_AUTO_DOWNLOAD = "auto_download_mms"
        const val KEY_DELETE_CODES = "delete_old_codes"
        const val KEY_LARGE_TEXT = "large_text"
        const val KEY_BLOCKED_WORDS = "blocked_words"
        const val KEY_TRUSTED_SITES = "trusted_sites"
    }
}

/** Per-conversation choices kept by Messages itself: pinned, archived, muted, drafts. */
class ThreadPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("threads", Context.MODE_PRIVATE)

    data class State(val pinned: Set<Long> = emptySet(), val archived: Set<Long> = emptySet(), val muted: Set<Long> = emptySet())

    private val _state = MutableStateFlow(read())
    val state: StateFlow<State> = _state.asStateFlow()

    private fun read() = State(
        pinned = ids(KEY_PINNED),
        archived = ids(KEY_ARCHIVED),
        muted = ids(KEY_MUTED),
    )

    private fun ids(key: String): Set<Long> = prefs.getStringSet(key, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    private fun write(key: String, ids: Set<Long>) {
        prefs.edit { putStringSet(key, ids.map { it.toString() }.toSet()) }
        _state.value = read()
    }

    fun setPinned(threadId: Long, pinned: Boolean) = write(KEY_PINNED, toggle(_state.value.pinned, threadId, pinned))
    fun setArchived(threadId: Long, archived: Boolean) = write(KEY_ARCHIVED, toggle(_state.value.archived, threadId, archived))
    fun setMuted(threadId: Long, muted: Boolean) = write(KEY_MUTED, toggle(_state.value.muted, threadId, muted))

    fun isMuted(threadId: Long) = threadId in _state.value.muted
    fun isArchived(threadId: Long) = threadId in _state.value.archived

    /** Forgets a deleted conversation. */
    fun forget(threadId: Long) {
        val s = _state.value
        prefs.edit {
            putStringSet(KEY_PINNED, (s.pinned - threadId).map { it.toString() }.toSet())
            putStringSet(KEY_ARCHIVED, (s.archived - threadId).map { it.toString() }.toSet())
            putStringSet(KEY_MUTED, (s.muted - threadId).map { it.toString() }.toSet())
            remove(KEY_DRAFT + threadId)
        }
        _state.value = read()
    }

    fun draft(threadId: Long): String = prefs.getString(KEY_DRAFT + threadId, null).orEmpty()

    fun setDraft(threadId: Long, text: String) {
        prefs.edit { if (text.isBlank()) remove(KEY_DRAFT + threadId) else putString(KEY_DRAFT + threadId, text) }
    }

    private fun toggle(set: Set<Long>, id: Long, on: Boolean) = if (on) set + id else set - id

    private companion object {
        const val KEY_PINNED = "pinned"
        const val KEY_ARCHIVED = "archived"
        const val KEY_MUTED = "muted"
        const val KEY_DRAFT = "draft_"
    }
}
