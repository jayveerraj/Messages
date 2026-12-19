package com.jayveerraj.messages.ui

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jayveerraj.messages.R
import com.jayveerraj.messages.data.Message
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Where to report a scam or spam message in India, and blocking or deleting it. */
@Composable
fun ReportSheet(activity: MainActivity, message: Message, name: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmBlock by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            Text(stringResource(R.string.report_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp))
            Text(
                stringResource(R.string.report_info),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            HorizontalDivider()
            SheetAction(AppIcons.Shield, stringResource(R.string.report_chakshu)) {
                open(context, "https://sancharsaathi.gov.in/sfc/")
                onDismiss()
            }
            SheetAction(AppIcons.Sms, stringResource(R.string.report_1909)) {
                onDismiss()
                activity.openChat(listOf("1909"), Reports.tccc(message))
            }
            SheetAction(Icons.Filled.Call, stringResource(R.string.report_1930)) {
                runCatching { context.startActivity(Actions.dialIntent("1930")) }
                onDismiss()
            }
            SheetAction(AppIcons.OpenInNew, stringResource(R.string.report_cybercrime)) {
                open(context, "https://cybercrime.gov.in/")
                onDismiss()
            }
            HorizontalDivider()
            SheetAction(AppIcons.Block, stringResource(R.string.block_sender), tint = DangerRed) { confirmBlock = true }
            SheetAction(Icons.Filled.Delete, stringResource(R.string.delete_message)) {
                scope.launch(Dispatchers.IO) { Actions.deleteMessage(context, message) }
                onDismiss()
            }
        }
    }
    if (confirmBlock) BlockDialog(activity, message.address, name) { confirmBlock = false; onDismiss() }
}

object Reports {
    /**
     * The text TRAI asks for when an unwanted commercial message is reported to 1909 by SMS: the
     * message, the sender and the date it came (dd/mm/yy).
     */
    fun tccc(message: Message): String {
        val date = SimpleDateFormat("dd/MM/yy", Locale.ROOT).format(Date(message.date))
        return "${message.body.replace('\n', ' ').take(300)}, ${message.address}, $date"
    }
}

/** Reads messages aloud with Android's text-to-speech engine, started only when asked. */
object Speech {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    fun speak(context: Context, text: String) {
        val engine = tts
        if (engine != null && ready) {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "message")
            return
        }
        pending = text
        if (engine == null) {
            tts = TextToSpeech(context.applicationContext) { status ->
                ready = status == TextToSpeech.SUCCESS
                if (ready) pending?.let { tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "message") }
                pending = null
            }
        }
    }

    fun stop() {
        tts?.stop()
    }
}
