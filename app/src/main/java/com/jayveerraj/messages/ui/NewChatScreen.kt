package com.jayveerraj.messages.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jayveerraj.messages.R
import com.jayveerraj.messages.app
import com.jayveerraj.messages.data.Addresses
import com.jayveerraj.messages.data.ContactNumber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class Recipient(val name: String, val number: String)

/** Choosing who to write to: contacts, or any number typed in. Several people make a group. */
@Composable
fun NewChatScreen(activity: MainActivity, route: Route.NewChat) {
    val app = activity.app
    var query by rememberSaveable { mutableStateOf("") }
    val recipients = remember { mutableStateListOf<Recipient>() }
    var contacts by remember { mutableStateOf<List<ContactNumber>>(emptyList()) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        contacts = withContext(Dispatchers.IO) { app.contacts.numbers() }
        runCatching { focus.requestFocus() }
    }
    val matches = remember(query, contacts) {
        val q = query.trim()
        val digits = q.filter { it.isDigit() }
        if (q.isEmpty()) contacts else contacts.filter { c ->
            c.name.contains(q, ignoreCase = true) || (digits.length >= 2 && c.number.filter { it.isDigit() }.contains(digits))
        }
    }

    fun addTyped(): Boolean {
        val typed = Addresses.splitRecipients(query).filter { Addresses.isDialable(it) }
        if (typed.isEmpty()) return false
        typed.forEach { number -> if (recipients.none { Addresses.same(it.number, number) }) recipients += Recipient(app.contacts.format(number), number) }
        query = ""
        return true
    }

    fun go() {
        addTyped()
        if (recipients.isEmpty()) return
        activity.openChat(recipients.map { it.number }, route.text, route.attachments, replaceTop = true)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { activity.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                title = { Text(stringResource(if (route.text != null || route.attachments.isNotEmpty()) R.string.send_to else R.string.new_chat)) },
            )
        },
        floatingActionButton = {
            if (recipients.isNotEmpty() || Addresses.isDialable(query)) {
                ExtendedFloatingActionButton(
                    onClick = { go() },
                    icon = { Icon(Icons.AutoMirrored.Filled.ArrowForward, null) },
                    text = { Text(stringResource(if (recipients.size + (if (Addresses.isDialable(query)) 1 else 0) > 1) R.string.start_group else R.string.next)) },
                    modifier = Modifier.imePadding(),
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (recipients.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    recipients.forEach { r ->
                        InputChip(
                            selected = true,
                            onClick = { recipients.remove(r) },
                            label = { Text(r.name, maxLines = 1) },
                            trailingIcon = { Icon(Icons.Filled.Close, stringResource(R.string.remove), Modifier.size(16.dp)) },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.to_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (!addTyped()) go() }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focus),
            )
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp), modifier = Modifier.imePadding()) {
                if (Addresses.isDialable(query)) {
                    item {
                        ListItem(
                            leadingContent = { Avatar(null, null, size = 40.dp) },
                            headlineContent = { Text(stringResource(R.string.send_to_number, query.trim())) },
                            modifier = Modifier.clickable { addTyped() },
                        )
                    }
                }
                items(matches, key = { it.name + "|" + it.number }) { c ->
                    ListItem(
                        leadingContent = { Avatar(c.name, c.photo, size = 40.dp) },
                        headlineContent = { Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text("${c.label} · ${c.number}", maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                        modifier = Modifier.clickable {
                            if (recipients.none { Addresses.same(it.number, c.number) }) recipients += Recipient(c.name, c.number)
                            query = ""
                        },
                    )
                }
                if (contacts.isEmpty() && !app.contacts.allowed()) {
                    item {
                        Text(
                            stringResource(R.string.contacts_not_allowed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp).fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
