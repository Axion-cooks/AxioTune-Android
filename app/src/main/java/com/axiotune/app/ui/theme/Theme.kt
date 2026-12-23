package com.axiotune.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object AxioColors {
    val Bg = Color(0xFF000000)
    val Surface = Color(0xFF141416)
    val SurfaceHigh = Color(0xFF1C1C1E)
    val Hairline = Color(0xFF2C2C2E)
    val Accent = Color(0xFFFA243C)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF98989D)
    val PlayerBg = Color(0xFF0D0D10)
}

/** Apple SF-Pro inspired typography metrics (tight negative display tracking, crisp SansSerif). */
val AxioFontFamily: FontFamily = FontFamily.SansSerif

private val AxioTypography = Typography(
    displayLarge = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 33.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 23.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = (-0.1).sp),
    bodyLarge = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 19.sp),
    labelMedium = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 15.sp),
    labelSmall = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 12.sp)
)

private val AxioDarkScheme = darkColorScheme(
    primary = AxioColors.Accent,
    background = AxioColors.Bg,
    surface = AxioColors.Surface,
    onPrimary = Color.White,
    onBackground = AxioColors.TextPrimary,
    onSurface = AxioColors.TextPrimary
)

@Composable
fun AxioTuneTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AxioDarkScheme,
        typography = AxioTypography,
        content = content
    )
}

fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val m = totalSec / 60L
    val s = totalSec % 60L
    return "%d:%02d".format(m, s)
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 10) "%.0f MB".format(mb) else "%.1f MB".format(mb)
}
