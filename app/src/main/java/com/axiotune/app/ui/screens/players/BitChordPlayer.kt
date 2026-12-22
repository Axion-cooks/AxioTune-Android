package com.axiotune.app.ui.screens.players

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.axiotune.app.model.LyricLine
import com.axiotune.app.model.RepeatMode
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.AxioPlayPauseGlyph
import com.axiotune.app.ui.components.AxioSkipButton
import com.axiotune.app.ui.components.BitChordAmbientBackdrop
import com.axiotune.app.ui.components.BitChordCircleButton
import com.axiotune.app.ui.components.ThinSlider
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.theme.AxioColors
import com.axiotune.app.ui.theme.formatTime
import kotlin.math.abs
import kotlin.math.roundToInt

private const val BC_CHROME_ALPHA = 0.73f
private val BC_THIN_WHITE = Color.White.copy(alpha = BC_CHROME_ALPHA)

/**
 * Faithful port of kushagrasinghx/BitChord NowPlayingScreen + PlayerQueue + PlayerLyrics:
 * - Procedural ArtworkMesh backdrop at rest; pre-blurred darkened artwork backdrop for Lyrics/Queue
 * - Unified sleeve collapse animation (420ms CubicBezier 0.32,0.72,0,1): one sleeve shrinks from
 *   full-width square (14dp corners) into the 54dp top-left header thumbnail (8dp corners)
 *   alongside title/artist/Star/More when opening EITHER Lyrics OR Inline Queue
 * - Exact QueuePlaybackControls (Shuffle, Repeat, Autoplay Infinity capsules) + fadingEdges list
 * - Exact PlayerLyrics falloff alpha/scale + held-word glow (0.62f) + AxioTune multi-source popover
 * - Exact TransportRow (SpaceAround, rounded double-triangle Skip + 74dp morphing Play/Pause)
 * - Exact PlayerActionRow (LyricsQuote tile | frosted 2-pill Shuffle/Repeat | Queue w/ corner badges)
 */
@Composable
fun BitChordPlayerScreen(
    track: Track,
    state: PlayerUiState,
    lyricsOpen: Boolean,
    queueOpen: Boolean,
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
    onToggleAutoplay: () -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onSelectLyricSource: (Int) -> Unit,
    onAdjustLyricsOffset: (Long) -> Unit
) {
    val panelOpen = lyricsOpen || queueOpen
    val collapse by animateFloatAsState(
        targetValue = if (panelOpen) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (state.settings.reduceMotion) 0 else AxioMotion.CollapseMs,
            easing = AxioMotion.CollapseEase
        ),
        label = "bcCollapse"
    )
    val artScale by animateFloatAsState(
        targetValue = if (state.isPlaying) 1f else 0.88f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = androidx.compose.animation.core.Spring.StiffnessLow),
        label = "bcArtScale"
    )

    val view = LocalView.current
    DisposableEffect(lyricsOpen && state.settings.keepScreenOnLyrics) {
        val active = lyricsOpen && state.settings.keepScreenOnLyrics
        if (active) view.keepScreenOn = true
        onDispose { if (active) view.keepScreenOn = false }
    }

    val isLiked = state.likes.any { it.id == track.id }
    val progress = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Exact BitChord ArtworkMesh backdrop (crossfades to blurred cover when Lyrics or Queue is open)
        BitChordAmbientBackdrop(
            coverUrl = track.coverUrl,
            showFullBlur = panelOpen || !state.settings.ambientBlur,
            brightness = state.settings.backdropBrightness
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp)
        ) {
            // 2. Top expanding/collapsing Sleeve + Header area
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                val maxW = maxWidth
                val maxH = maxHeight
                val headerH = 58.dp
                val thumbSize = 50.dp
                val artTitleGap = 20.dp
                val previewReserve = 34.dp
                val fullArt = minOf(maxW, (maxH - headerH - artTitleGap - previewReserve - 16.dp).coerceAtLeast(180.dp))
                val groupTop = (maxH - fullArt - artTitleGap - headerH - previewReserve).coerceAtLeast(0.dp) * 0.44f

                val curArtSize = lerp(fullArt, thumbSize, collapse)
                val curArtTop = lerp(groupTop, 4.dp, collapse)
                val curArtStart = lerp((maxW - fullArt) / 2f, 0.dp, collapse)
                val curArtCorner = lerp(14.dp, 8.dp, collapse)
                val liveScale = artScale + (1f - artScale) * collapse

                val curTitleTop = lerp(groupTop + fullArt + artTitleGap, 0.dp, collapse)
                val curTitleStart = lerp(0.dp, thumbSize + 12.dp, collapse)

                // Single-line live lyrics strip on Main Player (matches "Lining up the lyrics" in reference)
                if (collapse < 0.35f) {
                    val activeSrc = state.lyricsSources.getOrNull(state.selectedLyricIndex)
                    val activeLines = activeSrc?.lines.orEmpty()
                    val effMs = (state.positionMs + state.lyricsOffsetMs).coerceAtLeast(0L)
                    val previewLine = remember(activeLines, effMs, state.lyricsLoading) {
                        when {
                            state.lyricsLoading -> "Lining up the lyrics"
                            activeLines.isNotEmpty() -> {
                                activeLines.lastOrNull { effMs >= it.startMs }?.text
                                    ?: activeLines.firstOrNull()?.text.orEmpty()
                            }
                            else -> ""
                        }
                    }
                    if (previewLine.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .graphicsLayer { alpha = (1f - collapse * 3f).coerceIn(0f, 1f) }
                                .springClickable(pressedScale = 0.985f, onClick = onToggleLyrics)
                        ) {
                            Text(
                                text = previewLine,
                                color = Color.White.copy(alpha = 0.70f),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Middle panel content (Lyrics OR InlineQueue) sits cleanly below the 58dp header
                if (collapse > 0.02f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = headerH + 6.dp)
                            .graphicsLayer { alpha = ((collapse - 0.18f) / 0.82f).coerceIn(0f, 1f) }
                    ) {
                        when {
                            queueOpen -> BitChordInlineQueue(
                                state = state,
                                onPlayIndex = onPlayQueueIndex,
                                onClear = onClearQueue,
                                onToggleShuffle = onToggleShuffle,
                                onCycleRepeat = onCycleRepeat,
                                onToggleAutoplay = onToggleAutoplay
                            )
                            lyricsOpen -> BitChordLyricsPanel(
                                state = state,
                                onSeek = onSeek,
                                onSelectSource = onSelectLyricSource,
                                onAdjustOffset = onAdjustLyricsOffset
                            )
                        }
                    }
                }

                // Single continuous Sleeve (Expanded centerpiece <-> 54dp top-left header thumb)
                AsyncImage(
                    model = track.coverUrl,
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .offset(x = curArtStart, y = curArtTop)
                        .size(curArtSize)
                        .graphicsLayer {
                            scaleX = liveScale
                            scaleY = liveScale
                        }
                        .shadow((24.dp * (1f - collapse)).coerceAtLeast(2.dp), RoundedCornerShape(curArtCorner), ambientColor = Color.Black, spotColor = Color.Black)
                        .clip(RoundedCornerShape(curArtCorner))
                        .background(AxioColors.SurfaceHigh)
                        .clickable(enabled = panelOpen) { onClosePanels() }
                )

                // Title + Artist + BitChord CircleGlyph Star & More
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .offset(x = curTitleStart, y = curTitleTop)
                        .width(maxW - curTitleStart)
                        .height(headerH)
                ) {
                    AnimatedContent(
                        targetState = track,
                        transitionSpec = {
                            (fadeIn(tween(240, easing = AxioMotion.EaseOut)) +
                                slideInHorizontally(tween(260, easing = AxioMotion.EaseOut)) { it / 6 })
                                .togetherWith(
                                    fadeOut(tween(140)) +
                                        slideOutHorizontally(tween(200, easing = AxioMotion.EaseIn)) { -it / 6 }
                                )
                        },
                        label = "bcTitleInfo",
                        modifier = Modifier.weight(1f).clickable(enabled = panelOpen) { onClosePanels() }
                    ) { cur ->
                        val titleSp = lerp(22f, 16f, collapse).sp
                        val artistSp = lerp(18f, 14f, collapse).sp
                        Column {
                            Text(cur.title, color = Color.White, fontSize = titleSp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(cur.artist, color = BC_THIN_WHITE, fontSize = artistSp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .springClickable(pressedScale = 0.86f) { onToggleLike(track) }
                    ) {
                        Icon(
                            if (isLiked) AxioIcons.StarFilled else AxioIcons.StarOutline,
                            contentDescription = "Favorite",
                            tint = if (isLiked) Color.White else BC_THIN_WHITE,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .springClickable(pressedScale = 0.86f) { onOpenMore(track) }
                    ) {
                        Icon(
                            AxioIcons.More,
                            contentDescription = "More",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // 3. Persistent BitChord Scrubber + Transport + Action Row
            ThinSlider(
                value = progress,
                onSeek = { f -> onSeek((f * state.durationMs).toLong()) },
                restHeight = 5.dp,
                activeHeight = 10.dp
            )
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp)
            ) {
                Text(formatTime(state.positionMs), color = Color.White.copy(alpha = 0.56f), fontSize = 11.5.sp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val qualityLabel = when {
                        track.isOffline -> "Offline Audio"
                        state.streamBitrateKbps >= 140 -> "High quality"
                        state.streamBitrateKbps > 0 -> "${state.streamBitrateKbps} kbps AAC"
                        else -> "High quality"
                    }
                    Icon(AxioIcons.Headphones, contentDescription = null, tint = Color(0xFF9EC2FF), modifier = Modifier.size(13.dp))
                    Text(qualityLabel, color = Color(0xFF9EC2FF).copy(alpha = 0.90f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                Text("-${formatTime((state.durationMs - state.positionMs).coerceAtLeast(0L))}", color = Color.White.copy(alpha = 0.56f), fontSize = 11.5.sp)
            }

            // BitChord TransportRow: symmetrical spacing, dimmed Prev when at start of queue
            val canGoPrev = state.queueIndex > 0 || state.positionMs > 3000L
            Row(
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            ) {
                AxioSkipButton(
                    previous = true,
                    tint = Color.White.copy(alpha = if (canGoPrev) 1f else 0.42f),
                    iconSize = 44.dp,
                    buttonSize = 60.dp,
                    onClick = onPrev
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(86.dp)
                        .springClickable(pressedScale = 0.88f, onClick = onPlayPause)
                ) {
                    if (state.isBuffering) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
                    } else {
                        AxioPlayPauseGlyph(isPlaying = state.isPlaying, tint = Color.White, size = 66.dp)
                    }
                }
                AxioSkipButton(previous = false, tint = Color.White, iconSize = 44.dp, buttonSize = 60.dp, onClick = onNext)
            }

            Spacer(Modifier.height(4.dp))

            // BitChord Bottom PlayerActionRow: LyricsQuote | Frosted Shuffle+Repeat Capsule | Queue w/ corner badges
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                BottomTileGlyph(
                    icon = AxioIcons.Lyrics,
                    contentDescription = "Lyrics",
                    highlighted = lyricsOpen,
                    onClick = onToggleLyrics
                )

                // Center BitChord frosted capsule (Shuffle + Repeat modes)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(
                            1.dp,
                            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.14f))),
                            CircleShape
                        )
                        .padding(horizontal = 6.dp)
                ) {
                    val shTint by animateColorAsState(if (state.shuffle) Color.White else BC_THIN_WHITE, tween(180), label = "pillSh")
                    val rpTint by animateColorAsState(if (state.repeatMode != RepeatMode.OFF) Color.White else BC_THIN_WHITE, tween(180), label = "pillRp")
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(48.dp)
                            .height(30.dp)
                            .clip(CircleShape)
                            .background(if (state.shuffle) Color.White.copy(alpha = 0.22f) else Color.Transparent)
                            .springClickable(pressedScale = 0.88f, onClick = onToggleShuffle)
                    ) {
                        Icon(AxioIcons.Shuffle, contentDescription = "Shuffle", tint = shTint, modifier = Modifier.size(19.dp))
                    }
                    Box(Modifier.width(1.dp).height(16.dp).background(Color.White.copy(alpha = 0.18f)))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(48.dp)
                            .height(30.dp)
                            .clip(CircleShape)
                            .background(if (state.repeatMode != RepeatMode.OFF) Color.White.copy(alpha = 0.22f) else Color.Transparent)
                            .springClickable(pressedScale = 0.88f, onClick = onCycleRepeat)
                    ) {
                        Icon(
                            if (state.repeatMode == RepeatMode.ONE) AxioIcons.RepeatOne else AxioIcons.Repeat,
                            contentDescription = "Repeat",
                            tint = rpTint,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                // Queue glyph with BitChord's upper-right Shuffle/Repeat badge + bottom-right Infinity Autoplay badge
                Box(modifier = Modifier.size(44.dp)) {
                    BottomTileGlyph(
                        icon = AxioIcons.Queue,
                        contentDescription = "Queue",
                        highlighted = queueOpen,
                        onClick = onToggleQueue
                    )
                    if (!queueOpen) {
                        val badgeIcon = when {
                            state.repeatMode == RepeatMode.ONE -> AxioIcons.RepeatOne
                            state.shuffle -> AxioIcons.Shuffle
                            state.repeatMode == RepeatMode.ALL -> AxioIcons.Repeat
                            else -> null
                        }
                        if (badgeIcon != null) {
                            Icon(
                                badgeIcon,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(12.dp)
                            )
                        }
                        if (state.settings.autoplay) {
                            Icon(
                                AxioIcons.Infinity,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).size(12.dp)
                            )
                        }
                    }
                }
            }
            Text(
                text = "AxioTune • ${Build.MODEL}",
                color = Color.White.copy(alpha = 0.46f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp)
            )
        }
    }
}

/** BitChord BottomGlyph: 44dp hit target, 35dp active rounded tile (7dp corners) at 0.62 alpha. */
@Composable
private fun BottomTileGlyph(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val tileColor by animateColorAsState(if (highlighted) Color.White.copy(alpha = 0.62f) else Color.Transparent, tween(200), label = "btCol")
    val iconTint by animateColorAsState(if (highlighted) Color.Black.copy(alpha = 0.92f) else BC_THIN_WHITE, tween(200), label = "btTint")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .springClickable(pressedScale = 0.86f, onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(35.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(tileColor)
        ) {
            Icon(icon, contentDescription = contentDescription, tint = iconTint, modifier = Modifier.size(25.dp))
        }
    }
}

/**
 * Exact BitChord Inline Queue (PlayerQueue.kt + QueuePlaybackControls):
 * - 3 translucent capsules: Shuffle | Repeat | Autoplay (∞)
 * - "Continue Playing" / "Up Next" heading + Clear
 * - fadingEdges list of upcoming tracks
 */
@Composable
private fun BitChordInlineQueue(
    state: PlayerUiState,
    onPlayIndex: (Int) -> Unit,
    onClear: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit
) {
    val upNext = state.queue.mapIndexed { idx, t -> idx to t }
        .filter { (idx, _) -> if (state.queueIndex >= 0) idx > state.queueIndex else true }

    Column(modifier = Modifier.fillMaxSize()) {
        // QueuePlaybackControls: 3 equal-width 36dp capsules (BitChord exact)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        ) {
            QueueModePill(AxioIcons.Shuffle, "Shuffle", state.shuffle, onToggleShuffle, Modifier.weight(1f))
            QueueModePill(
                if (state.repeatMode == RepeatMode.ONE) AxioIcons.RepeatOne else AxioIcons.Repeat,
                "Repeat",
                state.repeatMode != RepeatMode.OFF,
                onCycleRepeat,
                Modifier.weight(1f)
            )
            QueueModePill(AxioIcons.Infinity, "Autoplay", state.settings.autoplay, onToggleAutoplay, Modifier.weight(1f))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp)
        ) {
            Text(
                text = if (upNext.isNotEmpty()) "Continue Playing (${upNext.size})" else "Up Next",
                color = Color.White,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (upNext.isNotEmpty()) {
                Text(
                    "Clear",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.springClickable(pressedScale = 0.9f, onClick = onClear).padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }

        if (upNext.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Queue is empty", color = Color.White.copy(alpha = 0.55f), fontSize = 15.sp)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val fade = 26.dp.toPx()
                        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, fade), blendMode = BlendMode.DstIn)
                        drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - fade, size.height), blendMode = BlendMode.DstIn)
                    }
            ) {
                itemsIndexed(upNext, key = { _, p -> "bq_${p.first}_${p.second.id}" }) { _, (idx, tr) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .springClickable(pressedScale = 0.985f) { onPlayIndex(idx) }
                            .padding(horizontal = 4.dp)
                    ) {
                        AsyncImage(
                            model = tr.coverUrl,
                            contentDescription = tr.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)).background(AxioColors.SurfaceHigh)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr.title, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(tr.artist, color = Color.White.copy(alpha = 0.62f), fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(AxioIcons.DragHandle, contentDescription = null, tint = Color.White.copy(alpha = 0.38f), modifier = Modifier.size(18.dp))
                    }
                }
            }
            Text(
                text = "AxioTune • ${Build.MODEL}",
                color = Color.White.copy(alpha = 0.46f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp)
            )
        }
    }
}

@Composable
private fun QueueModePill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fill by animateColorAsState(Color.White.copy(alpha = if (active) 0.76f else 0.14f), tween(200), label = "qFill")
    val ink by animateColorAsState(if (active) Color.Black.copy(alpha = 0.9f) else Color.White, tween(200), label = "qInk")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.height(44.dp).springClickable(pressedScale = 0.94f, onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth().height(36.dp).clip(CircleShape).background(fill)
        ) {
            Icon(icon, contentDescription = label, tint = ink, modifier = Modifier.size(22.dp))
        }
    }
}

/**
 * BitChord Synced Lyrics Panel + AxioTune multi-provider selector & timing offset.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BitChordLyricsPanel(
    state: PlayerUiState,
    onSeek: (Long) -> Unit,
    onSelectSource: (Int) -> Unit,
    onAdjustOffset: (Long) -> Unit
) {
    var optionsOpen by remember { mutableStateOf(false) }
    val source = state.lyricsSources.getOrNull(state.selectedLyricIndex)
    val lines = source?.lines.orEmpty()
    val effectiveMs = (state.positionMs + state.lyricsOffsetMs).coerceAtLeast(0L)
    val activeIdx = remember(lines, effectiveMs) {
        if (lines.isEmpty()) -1 else lines.indexOfLast { effectiveMs >= it.startMs }
    }
    val listState = rememberLazyListState()
    val falloffAlpha = floatArrayOf(1f, 0.42f, 0.36f, 0.30f, 0.24f)
    val falloffBlurDp = floatArrayOf(0f, 0.8f, 1.8f, 2.8f, 3.8f)

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0 && lines.isNotEmpty()) {
            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.lyricsLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                    }
                    lines.isNotEmpty() -> {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(top = 24.dp, bottom = 58.dp),
                            verticalArrangement = Arrangement.spacedBy(26.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(enabled = optionsOpen) { optionsOpen = false }
                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                .drawWithContent {
                                    drawContent()
                                    val fade = 42.dp.toPx()
                                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, fade), blendMode = BlendMode.DstIn)
                                    drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - fade, size.height), blendMode = BlendMode.DstIn)
                                }
                        ) {
                            itemsIndexed(lines, key = { i, l -> "bcl_${i}_${l.startMs}" }) { idx, line ->
                                val step = if (activeIdx < 0) 2 else abs(idx - activeIdx)
                                val isActive = idx == activeIdx
                                val targetAlpha = falloffAlpha[step.coerceAtMost(falloffAlpha.lastIndex)]
                                val targetBlur = if (state.settings.reduceMotion) 0.dp else falloffBlurDp[step.coerceAtMost(falloffBlurDp.lastIndex)].dp
                                BitChordLyricRow(
                                    line = line,
                                    isActive = isActive,
                                    isPassed = activeIdx >= 0 && idx < activeIdx,
                                    targetAlpha = targetAlpha,
                                    blurDp = targetBlur,
                                    currentMs = effectiveMs,
                                    fontSizeSp = state.settings.lyricsFontSize,
                                    enableGlow = state.settings.showLyricsGlow,
                                    onTap = { onSeek((line.startMs - state.lyricsOffsetMs).coerceAtLeast(0L)) }
                                )
                            }
                        }
                    }
                    source != null && source.plainText.isNotBlank() -> {
                        LazyColumn(contentPadding = PaddingValues(top = 22.dp, bottom = 36.dp), modifier = Modifier.fillMaxSize()) {
                            item {
                                Text(source.plainText, color = Color.White.copy(alpha = 0.9f), fontSize = 24.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No lyrics found for this track", color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp)
                    }
                }

                // Symmetrical frosted glass circles at bottom-left (Provider) & bottom-right (Timing)
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                            .springClickable(pressedScale = 0.88f) { optionsOpen = !optionsOpen }
                    ) {
                        Icon(AxioIcons.Globe, contentDescription = "Lyrics provider", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                            .springClickable(pressedScale = 0.88f) { optionsOpen = !optionsOpen }
                    ) {
                        Icon(AxioIcons.Sliders, contentDescription = "Timing offset", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Clean BitChord-exact provider attribution footer above the scrubber (never overlaps lyrics)
            if (source != null || state.lyricsSources.isNotEmpty()) {
                val srcLabel = source?.name?.substringBefore("•")?.trim()?.ifBlank { "lrc.red" } ?: "lrc.red"
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 8.dp)
                ) {
                    Text(
                        text = "Lyrics by $srcLabel",
                        color = Color.White.copy(alpha = 0.56f),
                        fontSize = 13.5.sp,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .springClickable(pressedScale = 0.95f) { optionsOpen = !optionsOpen }
                            .padding(vertical = 2.dp)
                    )
                    if (state.lyricsOffsetMs != 0L) {
                        Spacer(Modifier.width(8.dp))
                        val sec = state.lyricsOffsetMs / 1000.0
                        Text(
                            text = (if (sec > 0) "+" else "") + "%.1fs".format(sec),
                            color = Color.White.copy(alpha = 0.45f),
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = optionsOpen,
            enter = fadeIn(tween(160)) + scaleIn(tween(200), initialScale = 0.88f, transformOrigin = TransformOrigin(0f, 1f)),
            exit = fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.92f, transformOrigin = TransformOrigin(0f, 1f)),
            modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 36.dp)
        ) {
            Column(
                modifier = Modifier
                    .width(250.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xEB18181C))
                    .border(0.5.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(18.dp))
                    .padding(12.dp)
            ) {
                Text("TIMING OFFSET", color = Color.White.copy(alpha = 0.5f), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    listOf(-500L to "-0.5", -100L to "-0.1").forEach { (d, t) ->
                        Box(Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.12f)).clickable { onAdjustOffset(d) }.padding(horizontal = 8.dp, vertical = 5.dp)) {
                            Text(t, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    val sec = state.lyricsOffsetMs / 1000.0
                    Text((if (sec > 0) "+" else "") + "%.1fs".format(sec), color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onAdjustOffset(0L) })
                    listOf(100L to "+0.1", 500L to "+0.5").forEach { (d, t) ->
                        Box(Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.12f)).clickable { onAdjustOffset(d) }.padding(horizontal = 8.dp, vertical = 5.dp)) {
                            Text(t, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (state.lyricsSources.isNotEmpty()) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.14f), thickness = 0.5.dp, modifier = Modifier.padding(vertical = 8.dp))
                    Text("AXIOTUNE PROVIDERS", color = Color.White.copy(alpha = 0.5f), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    state.lyricsSources.forEachIndexed { idx, src ->
                        val active = idx == state.selectedLyricIndex
                        val tag = when (src.type) { "word_synced" -> "Word"; "plain_text" -> "Plain"; else -> "Line" }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(if (active) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { onSelectSource(idx); optionsOpen = false }
                                .padding(horizontal = 8.dp, vertical = 7.dp)
                        ) {
                            Text(src.name, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(tag, color = Color.White.copy(alpha = 0.65f), fontSize = 10.5.sp)
                        }
                    }
                }
            }
            Text(
                text = "AxioTune • ${Build.MODEL}",
                color = Color.White.copy(alpha = 0.46f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp)
            )
        }
    }
}

/**
 * Exact BitChord SweptLyricLine:
 * - Dim base text + smooth feathered horizontal karaoke wipe across each visual line
 * - Soft glow strictly isolated to held words (>= 480ms) while being sung
 * - Progressive blur & alpha falloff on inactive lines
 */
@Composable
private fun BitChordLyricRow(
    line: LyricLine,
    isActive: Boolean,
    isPassed: Boolean,
    targetAlpha: Float,
    blurDp: androidx.compose.ui.unit.Dp,
    currentMs: Long,
    fontSizeSp: Float,
    enableGlow: Boolean,
    onTap: () -> Unit
) {
    val lineAlpha by animateFloatAsState(targetAlpha, tween(280, easing = AxioMotion.EaseOut), label = "lAlpha")
    val lineScale by animateFloatAsState(if (isActive) 1f else 0.98f, tween(280, easing = AxioMotion.EaseOut), label = "lScale")
    val textStyle = remember(fontSizeSp) {
        TextStyle(
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp + 6f).sp,
            fontWeight = FontWeight.Bold
        )
    }

    val rowMod = Modifier
        .fillMaxWidth()
        .graphicsLayer {
            alpha = lineAlpha
            scaleX = lineScale
            scaleY = lineScale
            transformOrigin = TransformOrigin(0f, 0.5f)
        }
        .let { if (blurDp > 0.dp) it.blur(blurDp) else it }
        .clickable(onClick = onTap)

    if (line.isInstrumental) {
        Icon(
            AxioIcons.Instrumental,
            contentDescription = "Instrumental",
            tint = Color.White.copy(alpha = lineAlpha),
            modifier = Modifier.size(26.dp).clickable(onClick = onTap)
        )
        return
    }

    if (!isActive || line.words.isEmpty()) {
        Text(
            text = line.text,
            color = if (isActive) Color.White else Color.White.copy(alpha = if (isPassed) 0.90f else 0.85f),
            style = textStyle,
            modifier = rowMod
        )
        return
    }

    var layout by remember(line.text) { mutableStateOf<TextLayoutResult?>(null) }
    val wordSpans = remember(line.text, line.words) { computeWordSpans(line.text, line.words) }
    val revealedChars = remember(line, wordSpans, currentMs) {
        computeRevealedChars(line, wordSpans, currentMs)
    }
    val heldSpan = remember(line, wordSpans, currentMs, enableGlow) {
        if (!enableGlow) null
        else {
            val idx = line.words.indexOfFirst { w ->
                (w.endMs - w.startMs) >= 480L && currentMs in w.startMs..w.endMs
            }
            if (idx >= 0 && idx < wordSpans.size) {
                val w = line.words[idx]
                val p = ((currentMs - w.startMs).toFloat() / (w.endMs - w.startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
                val strength = (1f - abs(p * 2f - 1f)).coerceIn(0f, 1f) * 0.62f
                Triple(wordSpans[idx], strength, idx)
            } else null
        }
    }

    Box(modifier = rowMod) {
        // 1. Dim base line
        Text(
            text = line.text,
            color = Color.White.copy(alpha = 0.36f),
            style = textStyle,
            onTextLayout = { layout = it }
        )

        // 2. Held-word soft glow layer (strictly clipped to the single held word)
        if (heldSpan != null && heldSpan.second > 0.02f) {
            val span = heldSpan.first
            Text(
                text = line.text,
                color = Color.White,
                style = textStyle,
                modifier = Modifier
                    .graphicsLayer { alpha = heldSpan.second }
                    .blur(11.dp, BlurredEdgeTreatment.Unbounded)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        val l = layout ?: return@drawWithContent
                        val len = l.layoutInput.text.length
                        if (len == 0) return@drawWithContent
                        val s = span.first.coerceIn(0, len)
                        val e = (span.last + 1).coerceIn(s, len)
                        if (s >= e) return@drawWithContent
                        for (vl in 0 until l.lineCount) {
                            val ls = l.getLineStart(vl)
                            val le = l.getLineEnd(vl, visibleEnd = true)
                            val cs = maxOf(s, ls)
                            val ce = minOf(e, le)
                            if (cs < ce) {
                                val x1 = if (cs <= ls) l.getLineLeft(vl) else l.getHorizontalPosition(cs, true)
                                val x2 = if (ce >= le) l.getLineRight(vl) else l.getHorizontalPosition(ce, true)
                                val pad = 8.dp.toPx()
                                clipRect(
                                    left = minOf(x1, x2) - pad,
                                    top = l.getLineTop(vl) - pad,
                                    right = maxOf(x1, x2) + pad,
                                    bottom = l.getLineBottom(vl) + pad
                                ) {
                                    this@drawWithContent.drawContent()
                                }
                            }
                        }
                    }
            )
        }

        // 3. Bright swept white layer with BitChord 22dp feathered DstIn leading edge
        Text(
            text = line.text,
            color = Color.White,
            style = textStyle,
            modifier = Modifier
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    val l = layout ?: return@drawWithContent
                    val len = l.layoutInput.text.length
                    if (len == 0 || revealedChars <= 0f) return@drawWithContent
                    if (revealedChars >= len) {
                        drawContent()
                        return@drawWithContent
                    }
                    val firstOffset = l.getLineStart(0).coerceIn(0, len - 1)
                    val rtl = l.getParagraphDirection(firstOffset) == ResolvedTextDirection.Rtl
                    val featherMax = 22.dp.toPx()

                    for (vl in 0 until l.lineCount) {
                        val ls = l.getLineStart(vl)
                        val leVis = l.getLineEnd(vl, visibleEnd = true)
                        val leAll = l.getLineEnd(vl, visibleEnd = false)
                        if (revealedChars <= ls) break

                        val cut = revealedChars < leAll
                        val lineLeft = l.getLineLeft(vl)
                        val lineRight = l.getLineRight(vl)
                        val cutX = if (cut) {
                            val idx = revealedChars.toInt().coerceIn(ls, leVis)
                            val frac = (revealedChars - idx).coerceIn(0f, 1f)
                            val x0 = if (idx <= ls) (if (rtl) lineRight else lineLeft) else l.getHorizontalPosition(idx, true)
                            val x1 = if (idx + 1 >= leVis) (if (rtl) lineLeft else lineRight) else l.getHorizontalPosition(idx + 1, true)
                            (x0 + (x1 - x0) * frac).coerceIn(lineLeft, lineRight)
                        } else {
                            if (rtl) lineLeft else lineRight
                        }

                        val feather = if (cut) {
                            minOf(featherMax, if (rtl) lineRight - cutX else cutX - lineLeft)
                        } else 0f
                        val lead = if (rtl) (cutX - feather).coerceAtLeast(lineLeft) else (cutX + feather).coerceAtMost(lineRight)
                        val clipL = if (rtl) lead else lineLeft
                        val clipR = if (rtl) lineRight else lead
                        if (clipL >= clipR) continue

                        val top = l.getLineTop(vl)
                        val bottom = l.getLineBottom(vl)
                        clipRect(left = clipL, top = top, right = clipR, bottom = bottom) {
                            this@drawWithContent.drawContent()
                            if (feather > 1f) {
                                val grad = if (rtl) {
                                    Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = lead, endX = cutX)
                                } else {
                                    Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = cutX, endX = lead)
                                }
                                drawRect(
                                    brush = grad,
                                    topLeft = Offset(if (rtl) lead else cutX, top),
                                    size = androidx.compose.ui.geometry.Size(feather, bottom - top),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                        }
                    }
                }
        )
    }
}

private fun computeWordSpans(text: String, words: List<com.axiotune.app.model.LyricWord>): List<IntRange> {
    val spans = ArrayList<IntRange>(words.size)
    var cursor = 0
    for (w in words) {
        val clean = w.text.trim()
        if (clean.isEmpty()) {
            spans.add(cursor until cursor)
            continue
        }
        val idx = text.indexOf(clean, startIndex = cursor, ignoreCase = true)
        if (idx >= 0) {
            spans.add(idx until (idx + clean.length))
            cursor = idx + clean.length
        } else {
            val end = (cursor + clean.length).coerceAtMost(text.length)
            spans.add(cursor until end)
            cursor = end
        }
    }
    return spans
}

private fun computeRevealedChars(line: LyricLine, spans: List<IntRange>, currentMs: Long): Float {
    val len = line.text.length
    if (len == 0) return 0f
    if (currentMs <= line.startMs) return 0f
    if (currentMs >= line.endMs) return len.toFloat()
    for (i in line.words.indices) {
        val w = line.words[i]
        val span = spans.getOrNull(i) ?: continue
        if (currentMs < w.startMs) {
            return span.first.toFloat()
        }
        if (currentMs <= w.endMs) {
            val dur = (w.endMs - w.startMs).coerceAtLeast(1L)
            val frac = ((currentMs - w.startMs).toFloat() / dur).coerceIn(0f, 1f)
            return span.first + frac * (span.last + 1 - span.first)
        }
    }
    return len.toFloat()
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
