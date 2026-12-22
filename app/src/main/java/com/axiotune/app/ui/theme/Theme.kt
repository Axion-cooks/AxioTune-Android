package com.axiotune.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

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
