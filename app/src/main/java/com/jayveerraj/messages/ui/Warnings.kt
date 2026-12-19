package com.jayveerraj.messages.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.jayveerraj.messages.R
import com.jayveerraj.messages.app
import com.jayveerraj.messages.linkcheck.Assessment
import com.jayveerraj.messages.linkcheck.Domains
import com.jayveerraj.messages.linkcheck.Finding
import com.jayveerraj.messages.linkcheck.LinkCheck
import com.jayveerraj.messages.linkcheck.Reason
import com.jayveerraj.messages.linkcheck.Risk
import com.jayveerraj.messages.linkcheck.ScamTheme
import com.jayveerraj.messages.notify.Notifications

/** Sentences for the reasons [com.jayveerraj.messages.linkcheck.MessageCheck] gives. */
object Warnings {
    fun sentence(context: Context, finding: Finding): String {
        val s = finding.subject.orEmpty()
        return when (finding.reason) {
            Reason.APP_DOWNLOAD -> context.getString(R.string.reason_app_download, s)
            Reason.IP_ADDRESS -> context.getString(R.string.reason_ip_address, s)
            Reason.LOOKALIKE_LETTERS -> context.getString(R.string.reason_lookalike, s)
            Reason.FAKE_BRAND -> context.getString(R.string.reason_fake_brand, s, s)
            Reason.HIDDEN_ADDRESS -> context.getString(R.string.reason_hidden_address, s)
            Reason.KNOWN_SCAM -> context.getString(R.string.reason_known_scam, s)
            Reason.BRAND_MISMATCH -> context.getString(R.string.reason_brand_mismatch, s, s)
            Reason.SHORT_LINK -> context.getString(R.string.reason_short_link, s)
            Reason.RISKY_ENDING -> context.getString(R.string.reason_risky_ending, s)
            Reason.BAIT_WORDS -> context.getString(R.string.reason_bait_words, s)
            Reason.FREE_HOSTING -> context.getString(R.string.reason_free_hosting, s)
            Reason.CHAT_INVITE -> context.getString(R.string.reason_chat_invite)
            Reason.PAYMENT_LINK -> context.getString(R.string.reason_payment_link)
            Reason.CALL_NUMBER -> context.getString(R.string.reason_call_number, s)
            Reason.PERSONAL_NUMBER -> context.getString(R.string.reason_personal_number)
            Reason.FOREIGN_NUMBER -> context.getString(R.string.reason_foreign_number, s)
            Reason.UNVERIFIED_NAME -> context.getString(R.string.reason_unverified_name, s)
            Reason.SCAM_WORDS -> context.getString(
                when (finding.theme) {
                    ScamTheme.ACCOUNT_THREAT -> R.string.theme_account_threat
                    ScamTheme.DISCONNECTION -> R.string.theme_disconnection
                    ScamTheme.PRIZE -> R.string.theme_prize
                    ScamTheme.PARCEL -> R.string.theme_parcel
                    ScamTheme.JOB -> R.string.theme_job
                    ScamTheme.INVESTMENT -> R.string.theme_investment
                    ScamTheme.LOAN -> R.string.theme_loan
                    ScamTheme.AUTHORITY -> R.string.theme_authority
                    ScamTheme.PAY_TO_RECEIVE -> R.string.theme_pay_to_receive
                    ScamTheme.OTP_REQUEST -> R.string.theme_otp_request
                    ScamTheme.REFUND -> R.string.theme_refund
                    ScamTheme.REMOTE_APP -> R.string.theme_remote_app
                    ScamTheme.URGENCY, null -> R.string.theme_urgency
                },
            )
        }
    }

    fun color(risk: Risk): Color = when (risk) {
        Risk.DANGER -> DangerRed
        Risk.CAUTION -> CautionAmber
        Risk.NONE -> Color.Transparent
    }

    fun softColor(risk: Risk): Color = when (risk) {
        Risk.DANGER -> DangerRedSoft
        Risk.CAUTION -> CautionAmberSoft
        Risk.NONE -> Color.Transparent
    }
}

/** The red (or amber) box under a risky message explaining why, with what to do about it. */
@Composable
fun WarningBanner(assessment: Assessment, modifier: Modifier = Modifier, onReport: (() -> Unit)? = null) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(assessment.risk == Risk.DANGER) }
    val color = Warnings.color(assessment.risk)
    Surface(
        color = Warnings.softColor(assessment.risk),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, color),
        modifier = modifier,
        onClick = { expanded = !expanded },
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(if (assessment.risk == Risk.DANGER) R.string.warning_danger else R.string.warning_caution),
                    style = MaterialTheme.typography.titleSmall,
                    color = color,
                    modifier = Modifier.weight(1f),
                )
                if (onReport != null) {
                    TextButton(onClick = onReport, contentPadding = ButtonDefaults.TextButtonContentPadding) {
                        Text(stringResource(R.string.report), color = color)
                    }
                }
            }
            val findings = if (expanded) assessment.findings else assessment.findings.take(1)
            findings.forEach { finding ->
                Text(
                    "• " + Warnings.sentence(context, finding),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (expanded && assessment.risk == Risk.DANGER) {
                Text(
                    stringResource(R.string.warning_danger_advice),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 6.dp),
                )
            } else if (!expanded && assessment.findings.size > 1) {
                Text(
                    pluralStringResource(R.plurals.warning_more, assessment.findings.size - 1, assessment.findings.size - 1),
                    style = MaterialTheme.typography.labelMedium,
                    color = color,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/**
 * Shown before opening a link from a message: where it really goes and what's wrong with it.
 * Nothing is fetched: the link is only opened in the browser if the user chooses to.
 */
@Composable
fun LinkSheet(check: LinkCheck, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirm by remember { mutableStateOf(false) }
    val linkLabel = stringResource(R.string.link)
    val link = check.link
    val risk = check.risk
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.link_title), style = MaterialTheme.typography.titleLarge)
            if (link.isWeb) {
                val domain = Domains.unicode(link.domain)
                val host = Domains.unicode(link.host)
                Text(
                    buildAnnotatedString {
                        append(stringResource(R.string.link_goes_to) + " ")
                        if (host != domain) append(host.removeSuffix(domain))
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = if (risk == Risk.NONE) MaterialTheme.colorScheme.primary else Warnings.color(risk))) {
                            append(domain)
                        }
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(12.dp)) {
                Text(link.text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp).fillMaxWidth())
            }
            when {
                check.findings.isNotEmpty() -> Column(
                    Modifier.fillMaxWidth().background(Warnings.softColor(risk), RoundedCornerShape(12.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = Warnings.color(risk), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(if (risk == Risk.DANGER) R.string.link_dangerous else R.string.link_careful),
                            style = MaterialTheme.typography.titleSmall, color = Warnings.color(risk),
                        )
                    }
                    check.findings.forEach { Text("• " + Warnings.sentence(context, it), style = MaterialTheme.typography.bodySmall) }
                }
                check.official != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.VerifiedUser, contentDescription = null, tint = SafeGreen, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.link_official, check.official!!.name), style = MaterialTheme.typography.bodyMedium)
                }
                else -> Text(stringResource(R.string.link_nothing_found), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(4.dp))
            if (risk == Risk.NONE) {
                Button(onClick = { open(context, link.url); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(AppIcons.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.link_open))
                }
            }
            OutlinedButton(onClick = {
                Notifications.copy(context, linkLabel, link.url, sensitive = false)
                onDismiss()
            }, modifier = Modifier.fillMaxWidth()) {
                Icon(AppIcons.Copy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.link_copy))
            }
            if (link.isWeb) {
                OutlinedButton(onClick = {
                    open(context, "https://www.virustotal.com/gui/search/" + Uri.encode(Uri.encode(link.url)))
                    onDismiss()
                }, modifier = Modifier.fillMaxWidth()) {
                    Icon(AppIcons.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.link_check_online))
                }
                Text(stringResource(R.string.link_check_online_info), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (risk != Risk.NONE) {
                if (link.isWeb) {
                    TextButton(onClick = {
                        val app = context.app
                        app.settings.update { s -> s.copy(trustedSites = (s.trustedSites + link.domain).distinct()) }
                        onDismiss()
                    }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.link_trust, Domains.unicode(link.domain))) }
                }
                TextButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.link_open_anyway), color = Warnings.color(risk))
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            icon = { Icon(Icons.Filled.Warning, contentDescription = null, tint = Warnings.color(risk)) },
            title = { Text(stringResource(R.string.link_confirm_title)) },
            text = { Text(stringResource(R.string.link_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    open(context, link.url)
                    onDismiss()
                }) { Text(stringResource(R.string.link_open_anyway), color = Warnings.color(risk)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

fun open(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
