package com.jayveerraj.messages

import android.app.Application
import android.content.Context
import com.jayveerraj.messages.data.Contacts
import com.jayveerraj.messages.data.HeldStore
import com.jayveerraj.messages.data.MessageStore
import com.jayveerraj.messages.data.ScamChecker
import com.jayveerraj.messages.data.Settings
import com.jayveerraj.messages.data.SpamWallLink
import com.jayveerraj.messages.data.ThreadPrefs
import com.jayveerraj.messages.mms.MmsSender
import com.jayveerraj.messages.notify.Notifications
import com.jayveerraj.messages.schedule.Scheduler
import com.jayveerraj.messages.sms.SmsSender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

class MessagesApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings by lazy { Settings(this) }
    val threads by lazy { ThreadPrefs(this) }
    val store by lazy { MessageStore(this) }
    val contacts by lazy { Contacts(this) }
    val held by lazy { HeldStore(this) }
    val spamWall by lazy { SpamWallLink(this) }
    val smsSender by lazy { SmsSender(this) }
    val mmsSender by lazy { MmsSender(this) }
    val scamChecker by lazy { ScamChecker(this) }
    val scheduler by lazy { Scheduler(this) }

    /** Runs [block] off the main thread, outliving any screen (receivers, notification actions). */
    fun io(block: suspend CoroutineScope.() -> Unit): Job = scope.launch(Dispatchers.IO, block = block)

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        io {
            held.purge()
            // PDUs handed to Android's MMS service are kept until it's done with them; an hour is plenty.
            File(cacheDir, "mms").listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 60 * 60 * 1000 }?.forEach { it.delete() }
        }
        scope.launch {
            settings.state.map { it.trustedSites to it.scamWarnings }.distinctUntilChanged().drop(1).collect { scamChecker.clear() }
        }
        scope.launch {
            // Connecting SpamWall brings its scam website lists: check messages again.
            spamWall.status.drop(1).collect { scamChecker.clear() }
        }
    }
}

val Context.app: MessagesApp get() = applicationContext as MessagesApp
