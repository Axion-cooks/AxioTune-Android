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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.axiotune.app.ui.theme.AxioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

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

    val selectedLines: () -> List<String> = {
        selected.sorted().mapNotNull { idx ->
            val raw = lines.getOrNull(idx)?.text?.trim().orEmpty()
            if (raw.isBlank()) null
            else if (romanize) com.axiotune.app.ui.screens.players.DevanagariRomanizer.romanize(raw)
            else raw
        }
    }

    AxioGlassDialog(
        title = "Share or Copy Lyrics",
        onDismissRequest = onDismiss,
        dismissLabel = "Close",
        extraActionLabel = "Copy",
        onExtraAction = {
            val text = selectedLines().joinToString("\n")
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
        confirmEnabled = selected.isNotEmpty(),
        onConfirm = {
            val chosen = selectedLines()
            if (chosen.isEmpty()) {
                onNotify("Select at least one line")
                return@AxioGlassDialog
            }
            onDismiss()
            scope.launch {
                val uri = renderAndSaveLyricCard(context, track, chosen)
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
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Tap up to 5 lines to copy or render as a shareable card.",
                color = AxioColors.TextSecondary,
                fontSize = 12.5.sp
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                selectable.forEach { idx ->
                    val active = idx in selected
                    val text = lines[idx].text.trim().ifBlank { "♪" }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) AxioColors.Accent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.06f))
                            .border(
                                width = if (active) 1.dp else 0.5.dp,
                                color = if (active) AxioColors.Accent.copy(alpha = 0.72f) else AxioColors.Hairline,
                                shape = RoundedCornerShape(12.dp)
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
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = text,
                            color = if (active) Color.White else AxioColors.TextSecondary,
                            fontSize = 14.sp,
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
    lines: List<String>
): android.net.Uri? = withContext(Dispatchers.IO) {
    runCatching {
        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val cover = fetchArtworkBitmap(track.coverUrl)
        if (cover != null) {
            // Paint softly upscaled cover wash as background gradient mood
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val scaledBg = Bitmap.createScaledBitmap(cover, 120, 120, true)
            canvas.drawBitmap(scaledBg, null, RectF(-120f, -120f, w + 120f, h + 120f), bgPaint)
            scaledBg.recycle()
            val scrim = Paint().apply {
                shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    intArrayOf(0xAA0C0C12.toInt(), 0xCC0A0A10.toInt(), 0xF0050507.toInt()),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrim)
        } else {
            val bg = Paint().apply {
                shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    0xFF28121B.toInt(),
                    0xFF050507.toInt(),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
        }

        // Top cover + metadata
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
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF6F6F9.toInt()
            textSize = 44f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xB8FFFFFF.toInt()
            textSize = 32f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText(track.title.take(26), textLeft, 174f, titlePaint)
        canvas.drawText(track.artist.take(32), textLeft, 224f, artistPaint)

        // Centered lyric lines block
        val quote = lines.joinToString("\n")
        val lyricSize = when {
            quote.length > 160 -> 50f
            quote.length > 100 -> 58f
            else -> 68f
        }
        val lyricPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = lyricSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val layout = StaticLayout.Builder
            .obtain(quote, 0, quote.length, lyricPaint, (w - pad * 2).toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(16f, 1.08f)
            .build()
        val blockY = ((h - layout.height) / 2f + 40f).coerceAtLeast(320f)
        canvas.save()
        canvas.translate(pad, blockY)
        layout.draw(canvas)
        canvas.restore()

        // Bottom brand watermark
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x99FFFFFF.toInt()
            textSize = 30f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("AxioTune", pad, h - 92f, brandPaint)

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
