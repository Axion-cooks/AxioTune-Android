package com.axiotune.app.ui.screens.players

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axiotune.app.model.RepeatMode
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioImage
import com.axiotune.app.ui.components.AxioPlayPauseGlyph
import com.axiotune.app.ui.components.AxioSkipButton
import com.axiotune.app.ui.components.rememberArtworkPalette
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.theme.formatTime
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Exact implementation of user-submitted "AxioTune — 3D":
 * - Dynamic background & accent extracted from the current track's album cover
 * - Finger-tiltable 3D album sleeve with vinyl disc sliding out & spinning while playing
 * - Rotating 3D drum lyrics cylinder (tap any line to jump)
 * - Dot seekbar with thumb bounce
 * - Tactile raised-shadow buttons that physically depress 6dp on press
 */
@Composable
fun Stage3DPlayerTheme(
    track: Track,
    state: PlayerUiState,
    onDismiss: () -> Unit,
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
    val artPal = rememberArtworkPalette(track.coverUrl)
    val bgColor = artPal.darkSurface
    val accentColor = artPal.accent
    val p = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f

    var targetRx by remember { mutableFloatStateOf(0f) }
    var targetRy by remember { mutableFloatStateOf(0f) }
    val rx by animateFloatAsState(targetRx, spring(dampingRatio = 0.65f, stiffness = 180f), label = "rx")
    val ry by animateFloatAsState(targetRy, spring(dampingRatio = 0.65f, stiffness = 180f), label = "ry")
    val slideOut by animateFloatAsState(if (state.isPlaying) 1f else 0f, spring(dampingRatio = 0.72f, stiffness = 160f), label = "discOut")

    val animateStage = state.isPlaying && !state.settings.reduceMotion
    val spinDeg: Float
    val floatDeg: Float
    if (animateStage) {
        val inf = rememberInfiniteTransition(label = "vinylSpin")
        val s by inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), AnimRepeatMode.Restart),
            label = "spin"
        )
        val f by inf.animateFloat(
            initialValue = -3.5f,
            targetValue = 3.5f,
            animationSpec = infiniteRepeatable(tween(2800), AnimRepeatMode.Reverse),
            label = "float"
        )
        spinDeg = s
        floatDeg = f
    } else {
        spinDeg = 0f
        floatDeg = 0f
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        // Top header: subtle close/queue/more + centered bold title & artist
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(AxioIcons.Down, contentDescription = "Close", tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(22.dp).springClickable(pressedScale = 0.86f, onClick = onDismiss))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(AxioIcons.Queue, contentDescription = "Queue", tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(20.dp).springClickable(pressedScale = 0.86f, onClick = onOpenQueue))
                    Icon(AxioIcons.More, contentDescription = "More", tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(20.dp).springClickable(pressedScale = 0.86f) { onOpenMore(track) })
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(track.title, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = Color.White.copy(alpha = 0.65f), fontSize = 15.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        // 3D tilting cover + emerging grooved vinyl disc
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = { targetRx = 0f; targetRy = 0f },
                        onDragCancel = { targetRx = 0f; targetRy = 0f }
                    ) { change, drag ->
                        change.consume()
                        targetRy = (targetRy + drag.x * 0.14f).coerceIn(-22f, 22f)
                        targetRx = (targetRx - drag.y * 0.14f).coerceIn(-18f, 18f)
                    }
                }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(210.dp)
                    .graphicsLayer {
                        cameraDistance = 12f * density
                        translationX = -slideOut * 28.dp.toPx()
                        rotationX = rx + floatDeg * 0.45f
                        rotationY = ry + floatDeg
                    }
            ) {
                // Grooved spinning vinyl disc sliding out from right side of sleeve
                Canvas(
                    modifier = Modifier
                        .size(198.dp)
                        .graphicsLayer {
                            translationX = slideOut * 78.dp.toPx()
                            rotationZ = if (state.isPlaying) spinDeg else 0f
                        }
                ) {
                    val r = size.minDimension / 2f
                    val center = Offset(r, r)
                    drawCircle(Color(0xFF141416), radius = r, center = center)
                    for (g in 4..18) {
                        drawCircle(
                            color = Color(0xFF28282E).copy(alpha = 0.55f),
                            radius = r * (0.28f + g * 0.038f),
                            center = center,
                            style = Stroke(width = 1.2f)
                        )
                    }
                    drawCircle(accentColor, radius = r * 0.24f, center = center)
                    drawCircle(bgColor, radius = r * 0.06f, center = center)
                }

                // Tilting album cover sleeve
                AxioImage(
                    url = track.coverUrl,
                    contentDescription = track.title,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .size(204.dp)
                        .shadow(22.dp, RoundedCornerShape(12.dp), ambientColor = Color.Black, spotColor = Color.Black)
                )
            }
        }

        // Rotating 3D drum lyrics cylinder
        val source = state.lyricsSources.getOrNull(state.selectedLyricIndex)
        val lines = source?.lines.orEmpty()
        val effectiveMs = (state.positionMs + state.lyricsOffsetMs).coerceAtLeast(0L)
        val activeIdx = remember(lines, effectiveMs) {
            if (lines.isEmpty()) 0 else lines.indexOfLast { effectiveMs >= it.startMs }.coerceAtLeast(0)
        }
        val smoothRoll by animateFloatAsState(activeIdx.toFloat(), spring(dampingRatio = 0.78f, stiffness = 200f), label = "drumRoll")

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth().height(126.dp)
        ) {
            if (lines.isEmpty()) {
                Text(
                    if (state.lyricsLoading) "Loading lyrics…" else "Drag cover to tilt in 3D",
                    color = accentColor.copy(alpha = 0.78f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
            } else {
                val start = (activeIdx - 2).coerceAtLeast(0)
                val end = (activeIdx + 2).coerceAtMost(lines.lastIndex)
                for (i in start..end) {
                    val line = lines[i]
                    val delta = i - smoothRoll
                    val angle = (delta * 32f).coerceIn(-85f, 85f)
                    val alpha = (1f - abs(angle) / 85f).coerceIn(0f, 1f)
                    val isCur = i == activeIdx
                    Text(
                        text = if (line.isInstrumental) "• • •" else line.text,
                        color = if (isCur) accentColor else Color.White.copy(alpha = 0.55f),
                        fontSize = 17.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                cameraDistance = 12f * density
                                translationY = delta * 30.dp.toPx()
                                rotationX = -angle * 0.7f
                                scaleX = if (isCur) 1.08f else 0.94f
                                scaleY = if (isCur) 1.08f else 0.94f
                                this.alpha = alpha
                            }
                            .clickable { onSeek((line.startMs - state.lyricsOffsetMs).coerceAtLeast(0L)) }
                    )
                }
            }
        }

        // Dot seekbar matching HTML (5dp accent bar + 16dp white dot)
        Column(modifier = Modifier.fillMaxWidth()) {
            var wPx by remember { mutableFloatStateOf(1f) }
            val latestOnSeek by rememberUpdatedState(onSeek)
            val latestDurationMs by rememberUpdatedState(state.durationMs)
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .onSizeChanged { wPx = it.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(Unit) {
                        detectTapGestures { off ->
                            val frac = (off.x / wPx).coerceIn(0f, 1f)
                            latestOnSeek((frac * latestDurationMs).toLong().coerceAtLeast(0L))
                        }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            val frac = (change.position.x / wPx).coerceIn(0f, 1f)
                            latestOnSeek((frac * latestDurationMs).toLong().coerceAtLeast(0L))
                        }
                    }
            ) {
                Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)))
                Box(Modifier.fillMaxWidth(p).height(5.dp).clip(CircleShape).background(accentColor))
                Box(
                    modifier = Modifier.fillMaxWidth(p),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Box(Modifier.size(16.dp).clip(CircleShape).background(Color.White))
                }
            }
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(formatTime(state.positionMs), color = Color.White.copy(alpha = 0.62f), fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                Text(formatTime(state.durationMs), color = Color.White.copy(alpha = 0.62f), fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
            }
        }

        // Tactile raised-shadow buttons + theme-matched bottom Shuffle / Like / Repeat strip
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(26.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Tactile3DButton(size = 60.dp, fill = Color.White.copy(alpha = 0.14f), onClick = onPrev) {
                    AxioSkipButton(previous = true, tint = Color.White, iconSize = 26.dp, buttonSize = 54.dp, onClick = onPrev)
                }
                Tactile3DButton(size = 82.dp, fill = accentColor, onClick = onPlayPause) {
                    if (state.isBuffering) {
                        CircularProgressIndicator(color = bgColor, strokeWidth = 3.dp, modifier = Modifier.size(30.dp))
                    } else {
                        AxioPlayPauseGlyph(isPlaying = state.isPlaying, tint = bgColor, size = 34.dp)
                    }
                }
                Tactile3DButton(size = 60.dp, fill = Color.White.copy(alpha = 0.14f), onClick = onNext) {
                    AxioSkipButton(previous = false, tint = Color.White, iconSize = 26.dp, buttonSize = 54.dp, onClick = onNext)
                }
            }
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    AxioIcons.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (state.shuffle) accentColor else Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(20.dp).springClickable(pressedScale = 0.85f, onClick = onToggleShuffle)
                )
                Icon(
                    if (isLiked) AxioIcons.HeartFilled else AxioIcons.HeartOutline,
                    contentDescription = if (isLiked) "Unlike" else "Like",
                    tint = if (isLiked) accentColor else Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(21.dp).springClickable(pressedScale = 0.85f) { onToggleLike(track) }
                )
                Icon(
                    if (state.repeatMode == RepeatMode.ONE) AxioIcons.RepeatOne else AxioIcons.Repeat,
                    contentDescription = "Repeat",
                    tint = if (state.repeatMode != RepeatMode.OFF) accentColor else Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(20.dp).springClickable(pressedScale = 0.85f, onClick = onCycleRepeat)
                )
            }
        }
    }
}

@Composable
private fun Tactile3DButton(
    size: Dp,
    fill: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val pressY by animateFloatAsState(
        targetValue = if (pressed) 6f else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 620f),
        label = "press3d"
    )
    Box(modifier = Modifier.size(size, size + 6.dp)) {
        // Bottom 3D shadow lip
        Box(
            modifier = Modifier
                .size(size)
                .offset(y = 6.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.36f))
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .offset { IntOffset(0, pressY.dp.toPx().roundToInt()) }
                .clip(CircleShape)
                .background(fill)
                .clickable(interactionSource = src, indication = null, onClick = onClick)
        ) {
            content()
        }
    }
}
