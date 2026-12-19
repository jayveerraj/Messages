package com.jayveerraj.messages.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jayveerraj.messages.MessagesApp
import com.jayveerraj.messages.data.Categories
import com.jayveerraj.messages.data.Category
import com.jayveerraj.messages.data.Conversation
import com.jayveerraj.messages.data.HeldKind
import com.jayveerraj.messages.data.Message
import com.jayveerraj.messages.linkcheck.Risk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A conversation as the list shows it. */
data class ConversationRow(
    val conversation: Conversation,
    val title: String,
    val photo: Uri?,
    val isContact: Boolean,
    val category: Category,
    /** Risk of the newest message, judged from the list's snippet. */
    val risk: Risk,
    val pinned: Boolean,
    val archived: Boolean,
    val muted: Boolean,
) {
    val threadId: Long get() = conversation.threadId
}

data class SearchResult(val message: Message, val title: String)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MessagesApp

    private val _rows = MutableStateFlow<List<ConversationRow>?>(null)
    /** Null until loaded the first time. */
    val rows: StateFlow<List<ConversationRow>?> = _rows.asStateFlow()

    private val _heldCounts = MutableStateFlow(0 to 0)
    /** Messages in the recycle bin, and blocked messages. */
    val heldCounts: StateFlow<Pair<Int, Int>> = _heldCounts.asStateFlow()

    private val _search = MutableStateFlow<List<SearchResult>>(emptyList())
    val searchResults: StateFlow<List<SearchResult>> = _search.asStateFlow()

    private val reload = MutableStateFlow(0)

    /** The screens, kept here so turning the phone or switching to dark mode keeps them. */
    val stack = mutableStateListOf<Route>(Route.Conversations)

    /** Pictures and files waiting to be sent, by conversation. */
    val attachments = mutableStateMapOf<Long, List<Uri>>()

    /** The conversation the picture or file picker was opened for. */
    var pickingFor = -1L

    fun addAttachments(threadId: Long, uris: List<Uri>) {
        attachments[threadId] = attachments[threadId].orEmpty() + uris
    }

    init {
        viewModelScope.launch {
            combine(app.store.version, app.threads.state, app.settings.state, reload) { _, _, _, _ -> Unit }.collectLatest {
                delay(120)
                _rows.value = withContext(Dispatchers.IO) { load() }
            }
        }
        viewModelScope.launch {
            app.held.version.collectLatest {
                _heldCounts.value = withContext(Dispatchers.IO) { app.held.count(HeldKind.DELETED) to app.held.count(HeldKind.BLOCKED) }
            }
        }
    }

    fun refresh() {
        app.contacts.clear()
        reload.value++
    }

    private fun load(): List<ConversationRow> {
        val prefs = app.threads.state.value
        val country = app.contacts.countryCode
        return app.store.conversations().map { c ->
            val single = c.addresses.size == 1
            val contact = if (single) app.contacts.lookup(c.address) else null
            val title = c.addresses.joinToString(", ") { app.contacts.displayName(it) }
            val risk = if (single) app.scamChecker.assess(c.address, c.snippet).risk else Risk.NONE
            ConversationRow(
                conversation = c,
                title = title,
                photo = contact?.photo,
                isContact = contact != null,
                category = Categories.of(c.addresses, contact != null, country),
                risk = risk,
                pinned = c.threadId in prefs.pinned,
                archived = c.threadId in prefs.archived,
                muted = c.threadId in prefs.muted,
            )
        }
    }

    private var searchJob: kotlinx.coroutines.Job? = null

    fun search(text: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(200)
            _search.value = withContext(Dispatchers.IO) {
                app.store.search(text).map { SearchResult(it, app.contacts.displayName(it.address)) }
            }
        }
    }
}
