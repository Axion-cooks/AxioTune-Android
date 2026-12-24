package com.axiotune.app.ui.screens.players

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.axiotune.app.model.RepeatMode
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioPlayPauseGlyph
import com.axiotune.app.ui.components.AxioSkipButton
import com.axiotune.app.ui.components.BitChordAmbientBackdrop
import com.axiotune.app.ui.components.LivePosterSurface
import com.axiotune.app.ui.components.ThinSlider
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.theme.AxioColors
import com.axiotune.app.ui.theme.formatTime
import kotlin.math.abs

// Exact prototype easing: cubic-bezier(.32, .72, 0, 1) over 650ms
private val FLOW_EASE = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private const val FLOW_MS = 650

/**
 * AxioTune Main Player — faithful Compose implementation of the user's chosen HTML prototype:
 * - Dual drifting blurred artwork backdrop (`.bg::before` / `.bg::after` + ambient mesh underlayer)
 * - 3D Cover Flow stage (prev/center/next with `rotateY ±34°`, `0.74x` scale, `0.70` alpha, swipe & tap)
 * - Apple Music Live Poster MP4 seamlessly playing on the center cover when available
 * - Exact dock geometry (`200dp`, `bottom: 12dp`, `28dp` horizontal padding, `3×2` control grid)
 * - Shared BetterLyrics word-by-word karaoke animation inside `#ly` (`top: 160dp`, `bottom: 224dp`)
 * - Queue sheet (`#sheet`) with Shuffle | Repeat pills + Playing Next list
 * - Floating top-right `#menu` (`Like`, `Shuffle`, `Repeat`, `More Options`).
 */
@Composable
fun AxioMainPlayerScreen(
    track: Track,
    state: PlayerUiState,
    lyricsOpen: Boolean,
    queueOpen: Boolean,
    onDismiss: () -> Unit,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onClosePanels: () -> Unit,
    onOpenMore: (Track) -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleLike: (Track) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onSelectLyricSource: (Int) -> Unit,
    onAdjustLyricsOffset: (Long) -> Unit
) {
    val panelOpen = lyricsOpen || queueOpen
    val isLiked = state.likes.any { it.id == track.id }
    val reduce = state.settings.reduceMotion
    val animMs = if (reduce) 0 else FLOW_MS
    var menuOpen by remember { mutableStateOf(false) }

    val view = LocalView.current
    DisposableEffect(lyricsOpen && state.settings.keepScreenOnLyrics) {
        val active = lyricsOpen && state.settings.keepScreenOnLyrics
        if (active) view.keepScreenOn = true
        onDispose { if (active) view.keepScreenOn = false }
    }

    val panelFrac by animateFloatAsState(
        targetValue = if (panelOpen) 1f else 0f,
        animationSpec = tween(animMs, easing = FLOW_EASE),
        label = "axioPanelFrac"
    )

    val progress = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f

    // Current synced lyric line for Stage peek (`#peek`)
    val activeLyricPeek = remember(state.lyricsSources, state.selectedLyricIndex, state.positionMs, state.lyricsOffsetMs) {
        val lines = state.lyricsSources.getOrNull(state.selectedLyricIndex)?.lines.orEmpty()
            .filter { !it.isInstrumental && it.text.isNotBlank() }
        if (lines.isEmpty()) ""
        else {
            val ms = (state.positionMs + state.lyricsOffsetMs).coerceAtLeast(0L)
            val idx = lines.indexOfLast { ms >= it.startMs }.coerceAtLeast(0)
            lines[idx].text
        }
    }

    // Queue neighbor tracks for 3D cover flow (`k = -1, 0, +1`)
    val prevTrack = remember(state.queue, state.queueIndex) {
        if (state.queue.size > 1 && state.queueIndex > 0) state.queue.getOrNull(state.queueIndex - 1)
        else if (state.queue.size > 1) state.queue.lastOrNull()?.takeIf { it.id != track.id }
        else null
    }
    val nextTrack = remember(state.queue, state.queueIndex) {
        if (state.queue.size > 1 && state.queueIndex in 0 until state.queue.lastIndex) state.queue.getOrNull(state.queueIndex + 1)
        else if (state.queue.size > 1) state.queue.firstOrNull()?.takeIf { it.id != track.id }
        else null
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // 1. Live dual-blob drifting blurred background (matching HTML `.bg::before` / `.bg::after`)
        AxioDriftingArtworkBackdrop(
            coverUrl = track.coverUrl,
            brightness = state.settings.backdropBrightness,
            animate = state.settings.ambientBlur && !reduce
        )

        // Tap anywhere outside menu to close it
        if (menuOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(28f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { menuOpen = false }
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val maxW = maxWidth
            val maxH = maxHeight

            // Exact HTML geometry formulas:
            // size = max(120, min(W * 0.86, H - 400))
            // top  = 72 + max(0, (H - 432 - size) / 2)
            val flowSize = (minOf(maxW * 0.82f, maxH - 400.dp)).coerceAtLeast(140.dp)
            val flowTop = 64.dp + ((maxH - 420.dp - flowSize) / 2f).coerceAtLeast(0.dp)

            val centerArtSize = lerp(flowSize, 64.dp, panelFrac)
            val centerArtX = lerp((maxW - flowSize) / 2f, 24.dp, panelFrac)
            val centerArtY = lerp(flowTop, 72.dp, panelFrac)
            val centerArtCorner = lerp(10.dp, 8.dp, panelFrac)

            // Side cards (`k = ±1`)
            val sideScale = 0.74f
            val sideSize = flowSize * sideScale
            val sideY = flowTop + (flowSize - sideSize) / 2f
            val sideAlpha = (1f - panelFrac) * 0.70f

            // Swipe gesture on the 3D cover flow stage
            var dragAccum by remember { mutableFloatStateOf(0f) }

            // 2. 3D Cover Flow cards (left / right neighbors + center active cover with Live Poster)
            if (sideAlpha > 0.02f) {
                prevTrack?.let { prev ->
                    val px = maxW / 2f - flowSize * 0.64f - sideSize / 2f
                    Box(
                        modifier = Modifier
                            .offset(x = px, y = sideY)
                            .size(sideSize)
                            .zIndex(8f)
                            .graphicsLayer {
                                alpha = sideAlpha
                                rotationY = 34f
                                cameraDistance = 12f * density
                            }
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !panelOpen) {
                                menuOpen = false
                                onPrev()
                            }
                    ) {
                        AsyncImage(
                            model = prev.coverUrl,
                            contentDescription = prev.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
                    }
                }
                nextTrack?.let { nxt ->
                    val nx = maxW / 2f + flowSize * 0.64f - sideSize / 2f
                    Box(
                        modifier = Modifier
                            .offset(x = nx, y = sideY)
                            .size(sideSize)
                            .zIndex(8f)
                            .graphicsLayer {
                                alpha = sideAlpha
                                rotationY = -34f
                                cameraDistance = 12f * density
                            }
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !panelOpen) {
                                menuOpen = false
                                onNext()
                            }
                    ) {
                        AsyncImage(
                            model = nxt.coverUrl,
                            contentDescription = nxt.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
                    }
                }
            }

            // Center active cover (with Live Poster MP4 when available)
            LivePosterSurface(
                coverUrl = track.coverUrl,
                livePosterUrl = state.livePosterUrl,
                contentDescription = track.title,
                isPlaying = state.isPlaying,
                enabled = !reduce && !panelOpen,
                modifier = Modifier
                    .offset(x = centerArtX, y = centerArtY)
                    .size(centerArtSize)
                    .zIndex(10f)
                    .shadow(
                        elevation = (18.dp * (1f - panelFrac * 0.6f)).coerceAtLeast(4.dp),
                        shape = RoundedCornerShape(centerArtCorner),
                        ambientColor = Color.Black,
                        spotColor = Color.Black
                    )
                    .clip(RoundedCornerShape(centerArtCorner))
                    .background(AxioColors.SurfaceHigh)
                    .pointerInput(panelOpen) {
                        if (panelOpen) return@pointerInput
                        detectHorizontalDragGestures(
                            onDragStart = { dragAccum = 0f },
                            onHorizontalDrag = { _, delta -> dragAccum += delta },
                            onDragEnd = {
                                if (dragAccum < -90f) onNext()
                                else if (dragAccum > 90f) onPrev()
                                dragAccum = 0f
                            }
                        )
                    }
                    .clickable {
                        menuOpen = false
                        if (panelOpen) onClosePanels() else onToggleLyrics()
                    }
            )

            // 3. Top-left glass Minimise button (`#back`: 44dp circle, top 20, left 20)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset(x = 20.dp, y = 16.dp)
                    .size(44.dp)
                    .zIndex(20f)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                    .springClickable(pressedScale = 0.88f) {
                        menuOpen = false
                        onDismiss()
                    }
            ) {
                Icon(
                    AxioIcons.Down,
                    contentDescription = "Minimise",
                    tint = Color.White.copy(alpha = 0.88f),
                    modifier = Modifier.size(22.dp)
                )
            }

            // 4. Top-right More (`•••`) button — shifts smoothly from (top 16, right 20) to (top 82, right 16) in Lyrics/Queue
            val moreTop by animateDpAsState(if (panelOpen) 82.dp else 16.dp, tween(animMs, easing = FLOW_EASE), label = "moreTop")
            val moreEnd by animateDpAsState(if (panelOpen) 16.dp else 20.dp, tween(animMs, easing = FLOW_EASE), label = "moreEnd")
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = moreTop, end = moreEnd)
                    .size(44.dp)
                    .zIndex(20f)
                    .clip(CircleShape)
                    .springClickable(pressedScale = 0.88f) { menuOpen = !menuOpen }
            ) {
                Icon(
                    AxioIcons.More,
                    contentDescription = "More options",
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(22.dp)
                )
            }

            // 5. Title & Artist (`#head`) — centered under poster in Stage; left-aligned beside 64dp cover in Lyrics/Queue
            val headTop = lerp(flowTop + flowSize + 18.dp, 80.dp, panelFrac)
            val headStart = lerp(24.dp, 100.dp, panelFrac)
            val headEnd = lerp(24.dp, 64.dp, panelFrac)
            Box(
                modifier = Modifier
                    .padding(start = headStart, end = headEnd)
                    .offset(y = headTop)
                    .fillMaxWidth()
                    .zIndex(16f)
                    .clickable(enabled = panelOpen) {
                        menuOpen = false
                        onClosePanels()
                    }
            ) {
                AnimatedContent(
                    targetState = track,
                    transitionSpec = { fadeIn(tween(240)).togetherWith(fadeOut(tween(140))) },
                    label = "axioMainHead"
                ) { cur ->
                    Column(
                        horizontalAlignment = if (panelFrac > 0.5f) Alignment.Start else Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = cur.title,
                            color = Color.White,
                            fontSize = (22f + (17f - 22f) * panelFrac).sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.02f * 22f).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = if (panelFrac > 0.5f) TextAlign.Start else TextAlign.Center
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = cur.artist,
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = (15f + (14.5f - 15f) * panelFrac).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = if (panelFrac > 0.5f) TextAlign.Start else TextAlign.Center
                        )
                    }
                }
            }

            // 6. Stage single lyric peek (`#peek`: bottom 224dp, centered, tap opens Lyrics)
            if (activeLyricPeek.isNotBlank() && maxH > 720.dp) {
                Text(
                    text = activeLyricPeek,
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 24.dp, end = 24.dp, bottom = 224.dp)
                        .graphicsLayer { alpha = ((1f - panelFrac * 2f) * 0.85f).coerceIn(0f, 0.85f) }
                        .clickable(enabled = !panelOpen) { onToggleLyrics() }
                )
            }

            // 7. Lyrics (`#ly`) — exact HTML viewport (top: 156dp, bottom: 224dp, left/right: 24dp)
            //    with our exact BetterLyrics word-by-word karaoke animation + vertical fade mask!
            if (panelFrac > 0.02f && lyricsOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 24.dp, end = 24.dp, top = 152.dp, bottom = 222.dp)
                        .zIndex(15f)
                        .graphicsLayer {
                            alpha = ((panelFrac - 0.12f) / 0.88f).coerceIn(0f, 1f)
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.18f to Color.Black,
                                    0.74f to Color.Black,
                                    1f to Color.Transparent
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        }
                ) {
                    AxioBrowserLyricsPanel(
                        state = state,
                        onSeek = onSeek,
                        onSelectSource = onSelectLyricSource,
                        onAdjustOffset = onAdjustLyricsOffset
                    )
                }
            }

            // 8. Queue (`#sheet`) — exact HTML layout: 2-column Shuffle | Repeat pills + "Playing Next" rows
            if (panelFrac > 0.02f && queueOpen) {
                val upNext = state.queue.mapIndexed { idx, t -> idx to t }
                    .filter { (idx, _) -> if (state.queueIndex >= 0) idx > state.queueIndex else true }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 24.dp, end = 24.dp, top = 152.dp, bottom = 222.dp)
                        .zIndex(15f)
                        .graphicsLayer { alpha = ((panelFrac - 0.12f) / 0.88f).coerceIn(0f, 1f) }
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        QueueSheetPill(
                            label = "Shuffle",
                            active = state.shuffle,
                            onClick = onToggleShuffle,
                            modifier = Modifier.weight(1f)
                        )
                        QueueSheetPill(
                            label = if (state.repeatMode == RepeatMode.ONE) "Repeat One" else "Repeat",
                            active = state.repeatMode != RepeatMode.OFF,
                            onClick = onCycleRepeat,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = "Playing Next",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp)
                    )
                    if (upNext.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Nothing here yet.", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp)
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(upNext, key = { _, p -> "axq_${p.first}_${p.second.id}" }) { _, (idx, tr) ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .springClickable(pressedScale = 0.985f) { onPlayQueueIndex(idx) }
                                        .padding(vertical = 7.dp)
                                ) {
                                    AsyncImage(
                                        model = tr.coverUrl,
                                        contentDescription = tr.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(AxioColors.SurfaceHigh)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(tr.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(tr.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 9. Exact HTML Bottom Dock (`#dock`: height 200dp, bottom 12dp, paddingHorizontal 28dp)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(200.dp)
                    .padding(start = 28.dp, end = 28.dp, bottom = 12.dp)
                    .zIndex(18f),
                verticalArrangement = Arrangement.Top
            ) {
                // Seek row: elapsed — 3dp track slider — -remaining
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().height(28.dp)
                ) {
                    Text(
                        text = formatTime(state.positionMs),
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 12.sp,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    ThinSlider(
                        value = progress,
                        onSeek = { f -> onSeek((f * state.durationMs).toLong()) },
                        restHeight = 3.dp,
                        activeHeight = 6.dp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "-${formatTime((state.durationMs - state.positionMs).coerceAtLeast(0L))}",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 12.sp,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }

                Spacer(Modifier.height(22.dp))

                // Grid Row 1: Prev (32dp) | Play/Pause (72dp touch, 44dp glyph) | Next (32dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        AxioSkipButton(
                            previous = true,
                            tint = Color.White.copy(alpha = if (state.queueIndex > 0 || state.positionMs > 3000L) 0.9f else 0.45f),
                            iconSize = 32.dp,
                            buttonSize = 52.dp,
                            onClick = onPrev
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(72.dp)
                            .springClickable(pressedScale = 0.88f, onClick = onPlayPause)
                    ) {
                        if (state.isBuffering) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(32.dp))
                        } else {
                            AxioPlayPauseGlyph(isPlaying = state.isPlaying, tint = Color.White, size = 44.dp)
                        }
                    }
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        AxioSkipButton(
                            previous = false,
                            tint = Color.White.copy(alpha = 0.9f),
                            iconSize = 32.dp,
                            buttonSize = 52.dp,
                            onClick = onNext
                        )
                    }
                }

                Spacer(Modifier.height(22.dp))

                // Grid Row 2: Lyrics (`lb`, col 1) | (empty col 2) | Queue (`qb`, col 3)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        DockModeToggle(
                            icon = AxioIcons.Lyrics,
                            contentDescription = "Lyrics",
                            active = lyricsOpen,
                            onClick = { menuOpen = false; onToggleLyrics() }
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        DockModeToggle(
                            icon = AxioIcons.Queue,
                            contentDescription = "Queue",
                            active = queueOpen,
                            onClick = { menuOpen = false; onToggleQueue() }
                        )
                    }
                }
            }

            // 10. Floating More Menu (`#menu`: 200dp wide, 14dp radius, #222224f2)
            val menuTop = if (panelOpen) 130.dp else 64.dp
            AnimatedVisibility(
                visible = menuOpen,
                enter = fadeIn(tween(150)) + scaleIn(tween(180), initialScale = 0.9f, transformOrigin = TransformOrigin(1f, 0f)),
                exit = fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.94f, transformOrigin = TransformOrigin(1f, 0f)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = menuTop, end = 20.dp)
                    .zIndex(30f)
            ) {
                Column(
                    modifier = Modifier
                        .width(200.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xF2222224))
                        .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .padding(6.dp)
                ) {
                    PlayerMenuRow(
                        icon = if (isLiked) AxioIcons.HeartFilled else AxioIcons.HeartOutline,
                        label = if (isLiked) "Liked" else "Like",
                        active = isLiked,
                        onClick = { onToggleLike(track); menuOpen = false }
                    )
                    PlayerMenuRow(
                        icon = AxioIcons.Shuffle,
                        label = "Shuffle",
                        active = state.shuffle,
                        onClick = { onToggleShuffle(); menuOpen = false }
                    )
                    PlayerMenuRow(
                        icon = if (state.repeatMode == RepeatMode.ONE) AxioIcons.RepeatOne else AxioIcons.Repeat,
                        label = when (state.repeatMode) {
                            RepeatMode.ONE -> "Repeat One"
                            RepeatMode.ALL -> "Repeat All"
                            RepeatMode.OFF -> "Repeat"
                        },
                        active = state.repeatMode != RepeatMode.OFF,
                        onClick = { onCycleRepeat(); menuOpen = false }
                    )
                    PlayerMenuRow(
                        icon = AxioIcons.Download,
                        label = "Track options",
                        active = false,
                        onClick = { menuOpen = false; onOpenMore(track) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DockModeToggle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(if (active) Color(0xE6FFFFFF) else Color.Transparent, tween(200), label = "dockToggleBg")
    val tint by animateColorAsState(if (active) Color(0xFF111111) else Color.White.copy(alpha = 0.80f), tween(200), label = "dockToggleTint")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .springClickable(pressedScale = 0.88f, onClick = onClick)
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun QueueSheetPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(if (active) Color(0xE6FFFFFF) else Color(0x1FFFFFFF), tween(200), label = "qpBg")
    val fg by animateColorAsState(if (active) Color(0xFF111111) else Color.White, tween(200), label = "qpFg")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .springClickable(pressedScale = 0.94f, onClick = onClick)
    ) {
        Text(label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PlayerMenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
    ) {
        Icon(icon, contentDescription = label, tint = Color.White.copy(alpha = if (active) 1f else 0.8f), modifier = Modifier.size(20.dp))
        Text(label, color = Color.White.copy(alpha = if (active) 1f else 0.85f), fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
    }
}

/**
 * Dual drifting blurred artwork backdrop matching the HTML prototype's `.bg::before` & `.bg::after`.
 * Uses pre-blurred high-smoothness cover textures (zero GL SurfaceView bugs, zero pixelation).
 */
@Composable
private fun AxioDriftingArtworkBackdrop(
    coverUrl: String,
    brightness: Float,
    animate: Boolean
) {
    val inf = rememberInfiniteTransition(label = "axioDrift")
    val phaseA by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(18000, easing = LinearEasing), AnimRepeatMode.Reverse),
        label = "driftA"
    )
    val phaseB by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(23000, easing = LinearEasing), AnimRepeatMode.Reverse),
        label = "driftB"
    )
    val a = if (animate) phaseA else 0.2f
    val b = if (animate) phaseB else 0.7f

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // Base smooth color wash (reuses BitChordBackdropCache's heavily blurred 192x192 bitmap)
        BitChordAmbientBackdrop(
            coverUrl = coverUrl,
            showFullBlur = true,
            brightness = brightness.coerceIn(0.35f, 0.72f),
            isPlaying = animate,
            activeOnScreen = true,
            enableFluidShader = false
        )
        // Subtle moving dual tint glows for the 18s/23s organic rotation feel
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = (a - 0.5f) * 140f
                    translationY = (a - 0.5f) * 100f
                    scaleX = 1.25f + a * 0.20f
                    scaleY = 1.25f + a * 0.20f
                }
                .background(
                    Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.08f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.55f)
                .graphicsLayer {
                    translationX = (0.5f - b) * 130f
                    translationY = (b - 0.5f) * 120f
                    scaleX = 1.3f
                    scaleY = 1.3f
                }
                .background(
                    Brush.radialGradient(
                        listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent)
                    )
                )
        )
        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)))
    }
}
