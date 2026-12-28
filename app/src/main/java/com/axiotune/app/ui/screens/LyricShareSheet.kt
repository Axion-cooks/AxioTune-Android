package com.axiotune.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.axiotune.app.data.NetworkClient
import com.axiotune.app.model.LyricLine
import com.axiotune.app.model.Track
import com.axiotune.app.ui.components.AxioGlassDialog
import com.axiotune.app.ui.components.AxioImage
import com.axiotune.app.ui.components.rememberArtworkPalette
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.screens.players.DevanagariRomanizer
import com.axiotune.app.ui.theme.AxioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

private enum class LyricCardTheme(val label: String) {
    ATELIER("Atelier"),
    PAPER("Warm Paper"),
    OBSIDIAN("Obsidian")
}

@Composable
fun LyricShareDialog(
    track: Track,
    lines: List<LyricLine>,
    initialIndex: Int,
    romanize: Boolean,
    onDismiss: () -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cardTheme by remember { mutableStateOf(LyricCardTheme.ATELIER) }
    val artPal = rememberArtworkPalette(track.coverUrl)

    val windowStart = (initialIndex - 3).coerceAtLeast(0)
    val windowEnd = (initialIndex + 6).coerceAtMost(lines.size)
    val selectable = remember(lines, initialIndex) {
        if (windowEnd > windowStart) (windowStart until windowEnd).toList() else emptyList()
    }
    val selected = remember(lines, initialIndex) {
        mutableStateListOf<Int>().apply {
            if (initialIndex in lines.indices) add(initialIndex)
            else if (selectable.isNotEmpty()) add(selectable.first())
        }
    }

    val chosenLines = selected.sorted().mapNotNull { idx ->
        val raw = lines.getOrNull(idx)?.text?.trim().orEmpty()
        if (raw.isBlank()) null
        else if (romanize) DevanagariRomanizer.romanize(raw)
        else raw
    }

    AxioGlassDialog(
        title = "Share Lyric Card",
        onDismissRequest = onDismiss,
        dismissLabel = "Close",
        extraActionLabel = "Copy",
        onExtraAction = {
            val text = chosenLines.joinToString("\n")
            if (text.isBlank()) {
                onNotify("Select at least one line")
            } else {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("${track.title} lyrics", "$text\n— ${track.title} • ${track.artist}"))
                onNotify("Copied ${selected.size} line(s)")
                onDismiss()
            }
        },
        confirmLabel = "Share Card",
        confirmEnabled = chosenLines.isNotEmpty(),
        onConfirm = {
            if (chosenLines.isEmpty()) {
                onNotify("Select at least one line")
                return@AxioGlassDialog
            }
            val chosenCopy = chosenLines.toList()
            val themeCopy = cardTheme
            onDismiss()
            scope.launch {
                val uri = renderAndSaveLyricCard(context, track, chosenCopy, themeCopy)
                if (uri == null) {
                    onNotify("Could not generate lyric card")
                    return@launch
                }
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TEXT, "${track.title} • ${track.artist}")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching {
                    context.startActivity(Intent.createChooser(share, "Share Lyric Card"))
                }
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Live miniature card preview matching exported PNG theme
            val (ink, subInk, brandInk, borderCol) = when (cardTheme) {
                LyricCardTheme.ATELIER -> listOf(Color(0xFFF6F2EA), Color(0xC2EAE4DC), Color(0x99F6F2EA), Color.White.copy(alpha = 0.16f))
                LyricCardTheme.PAPER -> listOf(Color(0xFF181513), Color(0xFF665D54), Color(0xFFA82438), Color(0xFFD8D0C2))
                LyricCardTheme.OBSIDIAN -> listOf(Color(0xFFF3F3F0), Color(0xFF8E8E98), Color(0xFF7B7B86), Color(0xFF2B2B33))
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        when (cardTheme) {
                            LyricCardTheme.ATELIER -> Brush.verticalGradient(listOf(artPal.darkSurface, Color(0xFF0C0B0E)))
                            LyricCardTheme.PAPER -> Brush.verticalGradient(listOf(Color(0xFFF4EFE6), Color(0xFFEBE4D7)))
                            LyricCardTheme.OBSIDIAN -> Brush.verticalGradient(listOf(Color(0xFF09090B), Color(0xFF050507)))
                        }
                    )
                    .border(0.8.dp, borderCol, RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                if (cardTheme == LyricCardTheme.ATELIER && track.coverUrl.isNotBlank()) {
                    AxioImage(track.coverUrl, null, alpha = 0.24f, showFallbackIcon = false, modifier = Modifier.fillMaxSize())
                }
                Column(verticalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxSize()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AxioImage(track.coverUrl, track.title, shape = RoundedCornerShape(6.dp), modifier = Modifier.size(30.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.title, color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, color = subInk, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(
                        text = chosenLines.joinToString("\n").ifBlank { "Tap lines below…" },
                        color = ink,
                        fontSize = if (chosenLines.size >= 4) 12.5.sp else 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (cardTheme == LyricCardTheme.PAPER) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(Color(0xFFA82438)))
                        }
                        Text("AxioTune", color = brandInk, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // 3 curated finish chips
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                LyricCardTheme.entries.forEach { t ->
                    val active = cardTheme == t
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) Color(0xFFF2EFE9) else Color.White.copy(alpha = 0.08f))
                            .springClickable(pressedScale = 0.93f) { cardTheme = t }
                    ) {
                        Text(
                            t.label,
                            color = if (active) Color(0xFF0D0D11) else Color(0xFFD0CEC8),
                            fontSize = 11.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }

            // Line selector
            Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 178.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                selectable.forEach { idx ->
                    val active = idx in selected
                    val text = lines[idx].text.trim().ifBlank { "♪" }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (active) AxioColors.Accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
                            .border(
                                width = if (active) 0.9.dp else 0.5.dp,
                                color = if (active) AxioColors.Accent.copy(alpha = 0.65f) else AxioColors.Hairline,
                                shape = RoundedCornerShape(11.dp)
                            )
                            .clickable {
                                if (active) {
                                    if (selected.size > 1) selected.remove(idx)
                                } else if (selected.size < 5) {
                                    selected.add(idx)
                                } else {
                                    onNotify("Max 5 lines per card")
                                }
                            }
                            .padding(horizontal = 11.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = text,
                            color = if (active) Color(0xFFF6F2EA) else AxioColors.TextSecondary,
                            fontSize = 13.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private suspend fun renderAndSaveLyricCard(
    context: Context,
    track: Track,
    lines: List<String>,
    theme: LyricCardTheme
): android.net.Uri? = withContext(Dispatchers.IO) {
    runCatching {
        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val cover = fetchArtworkBitmap(track.coverUrl)

        when (theme) {
            LyricCardTheme.ATELIER -> {
                if (cover != null) {
                    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    val scaledBg = Bitmap.createScaledBitmap(cover, 100, 100, true)
                    canvas.drawBitmap(scaledBg, null, RectF(-120f, -120f, w + 120f, h + 120f), bgPaint)
                    scaledBg.recycle()
                    val scrim = Paint().apply {
                        shader = LinearGradient(
                            0f, 0f, 0f, h.toFloat(),
                            intArrayOf(0xAA0C0B0E.toInt(), 0xCC0B0A0E.toInt(), 0xF2060608.toInt()),
                            floatArrayOf(0f, 0.5f, 1f),
                            Shader.TileMode.CLAMP
                        )
                    }
                    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrim)
                } else {
                    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { color = 0xFF141114.toInt() })
                }
            }
            LyricCardTheme.PAPER -> {
                val paperBg = Paint().apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, h.toFloat(),
                        0xFFF4EFE6.toInt(),
                        0xFFE9E2D4.toInt(),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paperBg)
            }
            LyricCardTheme.OBSIDIAN -> {
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { color = 0xFF070709.toInt() })
                val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 3f
                    color = 0xFF2B2B33.toInt()
                }
                canvas.drawRoundRect(RectF(42f, 42f, w - 42f, h - 42f), 40f, 40f, frame)
            }
        }

        val titleColor = if (theme == LyricCardTheme.PAPER) 0xFF181513.toInt() else 0xFFF6F2EA.toInt()
        val artistColor = if (theme == LyricCardTheme.PAPER) 0xFF665D54.toInt() else 0xB8EAE4DC.toInt()
        val lyricColor = if (theme == LyricCardTheme.PAPER) 0xFF181513.toInt() else 0xFFF6F2EA.toInt()
        val brandColor = when (theme) {
            LyricCardTheme.PAPER -> 0xFFA82438.toInt()
            LyricCardTheme.OBSIDIAN -> 0xFF8E8E98.toInt()
            LyricCardTheme.ATELIER -> 0x99F6F2EA.toInt()
        }

        val pad = 92f
        val artSize = 148f
        if (cover != null) {
            val path = android.graphics.Path().apply {
                addRoundRect(RectF(pad, 108f, pad + artSize, 108f + artSize), 26f, 26f, android.graphics.Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(path)
            canvas.drawBitmap(cover, null, RectF(pad, 108f, pad + artSize, 108f + artSize), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            canvas.restore()
            cover.recycle()
        }

        val textLeft = if (track.coverUrl.isNotBlank()) pad + artSize + 34f else pad
        canvas.drawText(
            track.title.take(26),
            textLeft,
            174f,
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = titleColor
                textSize = 44f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
        )
        canvas.drawText(
            track.artist.take(32),
            textLeft,
            224f,
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = artistColor
                textSize = 32f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
        )

        if (theme == LyricCardTheme.PAPER) {
            canvas.drawLine(pad, 300f, w - pad, 300f, Paint().apply { color = 0xFFD4CBBC.toInt(); strokeWidth = 2f })
        }

        val quote = lines.joinToString("\n")
        val lyricSize = when {
            quote.length > 160 -> 50f
            quote.length > 100 -> 58f
            else -> 68f
        }
        val lyricPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lyricColor
            textSize = lyricSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val layout = StaticLayout.Builder
            .obtain(quote, 0, quote.length, lyricPaint, (w - pad * 2).toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(16f, 1.08f)
            .build()
        val blockY = ((h - layout.height) / 2f + 40f).coerceAtLeast(340f)
        canvas.save()
        canvas.translate(pad, blockY)
        layout.draw(canvas)
        canvas.restore()

        val brandX = if (theme == LyricCardTheme.PAPER) {
            canvas.drawCircle(pad + 9f, h - 101f, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = brandColor })
            pad + 30f
        } else pad
        canvas.drawText(
            "AxioTune",
            brandX,
            h - 92f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = brandColor
                textSize = 30f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
        )

        val dir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
        val out = File(dir, "lyric_card_${System.currentTimeMillis()}.png")
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
        bmp.recycle()
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
    }.getOrNull()
}

private fun fetchArtworkBitmap(url: String): Bitmap? {
    if (!url.startsWith("https://")) return null
    return runCatching {
        val req = Request.Builder().url(url).build()
        NetworkClient.shared.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@use null
            val bytes = res.body?.bytes() ?: return@use null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    }.getOrNull()
}
