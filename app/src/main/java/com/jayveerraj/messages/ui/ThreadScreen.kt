package com.jayveerraj.messages.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.jayveerraj.messages.R
import com.jayveerraj.messages.app
import com.jayveerraj.messages.data.Addresses
import com.jayveerraj.messages.data.ContactInfo
import com.jayveerraj.messages.data.Message
import com.jayveerraj.messages.data.MessageStatus
import com.jayveerraj.messages.data.Otp
import com.jayveerraj.messages.data.Sim
import com.jayveerraj.messages.data.Sims
import com.jayveerraj.messages.data.SmsLength
import com.jayveerraj.messages.linkcheck.Assessment
import com.jayveerraj.messages.linkcheck.LinkCheck
import com.jayveerraj.messages.linkcheck.LinkFinder
import com.jayveerraj.messages.linkcheck.MessageCheck
import com.jayveerraj.messages.linkcheck.Risk
import com.jayveerraj.messages.linkcheck.SenderKind
import com.jayveerraj.messages.mms.MmsDownloads
import com.jayveerraj.messages.notify.Notifications
import com.jayveerraj.messages.sms.sendText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

private class ThreadData(
    val addresses: List<String>,
    val contacts: Map<String, ContactInfo?>,
    val names: Map<String, String>,
    val messages: List<Message>,
    val assessments: Map<String, Assessment>,
    val kind: SenderKind,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ThreadScreen(activity: MainActivity, route: Route.Thread) {
    val app = activity.app
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val threadId = route.threadId
    val version by app.store.version.collectAsState()
    val scheduled by app.scheduler.items.collectAsState()
    val threadPrefs by app.threads.state.collectAsState()
    var data by remember { mutableStateOf<ThreadData?>(null) }
    var sims by remember { mutableStateOf<List<Sim>>(emptyList()) }

    // Messages only count as read while the conversation is really on screen.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val onScreen = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(threadId, version, scheduled, onScreen) {
        data = withContext(Dispatchers.IO) {
            val addresses = app.store.threadAddresses(threadId)
            val contacts = addresses.associateWith { app.contacts.lookup(it) }
            val messages = app.store.messages(threadId) + app.scheduler.forThread(threadId).map { it.asMessage() }
            val assessments = messages.filter { it.incoming }.associate { it.key to app.scamChecker.assess(it) }
            if (onScreen) {
                if (messages.any { it.incoming && !it.read }) app.store.markRead(threadId)
                Notifications.cancelThread(context, threadId)
            }
            ThreadData(
                addresses = addresses,
                contacts = contacts,
                names = addresses.associateWith { app.contacts.displayName(it) },
                messages = messages.sortedBy { it.date },
                assessments = assessments,
                kind = if (addresses.size == 1) SenderKind.of(addresses.first(), contacts.values.firstOrNull() != null, app.contacts.countryCode) else SenderKind.CONTACT,
            )
        }
    }
    LaunchedEffect(Unit) { sims = withContext(Dispatchers.IO) { Sims.active(context) } }

    val d = data
    val addresses = d?.addresses.orEmpty()
    val title = addresses.joinToString(", ") { d?.names?.get(it) ?: it }
    val single = addresses.size == 1
    val address = addresses.firstOrNull().orEmpty()
    val canReply = addresses.isNotEmpty() && addresses.none { a -> a.any { it.isLetter() } }
    val pinned = threadId in threadPrefs.pinned
    val archived = threadId in threadPrefs.archived
    val muted = threadId in threadPrefs.muted

    var menu by remember { mutableStateOf(false) }
    var linkSheet by remember { mutableStateOf<LinkCheck?>(null) }
    var messageMenu by remember { mutableStateOf<Message?>(null) }
    var reportFor by remember { mutableStateOf<Message?>(null) }
    var details by remember { mutableStateOf<Message?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }
    var blocked by remember { mutableStateOf(false) }
    LaunchedEffect(address, version) { if (single) blocked = withContext(Dispatchers.IO) { Actions.isBlocked(context, address) } }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { activity.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val contact = d?.contacts?.get(address)
                        Avatar(
                            if (contact != null || !single) title else null, contact?.photo, size = 38.dp,
                            icon = when {
                                !single -> AppIcons.Group
                                d?.kind?.registered == true -> AppIcons.AccountBalance
                                else -> null
                            },
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val subtitle = when {
                                !single -> pluralStringResource(R.plurals.people_count, addresses.size, addresses.size)
                                contact != null -> app.contacts.format(address)
                                else -> senderKindLabel(d?.kind)
                            }
                            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                },
                actions = {
                    if (single && canReply) {
                        IconButton(onClick = { runCatching { activity.startActivity(Actions.dialIntent(address)) } }) {
                            Icon(Icons.Filled.Call, contentDescription = stringResource(R.string.call))
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (single && canReply && d?.contacts?.get(address) == null) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.add_contact)) }, leadingIcon = { Icon(AppIcons.PersonAdd, null) }, onClick = {
                                    menu = false
                                    runCatching { activity.startActivity(Actions.addContactIntent(address)) }
                                })
                            }
                            DropdownMenuItem(text = { Text(stringResource(if (pinned) R.string.unpin else R.string.pin)) }, leadingIcon = { Icon(AppIcons.PushPin, null) }, onClick = {
                                menu = false; app.threads.setPinned(threadId, !pinned)
                            })
                            DropdownMenuItem(text = { Text(stringResource(if (archived) R.string.unarchive else R.string.archive)) }, leadingIcon = { Icon(AppIcons.Archive, null) }, onClick = {
                                menu = false; app.threads.setArchived(threadId, !archived); if (!archived) activity.back()
                            })
                            DropdownMenuItem(text = { Text(stringResource(if (muted) R.string.unmute else R.string.mute)) }, leadingIcon = { Icon(AppIcons.NotificationsOff, null) }, onClick = {
                                menu = false; app.threads.setMuted(threadId, !muted)
                            })
                            if (single) {
                                DropdownMenuItem(text = { Text(stringResource(if (blocked) R.string.unblock else R.string.block)) }, leadingIcon = { Icon(AppIcons.Block, null) }, onClick = {
                                    menu = false
                                    if (blocked) scope.launch {
                                        withContext(Dispatchers.IO) { Actions.unblock(context, address) }
                                        blocked = false
                                    } else confirmBlock = true
                                })
                            }
                            DropdownMenuItem(text = { Text(stringResource(R.string.delete_conversation)) }, leadingIcon = { Icon(Icons.Filled.Delete, null) }, onClick = {
                                menu = false; confirmDelete = true
                            })
                        }
                    }
                },
            )
        },
        bottomBar = {
            Column(Modifier.navigationBarsPadding().imePadding()) {
                when {
                    !activity.isDefaultApp() -> NoReplyNote(stringResource(R.string.not_default_note))
                    d != null && !canReply && addresses.isNotEmpty() -> NoReplyNote(stringResource(R.string.cannot_reply))
                    d != null -> Composer(activity, threadId, addresses, sims, d.messages.lastOrNull { it.subId >= 0 }?.subId ?: -1, route)
                }
            }
        },
    ) { padding ->
        val messages = d?.messages.orEmpty()
        val listState = rememberLazyListState()
        LaunchedEffect(messages.size) { if (messages.isNotEmpty()) listState.scrollToItem(0) }
        LazyColumn(
            state = listState,
            reverseLayout = true,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            val reversed = messages.asReversed()
            reversed.forEachIndexed { index, message ->
                item(key = message.key) {
                    MessageItem(
                        message = message,
                        assessment = d?.assessments?.get(message.key) ?: Assessment.NONE,
                        senderName = if (!single && message.incoming) d?.names?.get(message.address) ?: app.contacts.displayName(message.address) else null,
                        showStatus = index == 0 || message.status == MessageStatus.FAILED || message.status == MessageStatus.SCHEDULED,
                        onLink = { linkSheet = it },
                        onLongPress = { messageMenu = message },
                        onReport = { reportFor = message },
                        onRetry = { scope.launch { withContext(Dispatchers.IO) { retry(activity, message, addresses) } } },
                        onDownload = { scope.launch { withContext(Dispatchers.IO) { MmsDownloads.retry(context, message.uri) } } },
                        onCancelScheduled = { app.scheduler.cancel(message.scheduledId) },
                    )
                }
                val older = reversed.getOrNull(index + 1)
                if (older == null || !sameDay(older.date, message.date)) {
                    item(key = "day-${message.key}") {
                        Text(
                            dayLabel(message.date),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
        }
    }

    linkSheet?.let { LinkSheet(it) { linkSheet = null } }
    reportFor?.let { message -> ReportSheet(activity, message, d?.names?.get(message.address) ?: message.address) { reportFor = null } }
    details?.let { message -> DetailsDialog(message, d?.names?.get(message.address) ?: message.address, sims) { details = null } }
    messageMenu?.let { message ->
        MessageMenu(
            activity, message, d?.assessments?.get(message.key) ?: Assessment.NONE,
            onDetails = { details = message },
            onReport = { reportFor = message },
            onDismiss = { messageMenu = null },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_conversation_title)) },
            text = { Text(stringResource(R.string.delete_conversation_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        withContext(Dispatchers.IO) { Actions.deleteThread(activity, threadId) }
                        activity.back()
                    }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmBlock) BlockDialog(activity, address, title) {
        confirmBlock = false
        scope.launch { blocked = withContext(Dispatchers.IO) { Actions.isBlocked(context, address) } }
    }
}

private fun retry(activity: MainActivity, message: Message, addresses: List<String>) {
    val app = activity.app
    if (message.isMms) app.mmsSender.retry(message.uri, addresses, message.subId)
    else app.smsSender.retry(message.uri, message.address, message.body, message.subId)
    app.store.changed()
}

private fun sameDay(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) && ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}

@Composable
private fun senderKindLabel(kind: SenderKind?): String = when (kind) {
    SenderKind.BUSINESS -> stringResource(R.string.sender_business)
    SenderKind.PROMOTIONAL -> stringResource(R.string.sender_promotional)
    SenderKind.GOVERNMENT -> stringResource(R.string.sender_government)
    SenderKind.SHORT_CODE -> stringResource(R.string.sender_short_code)
    SenderKind.FOREIGN -> stringResource(R.string.sender_foreign)
    SenderKind.NAME -> stringResource(R.string.sender_name)
    SenderKind.PERSONAL -> stringResource(R.string.sender_unknown)
    else -> ""
}

@Composable
private fun NoReplyNote(text: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageItem(
    message: Message,
    assessment: Assessment,
    senderName: String?,
    showStatus: Boolean,
    onLink: (LinkCheck) -> Unit,
    onLongPress: () -> Unit,
    onReport: () -> Unit,
    onRetry: () -> Unit,
    onDownload: () -> Unit,
    onCancelScheduled: () -> Unit,
) {
    val context = LocalContext.current
    val incoming = message.incoming
    val risk = assessment.risk
    val bubbleColor = when {
        risk != Risk.NONE -> MaterialTheme.colorScheme.surfaceContainerHigh
        incoming -> MaterialTheme.colorScheme.surfaceContainerHigh
        message.status == MessageStatus.FAILED -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val shape = RoundedCornerShape(
        topStart = 20.dp, topEnd = 20.dp,
        bottomStart = if (incoming) 6.dp else 20.dp, bottomEnd = if (incoming) 20.dp else 6.dp,
    )
    Column(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalAlignment = if (incoming) Alignment.Start else Alignment.End,
    ) {
        if (senderName != null) {
            Text(senderName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 12.dp, bottom = 2.dp))
        }
        Surface(
            color = bubbleColor,
            shape = shape,
            border = if (risk != Risk.NONE) BorderStroke(2.dp, Warnings.color(risk)) else null,
            modifier = Modifier.widthIn(max = 320.dp).clip(shape).combinedClickable(onClick = {}, onLongClick = onLongPress),
        ) {
            Box(if (risk != Risk.NONE) Modifier.background(Warnings.softColor(risk)) else Modifier) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    message.subject?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                    message.attachments.forEach { part ->
                        if (part.isImage) {
                            val bitmap = rememberBitmap(part.uri, 900)
                            if (bitmap != null) {
                                Image(
                                    bitmap, contentDescription = stringResource(R.string.attachment_picture),
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.heightIn(max = 320.dp).clip(RoundedCornerShape(12.dp))
                                        .combinedClickable(onClick = { Actions.viewPart(context, part) }, onLongClick = onLongPress),
                                )
                            }
                        } else {
                            AssistChip(
                                onClick = { Actions.viewPart(context, part) },
                                label = { Text(part.name ?: part.contentType, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(AppIcons.AttachFile, null, Modifier.size(AssistChipDefaults.IconSize)) },
                            )
                        }
                    }
                    if (message.pendingDownload) {
                        Text(stringResource(R.string.mms_waiting), style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = onDownload) { Text(stringResource(R.string.mms_download)) }
                    }
                    if (message.body.isNotBlank()) {
                        LinkedText(message, assessment, onLink)
                    }
                }
            }
        }
        if (incoming && risk != Risk.NONE) {
            WarningBanner(assessment, Modifier.widthIn(max = 340.dp).padding(top = 4.dp), onReport = onReport)
        }
        if (incoming && risk == Risk.NONE) {
            val code = remember(message.body) { Otp.find(message.body) }
            val codeLabel = stringResource(R.string.code)
            if (code != null) {
                AssistChip(
                    onClick = { Notifications.copy(context, codeLabel, code, sensitive = true) },
                    label = { Text(stringResource(R.string.copy_code_value, code)) },
                    leadingIcon = { Icon(AppIcons.Key, null, Modifier.size(AssistChipDefaults.IconSize)) },
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        val status = when (message.status) {
            MessageStatus.SENDING -> stringResource(R.string.status_sending)
            MessageStatus.FAILED -> stringResource(R.string.status_failed)
            MessageStatus.DELIVERED -> stringResource(R.string.status_delivered) + " · " + timeOfDay(message.date)
            MessageStatus.SENT -> if (showStatus) stringResource(R.string.status_sent) + " · " + timeOfDay(message.date) else timeOfDay(message.date)
            MessageStatus.SCHEDULED -> stringResource(R.string.status_scheduled, dateTime(message.date))
            MessageStatus.RECEIVED -> timeOfDay(message.date)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
            Text(
                status,
                style = MaterialTheme.typography.labelSmall,
                color = if (message.status == MessageStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (message.status == MessageStatus.FAILED) {
                TextButton(onClick = onRetry) {
                    Icon(Icons.Filled.Refresh, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.retry))
                }
            }
            if (message.status == MessageStatus.SCHEDULED) {
                TextButton(onClick = onCancelScheduled) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
}

/** The message text with its links tappable; each opens the [LinkSheet] instead of the browser. */
@Composable
private fun LinkedText(message: Message, assessment: Assessment, onLink: (LinkCheck) -> Unit) {
    val body = message.body
    val links = remember(message.key, assessment) {
        assessment.links.ifEmpty {
            LinkFinder.find(body).map { MessageCheck.checkLink(it, if (message.incoming) SenderKind.PERSONAL else SenderKind.CONTACT) }
        }
    }
    val primary = MaterialTheme.colorScheme.primary
    val text = remember(body, links, primary) {
        buildAnnotatedString {
            var at = 0
            links.sortedBy { it.link.start }.forEach { check ->
                val start = check.link.start
                val end = check.link.end
                if (start < at || end > body.length) return@forEach
                append(body.substring(at, start))
                val color = if (check.risk == Risk.NONE) primary else Warnings.color(check.risk)
                withLink(
                    LinkAnnotation.Clickable(
                        tag = check.link.url,
                        styles = TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline, fontWeight = if (check.risk == Risk.DANGER) FontWeight.Bold else null)),
                    ) { onLink(check) },
                ) { append(body.substring(start, end)) }
                at = end
            }
            append(body.substring(at))
        }
    }
    Text(text, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun Composer(activity: MainActivity, threadId: Long, addresses: List<String>, sims: List<Sim>, lastSubId: Int, route: Route.Thread) {
    val app = activity.app
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable(threadId) { mutableStateOf(route.draft ?: app.threads.draft(threadId)) }
    val model = activity.viewModel
    LaunchedEffect(threadId) {
        if (route.attachments.isNotEmpty() && model.attachments[threadId] == null) model.attachments[threadId] = route.attachments
    }
    val attachments = model.attachments[threadId].orEmpty()
    var subId by rememberSaveable(threadId) {
        mutableIntStateOf(lastSubId.takeIf { id -> sims.any { it.subId == id } } ?: Sims.defaultSmsSubId())
    }
    var attachMenu by remember { mutableStateOf(false) }
    var simMenu by remember { mutableStateOf(false) }
    var scheduleMenu by remember { mutableStateOf(false) }
    DisposableEffect(threadId) { onDispose { app.threads.setDraft(threadId, text) } }

    fun send(time: Long? = null) {
        val body = text.trim()
        val files = attachments.toList()
        if (body.isEmpty() && files.isEmpty()) return
        text = ""
        model.attachments[threadId] = emptyList()
        app.threads.setDraft(threadId, "")
        scope.launch(Dispatchers.IO) {
            if (time != null) app.scheduler.add(threadId, addresses, body, subId, time)
            else app.sendText(addresses, body, subId, files)
        }
    }

    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
            if (attachments.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    attachments.forEach { uri ->
                        InputChip(
                            selected = false,
                            onClick = { model.attachments[threadId] = attachments - uri },
                            label = { Text(uri.lastPathSegment ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp)) },
                            avatar = { Icon(AppIcons.Image, null, Modifier.size(18.dp)) },
                            trailingIcon = { Icon(Icons.Filled.Close, stringResource(R.string.remove), Modifier.size(16.dp)) },
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Box {
                    IconButton(onClick = { attachMenu = true }) { Icon(AppIcons.AttachFile, contentDescription = stringResource(R.string.attach)) }
                    DropdownMenu(expanded = attachMenu, onDismissRequest = { attachMenu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.attach_media)) }, leadingIcon = { Icon(AppIcons.Image, null) }, onClick = {
                            attachMenu = false
                            activity.pickMedia(threadId)
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.attach_file)) }, leadingIcon = { Icon(AppIcons.AttachFile, null) }, onClick = {
                            attachMenu = false
                            activity.pickFile(threadId)
                        })
                    }
                }
                if (sims.size > 1) {
                    Box {
                        TextButton(onClick = { simMenu = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                            Icon(AppIcons.SimCard, null, Modifier.size(18.dp))
                            Text((sims.indexOfFirst { it.subId == subId }.takeIf { it >= 0 }?.plus(1) ?: 1).toString())
                        }
                        DropdownMenu(expanded = simMenu, onDismissRequest = { simMenu = false }) {
                            sims.forEach { sim ->
                                DropdownMenuItem(text = { Text(sim.label) }, leadingIcon = { Icon(AppIcons.SimCard, null) }, onClick = { subId = sim.subId; simMenu = false })
                            }
                        }
                    }
                }
                Column(Modifier.weight(1f)) {
                    TextField(
                        value = text,
                        onValueChange = { text = it },
                        placeholder = { Text(stringResource(R.string.type_message)) },
                        maxLines = 6,
                        shape = RoundedCornerShape(24.dp),
                        colors = TextFieldDefaults.colors(
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val count = remember(text) { SmsLength.count(text) }
                    if (attachments.isEmpty() && (count.parts > 1 || count.remaining < 20) && text.isNotEmpty()) {
                        Text(
                            stringResource(R.string.sms_counter, count.remaining, count.parts),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, top = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                Box {
                    val enabled = text.isNotBlank() || attachments.isNotEmpty()
                    Box(
                        Modifier.size(48.dp).clip(CircleShape)
                            .background(if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                            .combinedClickable(
                                enabled = enabled,
                                onClickLabel = stringResource(R.string.send),
                                onLongClickLabel = stringResource(R.string.schedule_title),
                                onClick = { send() },
                                onLongClick = { if (text.isNotBlank() && attachments.isEmpty()) scheduleMenu = true },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.send),
                            tint = if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(expanded = scheduleMenu, onDismissRequest = { scheduleMenu = false }) {
                        Text(stringResource(R.string.schedule_title), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                        DropdownMenuItem(text = { Text(stringResource(R.string.schedule_hour)) }, leadingIcon = { Icon(AppIcons.Schedule, null) }, onClick = {
                            scheduleMenu = false; send(System.currentTimeMillis() + 60 * 60 * 1000)
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.schedule_tomorrow)) }, leadingIcon = { Icon(AppIcons.Schedule, null) }, onClick = {
                            scheduleMenu = false
                            val c = Calendar.getInstance().apply {
                                add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
                            }
                            send(c.timeInMillis)
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.schedule_pick)) }, leadingIcon = { Icon(AppIcons.Schedule, null) }, onClick = {
                            scheduleMenu = false
                            pickDateTime(context) { send(it) }
                        })
                    }
                }
            }
        }
    }
}


private fun pickDateTime(context: android.content.Context, done: (Long) -> Unit) {
    val now = Calendar.getInstance()
    DatePickerDialog(context, { _, year, month, day ->
        TimePickerDialog(context, { _, hour, minute ->
            val c = Calendar.getInstance().apply { set(year, month, day, hour, minute, 0) }
            if (c.timeInMillis > System.currentTimeMillis()) done(c.timeInMillis)
        }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), DateFormat.is24HourFormat(context)).show()
    }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)).apply {
        datePicker.minDate = System.currentTimeMillis() - 1000
    }.show()
}

@Composable
private fun MessageMenu(
    activity: MainActivity,
    message: Message,
    assessment: Assessment,
    onDetails: () -> Unit,
    onReport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val code = remember(message.body) { if (assessment.risk == Risk.NONE) Otp.find(message.body) else null }
    val messageLabel = stringResource(R.string.message)
    val codeLabel = stringResource(R.string.code)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            if (message.body.isNotBlank()) {
                Text(message.body, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                HorizontalDivider()
                SheetAction(AppIcons.Copy, stringResource(R.string.copy_text)) {
                    Notifications.copy(context, messageLabel, message.body, sensitive = code != null)
                    onDismiss()
                }
            }
            if (code != null) SheetAction(AppIcons.Key, stringResource(R.string.copy_code_value, code)) {
                Notifications.copy(context, codeLabel, code, sensitive = true)
                onDismiss()
            }
            if (message.scheduledId == 0L) {
                SheetAction(AppIcons.Forward, stringResource(R.string.forward)) {
                    onDismiss()
                    activity.open(Route.NewChat(message.body, emptyList()))
                }
                SheetAction(Icons.Filled.Share, stringResource(R.string.share)) {
                    scope.launch(Dispatchers.IO) { Actions.share(context, message) }
                    onDismiss()
                }
            }
            if (message.body.isNotBlank()) SheetAction(AppIcons.Speaker, stringResource(R.string.read_aloud)) {
                Speech.speak(context, message.body)
                onDismiss()
            }
            SheetAction(Icons.Filled.Info, stringResource(R.string.details)) { onDismiss(); onDetails() }
            if (message.incoming) SheetAction(AppIcons.Flag, stringResource(R.string.report_scam), tint = DangerRed) { onDismiss(); onReport() }
            SheetAction(Icons.Filled.Delete, stringResource(R.string.delete)) {
                scope.launch(Dispatchers.IO) { Actions.deleteMessage(context, message) }
                onDismiss()
            }
        }
    }
}

@Composable
private fun DetailsDialog(message: Message, name: String, sims: List<Sim>, onDismiss: () -> Unit) {
    val sim = sims.firstOrNull { it.subId == message.subId }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.details)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(if (message.incoming) R.string.details_from else R.string.details_to, name))
                if (Addresses.key(name) != Addresses.key(message.address)) Text(message.address, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.details_time, dateTime(message.date)))
                Text(stringResource(R.string.details_type, if (message.isMms) "MMS" else "SMS"))
                if (sim != null) Text(stringResource(R.string.details_sim, sim.label))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}
