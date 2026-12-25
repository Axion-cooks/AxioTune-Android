package com.axiotune.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.axiotune.app.R

object AxioColors {
    val Bg = Color(0xFF050507)
    val Surface = Color(0xFF0E0E13)
    val SurfaceHigh = Color(0xFF16161E)
    val SurfaceRaised = Color(0xFF1F1F29)
    val Hairline = Color(0x14FFFFFF)
    val HairlineStrong = Color(0x24FFFFFF)
    val Accent = Color(0xFFFA243C)
    val Success = Color(0xFF34C759)
    val TextPrimary = Color(0xFFF6F6F9)
    val TextSecondary = Color(0xFF9898A3)
    val PlayerBg = Color(0xFF0A0A0E)
}

/**
 * Bundled open-license Plus Jakarta Sans (static weights 400–800 for API 24+ reliability).
 * Non-Latin scripts (Devanagari, CJK, Arabic) automatically fall back to system Noto fonts.
 */
val AxioFontFamily: FontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
    Font(R.font.plus_jakarta_sans_extrabold, FontWeight.ExtraBold)
)

private val AxioTypography = Typography(
    displayLarge = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.Bold, fontSize = 27.sp, lineHeight = 32.sp, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 25.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 23.sp, letterSpacing = (-0.25).sp),
    titleMedium = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = (-0.15).sp),
    bodyLarge = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.Normal, fontSize = 15.5.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 19.sp),
    labelMedium = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 15.sp, fontFeatureSettings = "tnum"),
    labelSmall = TextStyle(fontFamily = AxioFontFamily, fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 12.sp, fontFeatureSettings = "tnum")
)

val TabularStyle = TextStyle(fontFeatureSettings = "tnum")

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
