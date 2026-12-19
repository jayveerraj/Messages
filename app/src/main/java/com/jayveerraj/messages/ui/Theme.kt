package com.jayveerraj.messages.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val Ocean = Color(0xFF1F5FA8)
private val OceanLight = Color(0xFFA6C8FF)

/** Warning colors stay the same in every theme, so a scam always looks like a scam. */
val DangerRed = Color(0xFFD93B30)
val DangerRedSoft = Color(0x26D93B30)
val CautionAmber = Color(0xFFE08A00)
val CautionAmberSoft = Color(0x26E08A00)
val SafeGreen = Color(0xFF1FA55B)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private fun TextStyle.bigger(scale: Float) = copy(fontSize = fontSize * scale, lineHeight = lineHeight * scale)

private fun typography(scale: Float) = Typography().run {
    copy(
        headlineLarge = headlineLarge.copy(fontWeight = FontWeight.Bold),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold).bigger(scale),
        titleSmall = titleSmall.copy(fontWeight = FontWeight.SemiBold).bigger(scale),
        bodyLarge = bodyLarge.bigger(scale),
        bodyMedium = bodyMedium.bigger(scale),
        bodySmall = bodySmall.bigger(scale),
        labelLarge = labelLarge.bigger(scale),
        labelMedium = labelMedium.bigger(scale),
    )
}

@Composable
fun MessagesTheme(largeText: Boolean = false, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        dark -> darkColorScheme(primary = OceanLight)
        else -> lightColorScheme(primary = Ocean)
    }
    MaterialTheme(colorScheme = colors, shapes = AppShapes, typography = typography(if (largeText) 1.25f else 1f), content = content)
}
