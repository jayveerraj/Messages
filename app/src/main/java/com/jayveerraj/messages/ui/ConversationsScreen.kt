package com.jayveerraj.messages.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.jayveerraj.messages.R
import com.jayveerraj.messages.app
import com.jayveerraj.messages.data.Category
import com.jayveerraj.messages.linkcheck.Risk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Filter { ALL, PERSONAL, BUSINESS, PROMOTIONS }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConversationsScreen(activity: MainActivity, viewModel: MainViewModel, setup: Setup, archived: Boolean) {
    val app = activity.app
    val rows by viewModel.rows.collectAsState()
    val settings by app.settings.state.collectAsState()
    val searchResults by viewModel.searchResults.collectAsState()
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<ConversationRow?>(null) }

    val visible = remember(rows, filter, archived, settings.separatePromotions, query, searching) {
        val all = rows.orEmpty().filter { it.archived == archived }
        when {
            searching && query.isNotBlank() -> rows.orEmpty().filter { row ->
                row.title.contains(query, ignoreCase = true) || row.conversation.addresses.any { it.contains(query.filter { c -> c.isLetterOrDigit() }, ignoreCase = true) }
            }
            archived -> all
            else -> when (filter) {
                Filter.ALL -> all.filter { !settings.separatePromotions || it.category != Category.PROMOTIONS }
                Filter.PERSONAL -> all.filter { it.category == Category.PERSONAL }
                Filter.BUSINESS -> all.filter { it.category == Category.BUSINESS }
                Filter.PROMOTIONS -> all.filter { it.category == Category.PROMOTIONS }
            }
        }.sortedWith(compareByDescending<ConversationRow> { it.pinned && !archived }.thenByDescending { it.conversation.date })
    }
    val unreadIn = remember(rows, archived) {
        rows.orEmpty().filter { !it.archived && it.conversation.unread > 0 }.groupBy { it.category }.mapValues { it.value.size }
    }

    Scaffold(
        topBar = {
            if (searching) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { searching = false; query = "" }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    },
                    title = {
                        TextField(
                            value = query,
                            onValueChange = { query = it; viewModel.search(it) },
                            placeholder = { Text(stringResource(R.string.search_hint)) },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    actions = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = ""; viewModel.search("") }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.clear))
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text(stringResource(if (archived) R.string.archived else R.string.app_name)) },
                    navigationIcon = {
                        if (archived) IconButton(onClick = { activity.back() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    },
                    actions = {
                        if (!archived) {
                            IconButton(onClick = { searching = true }) { Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.search)) }
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more)) }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.archived)) },
                                        leadingIcon = { Icon(AppIcons.Archive, null) },
                                        onClick = { menu = false; activity.open(Route.Archived) },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.blocked_messages)) },
                                        leadingIcon = { Icon(AppIcons.Block, null) },
                                        onClick = { menu = false; activity.open(Route.Blocked) },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.recycle_bin)) },
                                        leadingIcon = { Icon(Icons.Filled.Delete, null) },
                                        onClick = { menu = false; activity.open(Route.Bin) },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.settings)) },
                                        leadingIcon = { Icon(Icons.Filled.Settings, null) },
                                        onClick = { menu = false; activity.open(Route.Settings) },
                                    )
                                }
                            }
                        }
                    },
                )
            }
        },
        floatingActionButton = {
            if (!archived && !searching && setup.defaultApp) {
                ExtendedFloatingActionButton(
                    onClick = { activity.open(Route.NewChat()) },
                    icon = { Icon(AppIcons.Chat, contentDescription = null) },
                    text = { Text(stringResource(R.string.start_chat)) },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!archived && !searching) {
                AnimatedVisibility(!setup.complete) { SetupCard(activity, setup) }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChipWithCount(filter == Filter.ALL, stringResource(R.string.filter_all), 0) { filter = Filter.ALL }
                    FilterChipWithCount(filter == Filter.PERSONAL, stringResource(R.string.filter_personal), unreadIn[Category.PERSONAL] ?: 0) { filter = Filter.PERSONAL }
                    FilterChipWithCount(filter == Filter.BUSINESS, stringResource(R.string.filter_business), unreadIn[Category.BUSINESS] ?: 0) { filter = Filter.BUSINESS }
                    FilterChipWithCount(filter == Filter.PROMOTIONS, stringResource(R.string.filter_promotions), unreadIn[Category.PROMOTIONS] ?: 0) { filter = Filter.PROMOTIONS }
                }
            }
            when {
                rows == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                visible.isEmpty() && !(searching && searchResults.isNotEmpty()) -> EmptyState(
                    icon = if (archived) AppIcons.Archive else AppIcons.Sms,
                    title = stringResource(
                        when {
                            searching -> R.string.empty_search
                            archived -> R.string.empty_archived
                            !setup.defaultApp -> R.string.empty_not_default
                            else -> R.string.empty_conversations
                        },
                    ),
                    text = stringResource(
                        when {
                            searching -> R.string.empty_search_info
                            archived -> R.string.empty_archived_info
                            !setup.defaultApp -> R.string.empty_not_default_info
                            else -> R.string.empty_conversations_info
                        },
                    ),
                )
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 96.dp), modifier = Modifier.fillMaxSize()) {
                    items(visible, key = { it.threadId }) { row ->
                        ConversationItem(
                            row,
                            modifier = Modifier.animateItem(),
                            onClick = { activity.open(Route.Thread(row.threadId)) },
                            onLongClick = { actionsFor = row },
                        )
                    }
                    if (searching && searchResults.isNotEmpty()) {
                        item { SectionHeader(stringResource(R.string.search_messages)) }
                        items(searchResults, key = { "s" + it.message.key }) { result ->
                            ListItem(
                                headlineContent = { Text(result.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text(result.message.body, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                trailingContent = { Text(relativeTime(result.message.date), style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.combinedClickable(onClick = { activity.open(Route.Thread(result.message.threadId)) }),
                            )
                        }
                    }
                }
            }
        }
    }

    actionsFor?.let { row -> ConversationActions(activity, row) { actionsFor = null } }
}

@Composable
private fun FilterChipWithCount(selected: Boolean, label: String, count: Int, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label)
                if (count > 0) {
                    Spacer(Modifier.width(6.dp))
                    Badge { Text(count.toString()) }
                }
            }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationItem(row: ConversationRow, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    val c = row.conversation
    val unread = c.unread > 0
    Row(
        modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Avatar(
                row.title.takeIf { row.isContact || c.isGroup },
                row.photo,
                icon = when {
                    c.isGroup -> AppIcons.Group
                    row.category == Category.PROMOTIONS -> AppIcons.Campaign
                    row.category == Category.BUSINESS -> AppIcons.AccountBalance
                    else -> null
                },
            )
            if (row.risk != Risk.NONE) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(20.dp).background(MaterialTheme.colorScheme.surface, CircleShape).padding(2.dp)
                        .background(Warnings.color(row.risk), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Warning, contentDescription = stringResource(R.string.warning_danger), tint = Color.White, modifier = Modifier.size(11.dp))
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (row.pinned) Icon(AppIcons.PushPin, contentDescription = stringResource(R.string.pinned), modifier = Modifier.padding(start = 4.dp).size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                if (row.muted) Icon(AppIcons.NotificationsOff, contentDescription = stringResource(R.string.muted), modifier = Modifier.padding(start = 4.dp).size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (row.risk != Risk.NONE) {
                    Text(
                        stringResource(if (row.risk == Risk.DANGER) R.string.warning_danger else R.string.warning_caution) + " · ",
                        color = Warnings.color(row.risk),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    c.snippet.ifBlank { stringResource(if (c.hasAttachment) R.string.attachment_picture else R.string.no_text) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (unread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                relativeTime(c.date),
                style = MaterialTheme.typography.labelSmall,
                color = if (unread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (unread) {
                Spacer(Modifier.size(4.dp))
                Badge(containerColor = MaterialTheme.colorScheme.primary) { Text(c.unread.toString()) }
            }
        }
    }
}

@Composable
private fun SetupCard(activity: MainActivity, setup: Setup) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val (title, text, action) = when {
                !setup.defaultApp -> Triple(R.string.setup_default_title, R.string.setup_default_text, R.string.setup_default_action)
                setup.missingPermissions.isNotEmpty() -> Triple(R.string.setup_permissions_title, R.string.setup_permissions_text, R.string.setup_permissions_action)
                else -> Triple(R.string.setup_notifications_title, R.string.setup_notifications_text, R.string.setup_notifications_action)
            }
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = {
                when {
                    !setup.defaultApp -> activity.requestDefaultApp()
                    setup.missingPermissions.isNotEmpty() -> activity.requestPermissions()
                    else -> activity.openNotificationSettings()
                }
            }) { Text(stringResource(action)) }
        }
    }
}

@Composable
private fun ConversationActions(activity: MainActivity, row: ConversationRow, onDismiss: () -> Unit) {
    val app = activity.app
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }
    val single = !row.conversation.isGroup
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            Text(row.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            HorizontalDivider()
            SheetAction(AppIcons.PushPin, stringResource(if (row.pinned) R.string.unpin else R.string.pin)) {
                app.threads.setPinned(row.threadId, !row.pinned); onDismiss()
            }
            SheetAction(if (row.archived) AppIcons.Unarchive else AppIcons.Archive, stringResource(if (row.archived) R.string.unarchive else R.string.archive)) {
                app.threads.setArchived(row.threadId, !row.archived); onDismiss()
            }
            SheetAction(AppIcons.MarkUnread, stringResource(if (row.conversation.unread > 0) R.string.mark_read else R.string.mark_unread)) {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        if (row.conversation.unread > 0) app.store.markRead(row.threadId) else app.store.markUnread(row.threadId)
                        app.store.changed()
                    }
                }
                onDismiss()
            }
            SheetAction(AppIcons.NotificationsOff, stringResource(if (row.muted) R.string.unmute else R.string.mute)) {
                app.threads.setMuted(row.threadId, !row.muted); onDismiss()
            }
            if (single) SheetAction(AppIcons.Block, stringResource(R.string.block)) { confirmBlock = true }
            SheetAction(Icons.Filled.Delete, stringResource(R.string.delete_conversation)) { confirmDelete = true }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_conversation_title)) },
            text = { Text(stringResource(R.string.delete_conversation_text)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { withContext(Dispatchers.IO) { Actions.deleteThread(activity, row.threadId) } }
                    confirmDelete = false
                    onDismiss()
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmBlock) {
        BlockDialog(activity, row.conversation.address, row.title, onDone = { confirmBlock = false; onDismiss() })
    }
}

@Composable
fun BlockDialog(activity: MainActivity, address: String, name: String, onDone: () -> Unit) {
    // The activity's scope: the dialog (and its own scope) is gone before blocking finishes.
    val scope = activity.lifecycleScope
    AlertDialog(
        onDismissRequest = onDone,
        icon = { Icon(AppIcons.Block, null) },
        title = { Text(stringResource(R.string.block_title, name)) },
        text = { Text(stringResource(R.string.block_text)) },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { Actions.block(activity, address) }
                    activity.toast(activity.getString(if (ok) R.string.blocked_done else R.string.block_failed))
                    activity.app.store.changed()
                }
                onDone()
            }) { Text(stringResource(R.string.block)) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun SheetAction(icon: ImageVector, label: String, tint: Color = Color.Unspecified, onClick: () -> Unit) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null, tint = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else tint) },
        headlineContent = { Text(label, color = if (tint == Color.Unspecified) Color.Unspecified else tint) },
        modifier = Modifier.combinedClickableCompat(onClick),
    )
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit) = this.combinedClickable(onClick = onClick)
