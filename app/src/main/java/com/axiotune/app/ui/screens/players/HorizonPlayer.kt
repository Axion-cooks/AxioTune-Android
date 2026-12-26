package com.axiotune.app.ui.screens.players

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axiotune.app.model.RepeatMode
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioPlayPauseGlyph
import com.axiotune.app.ui.components.AxioSkipButton
import com.axiotune.app.ui.components.rememberArtworkPalette
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.theme.formatTime
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private data class HorizonPalette(
    val topSky: Color,
    val midSky: Color,
    val lowSky: Color,
    val sun: Color,
    val water: Color
)

/**
 * Exact implementation of user-submitted "AxioTune — Horizon":
 * Procedural sunset sky tinted from the current album cover, sinking sun, shimmering water reflection,
 * and 56-bar interactive waveform horizon that you drag straight across to scrub through the track.
 */
@Composable
fun HorizonPlayerTheme(
    track: Track,
    state: PlayerUiState,
    onDismiss: () -> Unit,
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
    val isLiked = state.likes.any { it.id == track.id }
    val seed = abs(track.id.hashCode())
    val artPal = rememberArtworkPalette(track.coverUrl)
    val pal = HorizonPalette(
        topSky = Color(0xFF0E0E1C).copy(alpha = 1f),
        midSky = artPal.skyMid,
        lowSky = artPal.skyLow,
        sun = Color(0xFFFFE5BE),
        water = artPal.darkSurface
    )
    val cream = Color(0xFFFFF4EA)
    val p = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f

    val wave = remember(track.id) {
        List(56) { k ->
            val v = (0.25f + 0.75f * abs(sin(k * (0.37f + (seed % 5) * 0.11f)) * cos(k * 0.13f + seed))) *
                (0.35f + 0.65f * sin(Math.PI.toFloat() * (k + 1) / 57f))
            v.coerceIn(0.12f, 1f)
        }
    }

    val animateHorizon = state.isPlaying && !state.settings.reduceMotion
    val phase: Float = if (animateHorizon) {
        val infinite = rememberInfiniteTransition(label = "horizon")
        val pAnim by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2).toFloat(),
            animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), AnimRepeatMode.Restart),
            label = "horizonPhase"
        )
        pAnim
    } else 0f
    var canvasW by remember { mutableFloatStateOf(1f) }
    val padPx = with(LocalDensity.current) { 24.dp.toPx() }

    Box(modifier = Modifier.fillMaxSize()) {
        // Full-screen interactive Horizon Canvas (drag horizontally anywhere to scrub!)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasW = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(state.durationMs) {
                    detectTapGestures { off ->
                        if (state.durationMs > 0L) {
                            val span = (canvasW - padPx * 2f).coerceAtLeast(1f)
                            val frac = ((off.x - padPx) / span).coerceIn(0f, 0.999f)
                            onSeek((frac * state.durationMs).toLong())
                        }
                    }
                }
                .pointerInput(state.durationMs) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        if (state.durationMs > 0L) {
                            val span = (canvasW - padPx * 2f).coerceAtLeast(1f)
                            val frac = ((change.position.x - padPx) / span).coerceIn(0f, 0.999f)
                            onSeek((frac * state.durationMs).toLong())
                        }
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val horizonY = h * 0.64f
            val t = if (state.isPlaying) phase else 0f

            // Sky gradient
            drawRect(
                brush = Brush.verticalGradient(
                    0f to pal.topSky, 0.6f to pal.midSky, 1f to pal.lowSky,
                    endY = horizonY
                ),
                size = Size(w, horizonY)
            )

            // Sinking sun + halo glow
            val sunX = w * (0.30f + 0.40f * p)
            val sunY = horizonY - 150.dp.toPx() + 168.dp.toPx() * p
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(pal.sun.copy(alpha = 0.50f), Color.Transparent),
                    center = Offset(sunX, sunY),
                    radius = 185.dp.toPx()
                ),
                radius = 185.dp.toPx(),
                center = Offset(sunX, sunY)
            )
            clipRect(0f, 0f, w, horizonY) {
                drawCircle(color = pal.sun, radius = 50.dp.toPx(), center = Offset(sunX, sunY))
            }

            // Water half
            drawRect(
                brush = Brush.verticalGradient(
                    0f to pal.midSky, 0.3f to pal.water, 1f to pal.water,
                    startY = horizonY, endY = h
                ),
                topLeft = Offset(0f, horizonY),
                size = Size(w, h - horizonY)
            )

            // Shimmering sun reflection streaks
            for (i in 0 until 22) {
                val rw = (90f - i * 3f).dp.toPx() * (1f + 0.25f * sin(t * 2f + i * 1.7f))
                val rx = sunX - rw / 2f + sin(t + i) * 5.dp.toPx()
                val ry = horizonY + (6 + i * 7).dp.toPx()
                val alpha = (0.45f * (1f - i / 22f) * (1f - p * 0.55f)).coerceIn(0f, 1f)
                drawRect(color = pal.sun.copy(alpha = alpha), topLeft = Offset(rx, ry), size = Size(rw, 2.dp.toPx()))
            }

            // 56-bar waveform horizon + water reflection
            val hPad = 24.dp.toPx()
            val step = (w - hPad * 2f) / wave.size
            val barW = step * 0.55f
            wave.forEachIndexed { idx, v ->
                val past = idx.toFloat() / wave.size < p
                val barH = v * 78.dp.toPx() * (1f + 0.06f * sin(t * 4f + idx * 0.6f))
                val x = hPad + idx * step
                val col = if (past) cream else pal.water
                drawRect(color = col.copy(alpha = if (past) 0.95f else 0.78f), topLeft = Offset(x, horizonY - barH), size = Size(barW, barH))
                drawRect(color = col.copy(alpha = if (past) 0.30f else 0.25f), topLeft = Offset(x, horizonY + 2.dp.toPx()), size = Size(barW, barH * 0.55f))
            }
        }

        // Top subtle theme-matched chrome + centered serif title/italic artist
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp)
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(AxioIcons.Down, contentDescription = "Close", tint = cream.copy(alpha = 0.85f), modifier = Modifier.size(22.dp).springClickable(pressedScale = 0.86f, onClick = onDismiss))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(AxioIcons.Lyrics, contentDescription = "Lyrics", tint = cream.copy(alpha = 0.85f), modifier = Modifier.size(20.dp).springClickable(pressedScale = 0.86f, onClick = onOpenLyrics))
                    Icon(AxioIcons.Queue, contentDescription = "Queue", tint = cream.copy(alpha = 0.85f), modifier = Modifier.size(20.dp).springClickable(pressedScale = 0.86f, onClick = onOpenQueue))
                    Icon(AxioIcons.More, contentDescription = "More", tint = cream.copy(alpha = 0.85f), modifier = Modifier.size(20.dp).springClickable(pressedScale = 0.86f) { onOpenMore(track) })
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = track.title,
                color = cream,
                fontSize = 36.sp,
                lineHeight = 40.sp,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = track.artist,
                color = cream.copy(alpha = 0.82f),
                fontSize = 19.sp,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Bottom minimalist footer matching HTML: timestamps + Prev | 76dp outlined circle | Next
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 34.dp, end = 34.dp, bottom = 26.dp)
        ) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(formatTime(state.positionMs), color = cream.copy(alpha = 0.68f), fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                Text(formatTime(state.durationMs), color = cream.copy(alpha = 0.68f), fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
            }
            Spacer(Modifier.height(20.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(38.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                AxioSkipButton(previous = true, tint = cream, iconSize = 28.dp, buttonSize = 52.dp, onClick = onPrev)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .border(1.dp, cream.copy(alpha = 0.55f), CircleShape)
                        .springClickable(pressedScale = 0.90f, onClick = onPlayPause)
                ) {
                    if (state.isBuffering) {
                        CircularProgressIndicator(color = cream, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                    } else {
                        AxioPlayPauseGlyph(isPlaying = state.isPlaying, tint = cream, size = 30.dp)
                    }
                }
                AxioSkipButton(previous = false, tint = cream, iconSize = 28.dp, buttonSize = 52.dp, onClick = onNext)
            }
            Spacer(Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    AxioIcons.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (state.shuffle) cream else cream.copy(alpha = 0.42f),
                    modifier = Modifier.size(19.dp).springClickable(pressedScale = 0.86f, onClick = onToggleShuffle)
                )
                Icon(
                    if (isLiked) AxioIcons.HeartFilled else AxioIcons.HeartOutline,
                    contentDescription = if (isLiked) "Unlike" else "Like",
                    tint = if (isLiked) cream else cream.copy(alpha = 0.42f),
                    modifier = Modifier.size(20.dp).springClickable(pressedScale = 0.86f) { onToggleLike(track) }
                )
                Icon(
                    if (state.repeatMode == RepeatMode.ONE) AxioIcons.RepeatOne else AxioIcons.Repeat,
                    contentDescription = "Repeat",
                    tint = if (state.repeatMode != RepeatMode.OFF) cream else cream.copy(alpha = 0.42f),
                    modifier = Modifier.size(19.dp).springClickable(pressedScale = 0.86f, onClick = onCycleRepeat)
                )
            }
        }
    }
}
