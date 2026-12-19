package com.jayveerraj.messages.ui

import android.Manifest
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.jayveerraj.messages.R
import com.jayveerraj.messages.app
import com.jayveerraj.messages.data.Backup
import com.jayveerraj.messages.sms.Incoming
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What still keeps Messages from working fully, shown as a card on top of the list and in Settings. */
data class Setup(
    val defaultApp: Boolean = true,
    val missingPermissions: List<String> = emptyList(),
    val notifications: Boolean = true,
) {
    val complete: Boolean get() = defaultApp && missingPermissions.isEmpty() && notifications
}

sealed interface Route {
    data object Conversations : Route
    data object Archived : Route
    data class Thread(val threadId: Long, val draft: String? = null, val attachments: List<Uri> = emptyList()) : Route
    data class NewChat(val text: String? = null, val attachments: List<Uri> = emptyList()) : Route
    data object Settings : Route
    data object Bin : Route
    data object Blocked : Route
    data object TrustedSites : Route
    data object BlockedWords : Route
}

class MainActivity : ComponentActivity() {
    val viewModel: MainViewModel by viewModels()
    private val stack get() = viewModel.stack
    private var setup by mutableStateOf(Setup())

    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        updateSetup()
        if (isDefaultApp()) requestPermissions()
        viewModel.refresh()
    }
    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        updateSetup()
        viewModel.refresh()
    }
    private val spamWallRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        lifecycleScope.launch { app.spamWall.refresh() }
    }
    private val exportRequest = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) lifecycleScope.launch {
            val count = withContext(Dispatchers.IO) { Backup.export(this@MainActivity, uri) }
            toast(if (count >= 0) getString(R.string.backup_done, count) else getString(R.string.backup_failed))
        }
    }
    private val importRequest = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) lifecycleScope.launch {
            val count = withContext(Dispatchers.IO) { Backup.import(this@MainActivity, uri) }
            toast(if (count >= 0) getString(R.string.restore_done, count) else getString(R.string.restore_failed))
        }
    }
    private val mediaRequest = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.isNotEmpty()) viewModel.addAttachments(viewModel.pickingFor, uris)
    }
    private val fileRequest = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) viewModel.addAttachments(viewModel.pickingFor, uris)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        updateSetup()
        if (savedInstanceState == null) handle(intent)
        app.scheduler.rescheduleAll()
        setContent {
            val settings by app.settings.state.collectAsState()
            MessagesTheme(largeText = settings.largeText) {
                val route = stack.last()
                BackHandler(enabled = stack.size > 1) { back() }
                // Each screen gets fresh state: thread B must never show thread A's messages or send to its people.
                key(route) {
                when (route) {
                    Route.Conversations -> ConversationsScreen(this, viewModel, setup, archived = false)
                    Route.Archived -> ConversationsScreen(this, viewModel, setup, archived = true)
                    is Route.Thread -> ThreadScreen(this, route)
                    is Route.NewChat -> NewChatScreen(this, route)
                    Route.Settings -> SettingsScreen(this, viewModel, setup)
                    Route.Bin -> HeldScreen(this, blocked = false)
                    Route.Blocked -> HeldScreen(this, blocked = true)
                    Route.TrustedSites -> WordListScreen(this, sites = true)
                    Route.BlockedWords -> WordListScreen(this, sites = false)
                }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        updateSetup()
        lifecycleScope.launch {
            app.spamWall.refresh()
            withContext(Dispatchers.IO) {
                app.scheduler.sendDue()
                if (app.settings.current.deleteOldCodes) Incoming.deleteOldCodes(this@MainActivity)
            }
        }
    }

    fun open(route: Route) {
        stack.add(route)
    }

    /** Replaces the screen on top, e.g. the new chat screen with the conversation it started. */
    fun replace(route: Route) {
        stack.removeAt(stack.lastIndex)
        stack.add(route)
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex) else finish()
    }

    fun openThread(threadId: Long, draft: String? = null) {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        stack.add(Route.Thread(threadId, draft))
    }

    /** Opens the conversation with [addresses], creating it if needed. */
    fun openChat(addresses: List<String>, draft: String? = null, attachments: List<Uri> = emptyList(), replaceTop: Boolean = false) {
        lifecycleScope.launch {
            val threadId = withContext(Dispatchers.IO) { app.store.threadId(addresses) }
            val route = Route.Thread(threadId, draft, attachments)
            if (replaceTop) replace(route) else {
                while (stack.size > 1) stack.removeAt(stack.lastIndex)
                stack.add(route)
            }
        }
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        val threadId = intent.getLongExtra(EXTRA_THREAD, -1)
        when {
            threadId >= 0 -> openThread(threadId)
            intent.action == Intent.ACTION_SENDTO || (intent.action == Intent.ACTION_VIEW && intent.data?.scheme in smsSchemes) -> {
                val data = intent.data ?: return
                val recipients = data.schemeSpecificPart.orEmpty().substringBefore('?').split(',', ';').map { Uri.decode(it).trim() }.filter { it.isNotEmpty() }
                val body = intent.getStringExtra("sms_body") ?: intent.getStringExtra(Intent.EXTRA_TEXT)
                    ?: data.schemeSpecificPart?.substringAfter("?body=", "")?.takeIf { it.isNotEmpty() }?.let(Uri::decode)
                if (recipients.isEmpty()) open(Route.NewChat(body)) else openChat(recipients, body)
            }
            intent.action == Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                val stream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                open(Route.NewChat(text, listOfNotNull(stream)))
            }
            intent.action == Intent.ACTION_SEND_MULTIPLE -> {
                val streams = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                open(Route.NewChat(intent.getStringExtra(Intent.EXTRA_TEXT), streams))
            }
        }
    }

    fun isDefaultApp(): Boolean = getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_SMS)

    fun updateSetup() {
        setup = Setup(
            defaultApp = isDefaultApp(),
            missingPermissions = basePermissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED },
            notifications = getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
        )
    }

    fun requestDefaultApp() {
        val roles = getSystemService(RoleManager::class.java)
        if (roles.isRoleAvailable(RoleManager.ROLE_SMS) && !roles.isRoleHeld(RoleManager.ROLE_SMS)) {
            roleRequest.launch(roles.createRequestRoleIntent(RoleManager.ROLE_SMS))
        }
    }

    fun requestPermissions() {
        val missing = basePermissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) permissionRequest.launch(missing.toTypedArray())
    }

    fun openNotificationSettings() {
        runCatching { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) }
    }

    fun connectSpamWall() {
        runCatching { spamWallRequest.launch(app.spamWall.requestAccessIntent()) }
    }

    fun exportBackup() {
        exportRequest.launch("messages-backup-${java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date())}.json")
    }

    fun importBackup() {
        importRequest.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
    }

    fun pickMedia(threadId: Long) {
        viewModel.pickingFor = threadId
        mediaRequest.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
    }

    fun pickFile(threadId: Long) {
        viewModel.pickingFor = threadId
        fileRequest.launch("*/*")
    }

    fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun basePermissions(): List<String> = buildList {
        add(Manifest.permission.READ_CONTACTS)
        add(Manifest.permission.READ_PHONE_STATE)
        add(Manifest.permission.READ_PHONE_NUMBERS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
    }

    companion object {
        private const val EXTRA_THREAD = "thread_id"
        private val smsSchemes = setOf("sms", "smsto", "mms", "mmsto")

        fun threadIntent(context: Context, threadId: Long): Intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_THREAD, threadId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
