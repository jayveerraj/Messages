package com.jayveerraj.messages.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jayveerraj.messages.R
import com.jayveerraj.messages.app
import com.jayveerraj.messages.data.GroupSending
import com.jayveerraj.messages.data.HeldKind
import com.jayveerraj.messages.data.HeldMessage
import com.jayveerraj.messages.linkcheck.Domains
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(activity: MainActivity, viewModel: MainViewModel, setup: Setup) {
    val app = activity.app
    val settings by app.settings.state.collectAsState()
    val spamWall by app.spamWall.status.collectAsState()
    val held by viewModel.heldCounts.collectAsState()
    var groupDialog by remember { mutableStateOf(false) }
    val version = remember { runCatching { activity.packageManager.getPackageInfo(activity.packageName, 0).versionName }.getOrNull().orEmpty() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { activity.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                title = { Text(stringResource(R.string.settings)) },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 32.dp)) {
            if (!setup.complete) {
                item { SectionHeader(stringResource(R.string.settings_setup)) }
                if (!setup.defaultApp) item {
                    Row(AppIcons.Sms, stringResource(R.string.setup_default_title), stringResource(R.string.setup_default_text)) { activity.requestDefaultApp() }
                }
                if (setup.missingPermissions.isNotEmpty()) item {
                    Row(Icons.Filled.Warning, stringResource(R.string.setup_permissions_title), stringResource(R.string.setup_permissions_text)) { activity.requestPermissions() }
                }
                if (!setup.notifications) item {
                    Row(Icons.Filled.Notifications, stringResource(R.string.setup_notifications_title), stringResource(R.string.setup_notifications_text)) { activity.openNotificationSettings() }
                }
            }

            item { SectionHeader(stringResource(R.string.settings_safety)) }
            item {
                SwitchRow(AppIcons.Shield, stringResource(R.string.setting_scam_warnings), stringResource(R.string.setting_scam_warnings_info), settings.scamWarnings) { on ->
                    app.settings.update { it.copy(scamWarnings = on) }
                }
            }
            item {
                Row(AppIcons.VerifiedUser, stringResource(R.string.trusted_sites), pluralCount(R.plurals.sites_count, settings.trustedSites.size)) { activity.open(Route.TrustedSites) }
            }
            item {
                Row(AppIcons.Block, stringResource(R.string.blocked_words), pluralCount(R.plurals.words_count, settings.blockedWords.size)) { activity.open(Route.BlockedWords) }
            }
            item {
                Row(AppIcons.Inbox, stringResource(R.string.blocked_messages), pluralCount(R.plurals.messages_count, held.second)) { activity.open(Route.Blocked) }
            }
            item {
                val text = when {
                    spamWall.approved -> stringResource(R.string.spamwall_connected)
                    spamWall.installed -> stringResource(R.string.spamwall_not_connected)
                    else -> stringResource(R.string.spamwall_missing)
                }
                Row(AppIcons.Shield, stringResource(R.string.spamwall), text) {
                    when {
                        spamWall.approved -> app.spamWall.openIntent()?.let { runCatching { activity.startActivity(it) } }
                        spamWall.installed -> activity.connectSpamWall()
                        else -> open(activity, "https://github.com/jayveerraj/SpamWall/releases/latest/download/SpamWall.apk")
                    }
                }
            }

            item { SectionHeader(stringResource(R.string.settings_conversations)) }
            item {
                SwitchRow(AppIcons.Campaign, stringResource(R.string.setting_separate_promotions), stringResource(R.string.setting_separate_promotions_info), settings.separatePromotions) { on ->
                    app.settings.update { it.copy(separatePromotions = on) }
                }
            }
            item {
                SwitchRow(AppIcons.Key, stringResource(R.string.setting_delete_codes), stringResource(R.string.setting_delete_codes_info), settings.deleteOldCodes) { on ->
                    app.settings.update { it.copy(deleteOldCodes = on) }
                }
            }
            item {
                SwitchRow(AppIcons.TextSize, stringResource(R.string.setting_large_text), stringResource(R.string.setting_large_text_info), settings.largeText) { on ->
                    app.settings.update { it.copy(largeText = on) }
                }
            }
            item {
                Row(Icons.Filled.Notifications, stringResource(R.string.setting_notifications), stringResource(R.string.setting_notifications_info)) { activity.openNotificationSettings() }
            }

            item { SectionHeader(stringResource(R.string.settings_sending)) }
            item {
                SwitchRow(AppIcons.MarkUnread, stringResource(R.string.setting_delivery_reports), stringResource(R.string.setting_delivery_reports_info), settings.deliveryReports) { on ->
                    app.settings.update { it.copy(deliveryReports = on) }
                }
            }
            item {
                Row(
                    AppIcons.Group, stringResource(R.string.setting_group),
                    stringResource(if (settings.groupSending == GroupSending.MMS) R.string.group_mms else R.string.group_separate),
                ) { groupDialog = true }
            }
            item {
                SwitchRow(AppIcons.Image, stringResource(R.string.setting_auto_download), stringResource(R.string.setting_auto_download_info), settings.autoDownloadMms) { on ->
                    app.settings.update { it.copy(autoDownloadMms = on) }
                }
            }

            item { SectionHeader(stringResource(R.string.settings_storage)) }
            item { Row(AppIcons.Archive, stringResource(R.string.archived), stringResource(R.string.archived_info)) { activity.open(Route.Archived) } }
            item { Row(Icons.Filled.Delete, stringResource(R.string.recycle_bin), pluralCount(R.plurals.messages_count, held.first)) { activity.open(Route.Bin) } }
            item { Row(AppIcons.Upload, stringResource(R.string.backup), stringResource(R.string.backup_info)) { activity.exportBackup() } }
            item { Row(AppIcons.Download, stringResource(R.string.restore), stringResource(R.string.restore_info)) { activity.importBackup() } }

            item { SectionHeader(stringResource(R.string.settings_about)) }
            item {
                Row(Icons.Filled.Info, stringResource(R.string.about_version, version), stringResource(R.string.about_info)) {
                    open(activity, "https://github.com/jayveerraj/Messages")
                }
            }
        }
    }

    if (groupDialog) {
        AlertDialog(
            onDismissRequest = { groupDialog = false },
            title = { Text(stringResource(R.string.setting_group)) },
            text = {
                Column {
                    GroupSending.entries.forEach { option ->
                        ListItem(
                            leadingContent = { RadioButton(selected = settings.groupSending == option, onClick = null) },
                            headlineContent = { Text(stringResource(if (option == GroupSending.MMS) R.string.group_mms else R.string.group_separate)) },
                            supportingContent = { Text(stringResource(if (option == GroupSending.MMS) R.string.group_mms_info else R.string.group_separate_info)) },
                            modifier = Modifier.clickable {
                                app.settings.update { it.copy(groupSending = option) }
                                groupDialog = false
                            },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { groupDialog = false }) { Text(stringResource(R.string.close)) } },
        )
    }
}

@Composable
private fun pluralCount(id: Int, count: Int): String = pluralStringResource(id, count, count)

@Composable
private fun Row(icon: ImageVector, title: String, text: String?, onClick: () -> Unit) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        headlineContent = { Text(title) },
        supportingContent = text?.let { { Text(it) } },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun SwitchRow(icon: ImageVector, title: String, text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        headlineContent = { Text(title) },
        supportingContent = { Text(text) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
    )
}

/** The recycle bin or the blocked messages: read them, put them back, or delete them for good. */
@Composable
fun HeldScreen(activity: MainActivity, blocked: Boolean) {
    val app = activity.app
    val scope = rememberCoroutineScope()
    val kind = if (blocked) HeldKind.BLOCKED else HeldKind.DELETED
    val version by app.held.version.collectAsState()
    var items by remember { mutableStateOf<List<HeldMessage>>(emptyList()) }
    var names by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var confirmEmpty by remember { mutableStateOf(false) }
    LaunchedEffect(version) {
        withContext(Dispatchers.IO) {
            val list = app.held.list(kind)
            names = list.map { it.address }.distinct().associateWith { app.contacts.displayName(it) }
            items = list
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { activity.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                title = { Text(stringResource(if (blocked) R.string.blocked_messages else R.string.recycle_bin)) },
                actions = {
                    if (items.isNotEmpty()) TextButton(onClick = { confirmEmpty = true }) { Text(stringResource(R.string.empty_all)) }
                },
            )
        },
    ) { padding ->
        if (items.isEmpty()) {
            EmptyState(
                if (blocked) AppIcons.Block else Icons.Filled.Delete,
                stringResource(if (blocked) R.string.empty_blocked else R.string.empty_bin),
                stringResource(if (blocked) R.string.empty_blocked_info else R.string.empty_bin_info),
                Modifier.padding(padding),
            )
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 32.dp)) {
                item {
                    Text(
                        stringResource(if (blocked) R.string.blocked_info else R.string.bin_info),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                items(items, key = { it.id }) { item ->
                    ListItem(
                        headlineContent = { Text(names[item.address] ?: item.address, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        overlineContent = {
                            Text(
                                dateTime(item.date) + (heldReason(item)?.let { " · $it" } ?: ""),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        },
                        supportingContent = { Text(item.body, maxLines = 4, overflow = TextOverflow.Ellipsis) },
                        trailingContent = {
                            Column {
                                IconButton(onClick = { scope.launch(Dispatchers.IO) { Actions.restore(activity, item) } }) {
                                    Icon(AppIcons.Restore, stringResource(R.string.restore_message))
                                }
                                IconButton(onClick = { scope.launch(Dispatchers.IO) { app.held.remove(item.id) } }) {
                                    Icon(Icons.Filled.Close, stringResource(R.string.delete_forever))
                                }
                            }
                        },
                    )
                }
            }
        }
    }
    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text(stringResource(R.string.empty_all_title)) },
            text = { Text(stringResource(R.string.empty_all_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmEmpty = false
                    scope.launch(Dispatchers.IO) { app.held.clear(kind) }
                }) { Text(stringResource(R.string.delete_forever)) }
            },
            dismissButton = { TextButton(onClick = { confirmEmpty = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun heldReason(item: HeldMessage): String? {
    val reason = item.reason ?: return null
    return when {
        reason == "blocked_number" -> stringResource(R.string.held_blocked_number)
        reason.startsWith("word:") -> stringResource(R.string.held_blocked_word, reason.removePrefix("word:"))
        reason.startsWith("spamwall:") -> stringResource(R.string.held_spamwall) + reason.removePrefix("spamwall:").takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
        else -> reason
    }
}

/** Trusted websites or blocked words: a simple list to add to and remove from. */
@Composable
fun WordListScreen(activity: MainActivity, sites: Boolean) {
    val app = activity.app
    val settings by app.settings.state.collectAsState()
    val list = if (sites) settings.trustedSites else settings.blockedWords
    var adding by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }

    fun save(next: List<String>) = app.settings.update { if (sites) it.copy(trustedSites = next) else it.copy(blockedWords = next) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { activity.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                title = { Text(stringResource(if (sites) R.string.trusted_sites else R.string.blocked_words)) },
                actions = { IconButton(onClick = { input = ""; adding = true }) { Icon(Icons.Filled.Add, stringResource(R.string.add)) } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Text(
                    stringResource(if (sites) R.string.trusted_sites_info else R.string.blocked_words_info),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            items(list, key = { it }) { word ->
                ListItem(
                    headlineContent = { Text(if (sites) Domains.unicode(word) else word) },
                    trailingContent = {
                        IconButton(onClick = { save(list - word) }) { Icon(Icons.Filled.Close, stringResource(R.string.remove)) }
                    },
                )
            }
        }
    }
    if (adding) {
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(if (sites) R.string.add_site else R.string.add_word)) },
            text = {
                OutlinedTextField(
                    value = input, onValueChange = { input = it }, singleLine = true,
                    placeholder = { Text(stringResource(if (sites) R.string.add_site_hint else R.string.add_word_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val value = if (sites) siteOf(input) else input.trim()
                    if (value.isNotEmpty()) save((list + value).distinct())
                    adding = false
                }) { Text(stringResource(R.string.add)) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** "https://www.example.co.in/page" -> "example.co.in". */
private fun siteOf(text: String): String {
    val host = text.trim().substringAfter("://").substringBefore('/').substringBefore('?').substringAfter('@').substringBefore(':').lowercase()
    return if (host.contains('.')) Domains.registrable(host) else ""
}
