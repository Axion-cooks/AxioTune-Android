package com.axiotune.app.ui.screens.players

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import androidx.core.graphics.scale
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.Coil
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.axiotune.app.model.RepeatMode
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.AxioPlayPauseGlyph
import com.axiotune.app.ui.components.ThinSlider
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.theme.formatTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private class DotsPixelGrid(
    val n: Int,
    val rgb24: IntArray,
    val red: IntArray,
    val green: IntArray,
    val blue: IntArray,
    val lum: FloatArray
)

private fun buildPixelGrid(src: Bitmap, n: Int): DotsPixelGrid {
    val w = src.width.coerceAtLeast(1)
    val h = src.height.coerceAtLeast(1)
    val crop = min(w, h)
    val cx = (w - crop) / 2
    val cy = (h - crop) / 2
    val cropped = if (w == h && w == n) src else Bitmap.createBitmap(src, cx, cy, crop, crop)
    val scaled = if (cropped.width == n && cropped.height == n) cropped else cropped.scale(n, n)
    val total = n * n
    val raw = IntArray(total)
    scaled.getPixels(raw, 0, n, 0, 0, n, n)
    val rgb24 = IntArray(total)
    val red = IntArray(total)
    val green = IntArray(total)
    val blue = IntArray(total)
    val lum = FloatArray(total)
    for (k in 0 until total) {
        val p = raw[k]
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        rgb24[k] = p and 0x00FFFFFF
        red[k] = r
        green[k] = g
        blue[k] = b
        lum[k] = (r + g + b) / 765f
    }
    return DotsPixelGrid(n, rgb24, red, green, blue, lum)
}

/**
 * Extra full-screen AxioTune — Dots player view:
 * - Port of reference 110x110 dot-matrix canvas (song-change gather, wave, tap ripple, 3D tilt, dust edges, blue glow)
 * - Auto-steps 110x110 -> 80x80 if device frame cost lags; stops ticker when closed or lifecycle paused
 * - Shares live [PlayerController] state & actions cleanly without creating any second media player.
 */
@Composable
fun DotsPlayerScreen(
    track: Track,
    state: PlayerUiState,
    visible: Boolean,
    onMinimise: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenMore: (Track) -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleLike: (Track) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val calm = state.settings.reduceMotion
    val isLiked = state.likes.any { it.id == track.id }
    val progress = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f

    var gridSize by remember { mutableIntStateOf(110) }
    var sourceBitmap by remember(track.coverUrl) { mutableStateOf<Bitmap?>(null) }
    var pixelGrid by remember(track.coverUrl, gridSize) { mutableStateOf<DotsPixelGrid?>(null) }

    // Reference animation state
    var mix by remember(track.id, calm) { mutableFloatStateOf(if (calm) 1f else 0f) }
    var tx by remember { mutableFloatStateOf(0f) }
    var ty by remember { mutableFloatStateOf(0f) }
    var amp by remember { mutableFloatStateOf(0.04f) }
    var simTime by remember { mutableFloatStateOf(0f) }
    var tapU by remember { mutableFloatStateOf(0f) }
    var tapV by remember { mutableFloatStateOf(0f) }
    var tapTime by remember { mutableFloatStateOf(-9f) }
    var dragging by remember { mutableStateOf(false) }
    var tickCounter by remember { mutableIntStateOf(0) }

    // Decode cover into CPU bitmap for dot pixel sampling
    LaunchedEffect(track.coverUrl) {
        val url = track.coverUrl
        if (url.isBlank()) {
            sourceBitmap = null
            pixelGrid = null
            return@LaunchedEffect
        }
        val bmp = withContext(Dispatchers.IO) {
            runCatching {
                val req = ImageRequest.Builder(context)
                    .data(url)
                    .size(220)
                    .allowHardware(false)
                    .build()
                val res = Coil.imageLoader(context).execute(req)
                ((res as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
            }.getOrNull()
        }
        sourceBitmap = bmp
        pixelGrid = if (bmp != null) {
            withContext(Dispatchers.Default) { buildPixelGrid(bmp, gridSize) }
        } else null
    }

    LaunchedEffect(sourceBitmap, gridSize) {
        val bmp = sourceBitmap ?: return@LaunchedEffect
        if (pixelGrid?.n != gridSize) {
            pixelGrid = withContext(Dispatchers.Default) { buildPixelGrid(bmp, gridSize) }
        }
    }

    // Animation loop runs ONLY while visible & active (stops cleanly when paused + calm or backgrounded)
    LaunchedEffect(visible, lifecycleOwner, calm, state.isPlaying, gridSize, dragging) {
        if (!visible) return@LaunchedEffect
        if (calm && !state.isPlaying && !dragging) return@LaunchedEffect
        var lastNs = 0L
        var slowFrames = 0
        var avgMs = 0f
        while (true) {
            val lState = lifecycleOwner.lifecycle.currentState
            if (!lState.isAtLeast(Lifecycle.State.STARTED)) {
                lastNs = 0L
                withFrameNanos { }
                continue
            }
            var workCostMs = 0f
            withFrameNanos { frameNs ->
                val workStartNs = System.nanoTime()
                val dt = if (lastNs == 0L) 0.016f else ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNs = frameNs
                if (!calm) {
                    simTime += dt * (if (state.isPlaying) 1f else 0.25f)
                }
                amp += ((if (state.isPlaying) 0.16f else 0.04f) - amp) * dt * 2f
                mix = if (calm) 1f else min(1f, mix + dt * 0.4f)
                if (!dragging) {
                    tx *= 0.94f
                    ty *= 0.94f
                }
                tickCounter++
                workCostMs = (System.nanoTime() - workStartNs) / 1_000_000f
            }
            avgMs = if (avgMs == 0f) workCostMs else avgMs * 0.9f + workCostMs * 0.1f
            if (gridSize == 110 && avgMs > 18f) {
                if (++slowFrames > 24) {
                    gridSize = 80
                    slowFrames = 0
                }
            } else {
                slowFrames = 0
            }
        }
    }

    // Current synced lyric line (hidden completely when track has no lyrics)
    val lyricLines = remember(state.lyricsSources, state.selectedLyricIndex) {
        state.lyricsSources.getOrNull(state.selectedLyricIndex)?.lines.orEmpty()
            .filter { !it.isInstrumental && it.text.isNotBlank() }
    }
    val activeLyricText = remember(lyricLines, state.positionMs, state.lyricsOffsetMs) {
        if (lyricLines.isEmpty()) ""
        else {
            val eff = (state.positionMs + state.lyricsOffsetMs).coerceAtLeast(0L)
            val idx = lyricLines.indexOfLast { eff >= it.startMs }.let { if (it < 0) 0 else it }
            lyricLines.getOrNull(idx)?.text.orEmpty().trim()
        }
    }

    val dotPaint = remember { Paint().apply { style = Paint.Style.FILL; isAntiAlias = false } }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050506))
            .background(
                Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0xFF0F2240),
                        0.72f to Color(0xFF050506)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        // 1. Header: Minimise (left), Title + Artist (center), More (right)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .springClickable(pressedScale = 0.86f, onClick = onMinimise)
            ) {
                Icon(AxioIcons.Down, contentDescription = "Return to player", tint = Color(0xFFF4F2EE), modifier = Modifier.size(22.dp))
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
            ) {
                Text(
                    text = track.title,
                    color = Color(0xFFF4F2EE),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.2.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = track.artist,
                    color = Color(0xFFF4F2EE).copy(alpha = 0.52f),
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .springClickable(pressedScale = 0.86f) { onOpenMore(track) }
            ) {
                Icon(AxioIcons.More, contentDescription = "More options", tint = Color(0xFFF4F2EE), modifier = Modifier.size(21.dp))
            }
        }

        // 2. Poster Canvas (takes remaining height; falls back cleanly to normal cover if pixels unavailable)
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 6.dp)
        ) {
            val grid = pixelGrid
            val latestCalm by rememberUpdatedState(calm)
            val latestOnPlayPause by rememberUpdatedState(onPlayPause)
            if (grid != null) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { dragging = true },
                                onDragEnd = { dragging = false },
                                onDragCancel = { dragging = false },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    if (!latestCalm) {
                                        tx = (tx + dragAmount.x * 0.0022f).coerceIn(-0.7f, 0.7f)
                                        ty = (ty - dragAmount.y * 0.0022f).coerceIn(-0.6f, 0.6f)
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val s0 = min(w, h)
                                tapU = ((offset.x - (w - s0) * 0.5f) / s0)
                                tapV = ((offset.y - (h - s0) * 0.5f) / s0)
                                tapTime = simTime
                                latestOnPlayPause()
                            }
                        }
                ) {
                    @Suppress("UNUSED_EXPRESSION")
                    tickCounter
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@Canvas

                    val n = grid.n
                    val total = n * n
                    val s0 = min(w, h) * 0.96f
                    val age = simTime - tapTime
                    val cTx = cos(tx)
                    val sTx = sin(tx)
                    val cTy = cos(ty)
                    val sTy = sin(ty)
                    val stepFrac = s0 / n
                    val curMix = mix
                    val curTime = simTime
                    val curAmp = amp
                    val halfW = w * 0.5f
                    val halfH = h * 0.5f

                    drawIntoCanvas { canvas ->
                        val nc = canvas.nativeCanvas
                        for (idx in 0 until total) {
                            val i = idx % n
                            val j = idx / n
                            val u = (i + 0.5f) / n
                            val v = (j + 0.5f) / n
                            val r = grid.red[idx]
                            val bl = grid.blue[idx]
                            val lumVal = grid.lum[idx]

                            val rd = hypot(u - tapU, v - tapV)
                            val wave = if (!calm && age < 1.6f) {
                                max(0f, 1f - abs(rd - age * 0.7f) * 12f) * (1f - age / 1.6f)
                            } else 0f

                            val drift = if (!calm && v > 0.55f) sin(curTime * 0.8f + v * 16f + u * 4f) * 0.006f else 0f
                            val fire = !calm && r > 170 && bl < 130 && v < 0.45f
                            var x = u - 0.5f + drift
                            var y = v - 0.5f + (if (fire) sin(curTime * 9f + i) * 0.005f else 0f)
                            var z = (lumVal - 0.5f) * 0.12f + wave * 0.09f

                            val hVal = (idx * 0.618f) % 1f
                            val e = max(0f, min(1f, curMix * 1.6f - hVal * 0.6f))
                            val m = e * e * (3f - 2f * e)
                            val edge = max(0f, (max(abs(u - 0.5f), abs(v - 0.5f)) - 0.38f) / 0.12f)

                            if (!calm) {
                                z += sin(u * 7f + v * 5f + curTime * 1.6f) * curAmp * 0.1f
                                x += (u - 0.5f) * edge * edge * hVal * 0.22f +
                                    sin(curTime * 0.6f + idx) * edge * 0.01f +
                                    cos(idx.toFloat()) * hVal * (1f - m) * 0.4f
                                y += (v - 0.5f) * edge * edge * hVal * 0.22f +
                                    cos(curTime * 0.5f + idx) * edge * 0.01f +
                                    sin(idx.toFloat()) * hVal * (1f - m) * 0.4f
                            } else {
                                x += (u - 0.5f) * edge * edge * hVal * 0.22f
                                y += (v - 0.5f) * edge * edge * hVal * 0.22f
                            }

                            val rotX = x * cTx + z * sTx
                            val rotZ = z * cTx - x * sTx
                            val rotY = y * cTy - rotZ * sTy
                            val depth = y * sTy + rotZ * cTy
                            val proj = 2f / (2f - depth)
                            val sz = stepFrac * (0.55f + lumVal * 0.35f + wave * 0.4f) * proj

                            val alpha = ((0.15f + 0.85f * m) * (1f - edge * hVal * 0.9f)).coerceIn(0f, 1f)
                            val aByte = (alpha * 255f).toInt()
                            if (aByte > 2) {
                                dotPaint.color = (aByte shl 24) or grid.rgb24[idx]
                                val pxCenter = halfW + rotX * s0 * proj
                                val pyCenter = halfH + rotY * s0 * proj
                                val halfSz = sz * 0.5f
                                nc.drawRect(pxCenter - halfSz, pyCenter - halfSz, pxCenter + halfSz, pyCenter + halfSz, dotPaint)
                            }
                        }
                    }
                }
            } else {
                val side = minOf(maxWidth, maxHeight) * 0.82f
                AsyncImage(
                    model = track.coverUrl,
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(side)
                        .shadow(20.dp, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onPlayPause() }
                )
            }
        }

        // 3. One Lyric Line (max 2 lines; hidden when song has no lyrics; tap opens full lyrics)
        if (activeLyricText.isNotBlank()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenLyrics)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                AnimatedContent(
                    targetState = activeLyricText,
                    transitionSpec = {
                        if (calm) fadeIn(tween(0)).togetherWith(fadeOut(tween(0)))
                        else (fadeIn(tween(420, easing = AxioMotion.EaseOut)) + slideInVertically(tween(420)) { 14 })
                            .togetherWith(fadeOut(tween(180)))
                    },
                    label = "dotsLyric"
                ) { line ->
                    Text(
                        text = line,
                        color = Color(0xFFF4F2EE),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 23.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // 4. Progress bar with elapsed & total time
        Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
            ThinSlider(
                value = progress,
                onSeek = { f -> onSeek((f * state.durationMs).toLong()) },
                restHeight = 2.5.dp,
                activeHeight = 6.dp
            )
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
            ) {
                Text(formatTime(state.positionMs), color = Color(0xFFF4F2EE).copy(alpha = 0.56f), fontSize = 11.5.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                Text(formatTime(state.durationMs), color = Color(0xFFF4F2EE).copy(alpha = 0.56f), fontSize = 11.5.sp, style = TextStyle(fontFeatureSettings = "tnum"))
            }
        }

        // 5. Main row: Shuffle, Previous, Play/Pause (largest), Next, Repeat
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .widthIn(max = 356.dp)
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 4.dp)
        ) {
            DotsControlButton(
                active = state.shuffle,
                onClick = onToggleShuffle
            ) { tint ->
                Icon(AxioIcons.Shuffle, contentDescription = "Shuffle", tint = tint, modifier = Modifier.size(20.dp))
            }

            DotsControlButton(onClick = onPrev) { tint ->
                Icon(AxioIcons.Prev, contentDescription = "Previous", tint = tint, modifier = Modifier.size(24.dp))
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF4F2EE).copy(alpha = 0.06f))
                    .border(1.dp, Color(0xFFF4F2EE).copy(alpha = 0.28f), CircleShape)
                    .springClickable(pressedScale = 0.86f, onClick = onPlayPause)
            ) {
                if (state.isBuffering) {
                    CircularProgressIndicator(color = Color(0xFFF4F2EE), strokeWidth = 2.4.dp, modifier = Modifier.size(24.dp))
                } else {
                    AxioPlayPauseGlyph(isPlaying = state.isPlaying, tint = Color(0xFFF4F2EE), size = 28.dp)
                }
            }

            DotsControlButton(onClick = onNext) { tint ->
                Icon(AxioIcons.Next, contentDescription = "Next", tint = tint, modifier = Modifier.size(24.dp))
            }

            DotsControlButton(
                active = state.repeatMode != RepeatMode.OFF,
                onClick = onCycleRepeat
            ) { tint ->
                Icon(
                    if (state.repeatMode == RepeatMode.ONE) AxioIcons.RepeatOne else AxioIcons.Repeat,
                    contentDescription = "Repeat",
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // 6. Bottom row: Like, Lyrics, Queue
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .widthIn(max = 260.dp)
                .fillMaxWidth()
                .padding(top = 2.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .springClickable(pressedScale = 0.86f) { onToggleLike(track) }
            ) {
                Icon(
                    if (isLiked) AxioIcons.HeartFilled else AxioIcons.HeartOutline,
                    contentDescription = if (isLiked) "Unlike" else "Like",
                    tint = if (isLiked) Color(0xFFFF4B6B) else Color(0xFFF4F2EE).copy(alpha = 0.78f),
                    modifier = Modifier.size(20.dp)
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .springClickable(pressedScale = 0.86f, onClick = onOpenLyrics)
            ) {
                Icon(
                    AxioIcons.Lyrics,
                    contentDescription = "Lyrics",
                    tint = Color(0xFFF4F2EE).copy(alpha = 0.78f),
                    modifier = Modifier.size(20.dp)
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .springClickable(pressedScale = 0.86f, onClick = onOpenQueue)
            ) {
                Icon(
                    AxioIcons.Queue,
                    contentDescription = "Queue",
                    tint = Color(0xFFF4F2EE).copy(alpha = 0.78f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun DotsControlButton(
    active: Boolean = false,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit
) {
    val tint = if (active) Color(0xFFA9C4FF) else Color(0xFFF4F2EE).copy(alpha = 0.82f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .springClickable(pressedScale = 0.86f, onClick = onClick)
    ) {
        icon(tint)
        if (active) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = (-4).dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(tint)
            )
        }
    }
}
