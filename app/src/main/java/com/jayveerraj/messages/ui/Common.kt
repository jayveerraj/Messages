package com.jayveerraj.messages.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jayveerraj.messages.data.Addresses
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.absoluteValue

private val avatarColors = listOf(
    Color(0xFF1E6B45), Color(0xFF2B5C9E), Color(0xFF8A3FA0), Color(0xFFB0472A),
    Color(0xFF0F7C86), Color(0xFF7A5C12), Color(0xFF9C2F5E), Color(0xFF3F5A2A),
)

@Composable
fun rememberBitmap(uri: Uri?, maxSide: Int = 0): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, uri) {
        value = if (uri == null) null else loadBitmap(context, uri, maxSide)
    }
    return bitmap
}

private suspend fun loadBitmap(context: Context, uri: Uri, maxSide: Int): ImageBitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val options = BitmapFactory.Options()
        if (maxSide > 0) {
            options.inJustDecodeBounds = true
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            var sample = 1
            while (maxOf(options.outWidth, options.outHeight) / (sample * 2) >= maxSide) sample *= 2
            options.inJustDecodeBounds = false
            options.inSampleSize = sample
        }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options)?.asImageBitmap() }
    }.getOrNull()
}

/** A contact photo, or initials on a color picked from the name, or an icon. */
@Composable
fun Avatar(name: String?, photo: Uri?, modifier: Modifier = Modifier, size: Dp = 48.dp, icon: ImageVector? = null) {
    val bitmap = rememberBitmap(photo)
    val initials = remember(name) { Addresses.initials(name.orEmpty()) }
    val color = remember(name) { avatarColors[(name.orEmpty().hashCode()).absoluteValue % avatarColors.size] }
    Box(
        modifier.size(size).clip(CircleShape).background(if (initials.isEmpty() && icon == null) MaterialTheme.colorScheme.secondaryContainer else color),
        contentAlignment = Alignment.Center,
    ) {
        when {
            bitmap != null -> Image(bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
            icon != null -> Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.5f))
            initials.isNotEmpty() -> Text(initials, color = Color.White, fontSize = (size.value * 0.38f).sp, style = MaterialTheme.typography.titleMedium)
            else -> Icon(
                Icons.Filled.Person, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(size * 0.55f),
            )
        }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier) {
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = visible,
        modifier = modifier,
        enter = fadeIn(tween(400)) + scaleIn(tween(400), initialScale = 0.94f),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(88.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(44.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
    )
}

/** "5 min. ago", "Yesterday", "12 Dec" style time for lists. */
@Composable
fun relativeTime(time: Long): String {
    val now = System.currentTimeMillis()
    val context = LocalContext.current
    return when {
        now - time < DateUtils.MINUTE_IN_MILLIS -> DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString()
        DateUtils.isToday(time) -> DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_TIME)
        now - time < DateUtils.WEEK_IN_MILLIS -> DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY)
        else -> DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    }
}

@Composable
fun timeOfDay(time: Long): String = DateUtils.formatDateTime(LocalContext.current, time, DateUtils.FORMAT_SHOW_TIME)

@Composable
fun dayLabel(time: Long): String {
    val context = LocalContext.current
    val today = androidx.compose.ui.res.stringResource(com.jayveerraj.messages.R.string.today)
    val yesterday = androidx.compose.ui.res.stringResource(com.jayveerraj.messages.R.string.yesterday)
    return when {
        DateUtils.isToday(time) -> today
        DateUtils.isToday(time + DateUtils.DAY_IN_MILLIS) -> yesterday
        else -> DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_MONTH)
    }
}

@Composable
fun dateTime(time: Long): String = DateUtils.formatDateTime(
    LocalContext.current, time,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
)
