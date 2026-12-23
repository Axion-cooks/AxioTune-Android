package com.axiotune.app.ui.screens.players

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.axiotune.app.model.LyricLine
import com.axiotune.app.model.LyricWord
import com.axiotune.app.model.RepeatMode
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.AxioPlayPauseGlyph
import com.axiotune.app.ui.components.AxioSkipButton
import com.axiotune.app.ui.components.BitChordAmbientBackdrop
import com.axiotune.app.ui.components.LocalPlayerDock
import com.axiotune.app.ui.components.ThinSlider
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.theme.AxioColors
import com.axiotune.app.ui.theme.formatTime
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private const val BC_CHROME_ALPHA = 0.73f
private val BC_THIN_WHITE = Color.White.copy(alpha = BC_CHROME_ALPHA)
private val BROWSER_LYRICS_EASE = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val CINEMATIC_LINE_EASE = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
private val CINEMATIC_SCROLL_EASE = CubicBezierEasing(0.28f, 0.06f, 0.18f, 1f)

/**
 * BitChord Now Playing + Inline Queue + AxioTune Browser Synced Lyrics:
 * - Poster docks directly to/from MiniPlayerPill artwork coordinates via [openFraction]
 * - Fixed bottom-anchored controls stay in the exact same position across Main Player & Lyrics
 * - Zero lyrics preview strip cluttering Main Player
 * - Exact AxioTune Browser word-by-word liquid wipe + active focus centering + single right provider pill
 */
@Composable
fun BitChordPlayerScreen(
    track: Track,
    state: PlayerUiState,
    openFraction: Float = 1f,
    lyricsOpen: Boolean,
    queueOpen: Boolean,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onClosePanels: () -> Unit,
    onOpenDots: () -> Unit = {},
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
    val dock = LocalPlayerDock.current
    val density = LocalDensity.current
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
        targetValue = if (state.isPlaying) 1f else 0.96f,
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

    val backdropAlpha = ((openFraction - 0.06f) / 0.86f).coerceIn(0f, 1f)
    val chromeAlpha = ((openFraction - 0.40f) / 0.60f).coerceIn(0f, 1f)

    var stageOriginX by remember { mutableFloatStateOf(0f) }
    var stageOriginY by remember { mutableFloatStateOf(0f) }
    var measuredControlsPx by remember { mutableIntStateOf(0) }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Desktop Kawarp fluid blur shader (strictly Player page) + instant mesh underlayer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = backdropAlpha }
        ) {
            BitChordAmbientBackdrop(
                coverUrl = track.coverUrl,
                showFullBlur = panelOpen || !state.settings.ambientBlur,
                brightness = state.settings.backdropBrightness,
                isPlaying = state.isPlaying,
                activeOnScreen = openFraction > 0.04f,
                enableFluidShader = state.settings.ambientBlur && !state.settings.reduceMotion
            )
        }

        // 2. Full screen coordinate frame for smooth poster flight straight into MiniPlayer
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 6.dp)
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        val pos = coords.localToRoot(Offset.Zero)
                        stageOriginX = pos.x
                        stageOriginY = pos.y
                    }
                }
        ) {
            val maxW = maxWidth
            val totalH = maxHeight
            val baseControlsH = 224.dp
            val baseStageH = (totalH - baseControlsH - 6.dp).coerceAtLeast(220.dp)
            val controlsH = with(density) {
                if (measuredControlsPx > 0) measuredControlsPx.toDp() else baseControlsH
            }
            val stageH = (totalH - controlsH - 6.dp).coerceAtLeast(210.dp)

            val headerH = 54.dp
            val thumbSize = 50.dp
            val artTitleGap = 18.dp
            val fullArt = minOf(maxW, (baseStageH - headerH - artTitleGap - 18.dp).coerceAtLeast(180.dp))
            val unused = (baseStageH - fullArt - artTitleGap - headerH).coerceAtLeast(0.dp)
            // Raised poster higher toward top edge; pull ProgressBar near Song Name in Main Player
            val groupTop = unused * 0.22f
            val sliderToTransportExtra = (unused * 0.44f) * (1f - collapse)

            val openArtSize = lerp(fullArt, thumbSize, collapse)
            val openArtTop = lerp(groupTop, 2.dp, collapse)
            val openArtStart = lerp((maxW - fullArt) / 2f, 0.dp, collapse)
            val openArtCorner = lerp(14.dp, 8.dp, collapse)

            // Dock targets from live MiniPlayerPill thumbnail coordinates
            val miniRect = dock?.miniArtOnScreen()
            val miniStartDp = if (miniRect != null) with(density) { (miniRect.left - stageOriginX).toDp() } else 12.dp
            val miniTopDp = if (miniRect != null) with(density) { (miniRect.top - stageOriginY).toDp() } else (totalH - 60.dp)
            val miniSizeDp = if (miniRect != null) with(density) { miniRect.width.toDp() } else 44.dp
            val miniCornerDp = dock?.miniArtCorner() ?: 8.dp

            val dockedArtSize = lerp(miniSizeDp, openArtSize, openFraction)
            val dockedArtX = lerp(miniStartDp, openArtStart, openFraction)
            val dockedArtY = lerp(miniTopDp, openArtTop, openFraction)
            val dockedArtCorner = lerp(miniCornerDp, openArtCorner, openFraction)
            val liveScale = lerp(1f, artScale + (1f - artScale) * collapse, openFraction)

            val curTitleTop = lerp(groupTop + fullArt + artTitleGap, 0.dp, collapse)
            val curTitleStart = lerp(0.dp, thumbSize + 12.dp, collapse)

            // A. Expanded Inline Lyrics OR Queue (strictly sits between header and fixed controls)
            if (collapse > 0.02f && chromeAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .offset(y = headerH + 4.dp)
                        .fillMaxWidth()
                        .height((stageH - headerH - 6.dp).coerceAtLeast(100.dp))
                        .graphicsLayer { alpha = chromeAlpha * ((collapse - 0.16f) / 0.84f).coerceIn(0f, 1f) }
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
                        lyricsOpen -> AxioBrowserLyricsPanel(
                            state = state,
                            onSeek = onSeek,
                            onSelectSource = onSelectLyricSource,
                            onAdjustOffset = onAdjustLyricsOffset
                        )
                    }
                }
            }

            // B. Title + Artist + borderless Star & More
            if (chromeAlpha > 0.01f) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .offset(x = curTitleStart, y = curTitleTop)
                        .width(maxW - curTitleStart)
                        .height(headerH)
                        .graphicsLayer { alpha = chromeAlpha }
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
                        val titleSp = lerp(21f, 16.5f, collapse).sp
                        val artistSp = lerp(17f, 14f, collapse).sp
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
                            .size(44.dp)
                            .springClickable(pressedScale = 0.86f, onClick = onOpenDots)
                    ) {
                        Icon(
                            AxioIcons.DotsGrid,
                            contentDescription = "Dots Player",
                            tint = BC_THIN_WHITE,
                            modifier = Modifier.size(19.dp)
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

            // C. Fixed Bottom Controls (IDENTICAL Y-position in Main Player and Lyrics Page!)
            if (chromeAlpha > 0.01f) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .onSizeChanged { measuredControlsPx = it.height }
                        .graphicsLayer { alpha = chromeAlpha }
                ) {
                    ThinSlider(
                        value = progress,
                        onSeek = { f -> onSeek((f * state.durationMs).toLong()) },
                        restHeight = 5.dp,
                        activeHeight = 10.dp
                    )
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                    ) {
                        Text(formatTime(state.positionMs), color = Color.White.copy(alpha = 0.56f), fontSize = 11.5.sp)
                        Text("-${formatTime((state.durationMs - state.positionMs).coerceAtLeast(0L))}", color = Color.White.copy(alpha = 0.56f), fontSize = 11.5.sp)
                    }

                    Spacer(Modifier.height(18.dp + sliderToTransportExtra))

                    val canGoPrev = state.queueIndex > 0 || state.positionMs > 3000L
                    Row(
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AxioSkipButton(
                            previous = true,
                            tint = Color.White.copy(alpha = if (canGoPrev) 1f else 0.42f),
                            iconSize = 44.dp,
                            buttonSize = 58.dp,
                            onClick = onPrev
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(80.dp)
                                .springClickable(pressedScale = 0.88f, onClick = onPlayPause)
                        ) {
                            if (state.isBuffering) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
                            } else {
                                AxioPlayPauseGlyph(isPlaying = state.isPlaying, tint = Color.White, size = 64.dp)
                            }
                        }
                        AxioSkipButton(previous = false, tint = Color.White, iconSize = 44.dp, buttonSize = 58.dp, onClick = onNext)
                    }

                    Spacer(Modifier.height(20.dp))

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

                        // Center frosted Shuffle + Repeat pill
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
                    Spacer(Modifier.height(30.dp))
                }
            }

            // D. Continuous Artwork Sleeve (flies smoothly straight into MiniPlayerPill thumbnail on dismiss!)
            AsyncImage(
                model = track.coverUrl,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .offset(x = dockedArtX, y = dockedArtY)
                    .size(dockedArtSize)
                    .graphicsLayer {
                        scaleX = liveScale
                        scaleY = liveScale
                    }
                    .shadow(
                        (22.dp * (1f - collapse) * openFraction).coerceAtLeast(2.dp),
                        RoundedCornerShape(dockedArtCorner),
                        ambientColor = Color.Black,
                        spotColor = Color.Black
                    )
                    .clip(RoundedCornerShape(dockedArtCorner))
                    .background(AxioColors.SurfaceHigh)
                    .clickable(enabled = panelOpen && openFraction > 0.85f) { onClosePanels() }
            )
        }
    }
}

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
 * BetterLyrics (`braccato_unison`) Engine for BitChord Player:
 * - Active line centers smoothly in viewport (`alpha 1.0`, crisp `0dp` blur); passed lines dim (`0.33f`, soft `1.2dp` blur), upcoming (`0.56f`/`0.44f`)
 * - True per-word BetterLyrics physics: `1.6x` overlapping liquid sweep (`0.30f` -> `1.0f` white), per-word wobble (`+0.025em`/`1.014x`), vertical wave lift (`-0.045em` -> `-0.015em`)
 * - Held-word emphasis (`duration > 1500ms`): gentle `1.08x` scale swell + soft decaying white glow (regular words stay clean & unblurred)
 * - Parenthetical/background vocal words styled at `0.78em` Medium (`0.75x` dim)
 * - Single compact frosted pill on bottom-right (`lrc.red` style) handling API switching & timing offset
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AxioBrowserLyricsPanel(
    state: PlayerUiState,
    onSeek: (Long) -> Unit,
    onSelectSource: (Int) -> Unit,
    onAdjustOffset: (Long) -> Unit
) {
    var optionsOpen by remember { mutableStateOf(false) }
    val source = state.lyricsSources.getOrNull(state.selectedLyricIndex)
    val lines = source?.lines.orEmpty()
    val effectiveMs = (state.positionMs + state.lyricsOffsetMs).coerceAtLeast(0L)
    val latestMsState = rememberUpdatedState(effectiveMs)
    val activeIdx = remember(lines, effectiveMs) {
        if (lines.isEmpty()) -1 else lines.indexOfLast { effectiveMs >= it.startMs }
    }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val fontSizeSp = (state.settings.lyricsFontSize + 2f).coerceIn(25f, 34f)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewportPx = with(density) { maxHeight.toPx() }
        val targetTopPx = (viewportPx * 0.26f)
        val centerOffsetPx = -targetTopPx.toInt()

        LaunchedEffect(activeIdx) {
            if (activeIdx >= 0 && lines.isNotEmpty()) {
                val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIdx }
                if (visible != null) {
                    val delta = visible.offset - targetTopPx
                    if (abs(delta) > 2f) {
                        listState.animateScrollBy(
                            value = delta,
                            animationSpec = tween(
                                durationMillis = if (state.settings.reduceMotion) 0 else 760,
                                easing = CINEMATIC_SCROLL_EASE
                            )
                        )
                    }
                } else {
                    listState.animateScrollToItem(activeIdx, scrollOffset = centerOffsetPx)
                }
            }
        }

        when {
            state.lyricsLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
            }
            lines.isNotEmpty() -> {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = 52.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(enabled = optionsOpen) { optionsOpen = false }
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val topFade = 52.dp.toPx()
                            val botFade = 68.dp.toPx()
                            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, topFade), blendMode = BlendMode.DstIn)
                            drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - botFade, size.height), blendMode = BlendMode.DstIn)
                        }
                ) {
                    itemsIndexed(lines, key = { i, l -> "axl_${i}_${l.startMs}" }) { idx, line ->
                        val step = if (activeIdx < 0) 2 else abs(idx - activeIdx)
                        val isActive = idx == activeIdx
                        val isPassed = activeIdx >= 0 && idx < activeIdx
                        val isSettling = !isActive && isPassed && (effectiveMs - line.endMs) in 0L..900L
                        // Desktop Braccato `cinematic` hierarchy (braccato_unison_bundle.js L388-401)
                        val targetAlpha = when {
                            isActive -> 1f
                            isPassed -> 0.26f
                            step <= 2 -> 0.48f
                            else -> 0.40f
                        }
                        val targetBlur = when {
                            state.settings.reduceMotion || isActive -> 0.dp
                            isPassed -> 2.4.dp
                            else -> 1.1.dp
                        }
                        BetterLyricsLineRow(
                            line = line,
                            isActive = isActive,
                            isPassed = isPassed,
                            isSettling = isSettling,
                            targetAlpha = targetAlpha,
                            blurDp = targetBlur,
                            nowMsProvider = { latestMsState.value },
                            fontSizeSp = fontSizeSp,
                            reduceMotion = state.settings.reduceMotion,
                            enableGlow = state.settings.showLyricsGlow,
                            onTap = { onSeek((line.startMs - state.lyricsOffsetMs).coerceAtLeast(0L)) }
                        )
                    }
                }
            }
            source != null && source.plainText.isNotBlank() -> {
                LazyColumn(contentPadding = PaddingValues(top = 28.dp, bottom = 72.dp), modifier = Modifier.fillMaxSize()) {
                    item {
                        Text(source.plainText, color = Color.White.copy(alpha = 0.9f), fontSize = 24.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No lyrics found for this track", color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp)
            }
        }

        // Single clean bottom-right frosted pill (`lrc.red` style) handling API switching & timing offset
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 10.dp)
                .height(32.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.16f))
                .border(0.6.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                .springClickable(pressedScale = 0.92f) { optionsOpen = !optionsOpen }
                .padding(horizontal = 13.dp)
        ) {
            val pillText = source?.name?.substringBefore("•")?.trim()?.ifBlank { "lrc.red" } ?: "Options"
            Text(
                text = pillText,
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }

        AnimatedVisibility(
            visible = optionsOpen,
            enter = fadeIn(tween(160)) + scaleIn(tween(200), initialScale = 0.88f, transformOrigin = TransformOrigin(1f, 1f)),
            exit = fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.92f, transformOrigin = TransformOrigin(1f, 1f)),
            modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 48.dp)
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
        }
    }
}

private data class BetterLyricsToken(
    val word: LyricWord,
    val displayText: String,
    val spaceAfter: Boolean,
    val isBackground: Boolean
)

private fun buildBetterLyricsWordGroups(words: List<LyricWord>): List<List<BetterLyricsToken>> {
    if (words.isEmpty()) return emptyList()
    var parenDepth = 0
    val tokens = words.mapIndexed { idx, w ->
        val raw = w.text.trimEnd()
        val startsParen = raw.contains('(')
        val closesParen = raw.contains(')')
        val isBg = parenDepth > 0 || startsParen
        for (ch in raw) {
            if (ch == '(') parenDepth++
            else if (ch == ')' && parenDepth > 0) parenDepth--
        }
        val next = words.getOrNull(idx + 1)
        val needsSpace = idx < words.lastIndex && w.spaceAfter && !w.text.endsWith("-") && next?.text != "," && next?.text != "."
        BetterLyricsToken(
            word = w,
            displayText = raw,
            spaceAfter = needsSpace || (w.text.endsWith(" ") && idx < words.lastIndex),
            isBackground = isBg || (closesParen && parenDepth == 0 && startsParen)
        )
    }

    val groups = mutableListOf<List<BetterLyricsToken>>()
    var current = mutableListOf<BetterLyricsToken>()
    for (token in tokens) {
        if (token.displayText.isEmpty()) continue
        current.add(token)
        if (token.spaceAfter) {
            groups.add(current)
            current = mutableListOf()
        }
    }
    if (current.isNotEmpty()) groups.add(current)
    return groups
}

private fun blyricsEaseInOut(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return if (x < 0.5f) 2f * x * x else 1f - ((-2f * x + 2f) * (-2f * x + 2f)) / 2f
}

private fun blyricsEaseOut(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return 1f - (1f - x) * (1f - x) * (1f - x)
}

private fun isSimpleLatinWord(text: String): Boolean {
    if (text.length !in 2..22) return false
    for (i in text.indices) {
        val code = text[i].code
        if (code !in 0x20..0x024F) return false
    }
    return true
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BetterLyricsLineRow(
    line: LyricLine,
    isActive: Boolean,
    isPassed: Boolean,
    isSettling: Boolean,
    targetAlpha: Float,
    blurDp: androidx.compose.ui.unit.Dp,
    nowMsProvider: () -> Long,
    fontSizeSp: Float,
    reduceMotion: Boolean,
    enableGlow: Boolean,
    onTap: () -> Unit
) {
    val lineAlpha by animateFloatAsState(targetAlpha, tween(680, easing = CINEMATIC_LINE_EASE), label = "blAlpha")
    val lineScale by animateFloatAsState(if (isActive) 1f else if (isPassed) 0.95f else 0.955f, tween(720, easing = CINEMATIC_LINE_EASE), label = "blScale")
    val activeLift by animateDpAsState(if (isActive && !reduceMotion) (-2).dp else 0.dp, tween(720, easing = CINEMATIC_LINE_EASE), label = "blLift")

    val mainStyle = remember(fontSizeSp) {
        TextStyle(
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.24f).sp,
            letterSpacing = (-0.02f * fontSizeSp).sp,
            fontWeight = FontWeight.Bold
        )
    }
    val bgStyle = remember(fontSizeSp) {
        TextStyle(
            fontSize = (fontSizeSp * 0.78f).sp,
            lineHeight = (fontSizeSp * 0.98f).sp,
            letterSpacing = (-0.015f * fontSizeSp).sp,
            fontWeight = FontWeight.Medium
        )
    }

    val rowMod = Modifier
        .fillMaxWidth()
        .graphicsLayer {
            alpha = lineAlpha
            scaleX = lineScale
            scaleY = lineScale
            translationY = activeLift.toPx()
            transformOrigin = TransformOrigin(0f, 0.5f)
        }
        .let { if (blurDp > 0.dp) it.blur(blurDp) else it }
        .clickable(onClick = onTap)

    if (line.isInstrumental) {
        // BetterLyrics animated 3-dot wave instrumental indicator
        val instDur = (line.endMs - line.startMs).coerceAtLeast(1000L).toFloat()
        Canvas(
            modifier = rowMod
                .height(34.dp)
                .padding(vertical = 4.dp)
        ) {
            val nowMs = nowMsProvider()
            val p = ((nowMs - line.startMs).toFloat() / instDur).coerceIn(0f, 1f)
            val r = 5.5.dp.toPx()
            val stepX = 18.dp.toPx()
            val cy = size.height * 0.5f
            for (d in 0 until 3) {
                val threshold = d / 3f
                val fillDot = if (isActive) ((p - threshold) * 3f).coerceIn(0f, 1f) else if (isPassed) 1f else 0f
                val waveY = if (isActive && !reduceMotion) {
                    sin(((nowMs / 360.0) - d * 0.85)).toFloat() * 3.dp.toPx()
                } else 0f
                val cx = r + d * stepX
                drawCircle(
                    color = Color.White.copy(alpha = 0.28f + 0.72f * fillDot),
                    radius = r * (0.88f + 0.14f * fillDot),
                    center = Offset(cx, cy + waveY)
                )
            }
        }
        return
    }

    if (line.words.isEmpty()) {
        Text(
            text = line.text,
            color = Color.White,
            style = mainStyle,
            modifier = rowMod
        )
        return
    }

    val wordGroups = remember(line.words) { buildBetterLyricsWordGroups(line.words) }
    val wordSpaceDp = remember(fontSizeSp) { (fontSizeSp * 0.25f).dp }
    val rowLineGapDp = remember(fontSizeSp) { (fontSizeSp * 0.14f).dp }
    val animateWords = isActive || isSettling

    FlowRow(
        horizontalArrangement = Arrangement.Start,
        verticalArrangement = Arrangement.spacedBy(rowLineGapDp),
        modifier = rowMod
    ) {
        wordGroups.forEachIndexed { gIdx, group ->
            val hasTrailingSpace = gIdx < wordGroups.lastIndex && (group.lastOrNull()?.spaceAfter == true)
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = if (hasTrailingSpace) Modifier.padding(end = wordSpaceDp) else Modifier
            ) {
                group.forEach { token ->
                    BetterLyricsWord(
                        token = token,
                        lineEndMs = line.endMs,
                        animateWords = animateWords,
                        isActiveLine = isActive,
                        isPassedLine = isPassed,
                        nowMsProvider = nowMsProvider,
                        style = if (token.isBackground) bgStyle else mainStyle,
                        fontSizeSp = if (token.isBackground) fontSizeSp * 0.78f else fontSizeSp,
                        reduceMotion = reduceMotion,
                        enableGlow = enableGlow
                    )
                }
            }
        }
    }
}

@Composable
private fun BetterLyricsWord(
    token: BetterLyricsToken,
    lineEndMs: Long,
    animateWords: Boolean,
    isActiveLine: Boolean,
    isPassedLine: Boolean,
    nowMsProvider: () -> Long,
    style: TextStyle,
    fontSizeSp: Float,
    reduceMotion: Boolean,
    enableGlow: Boolean
) {
    val word = token.word
    val durMs = (word.endMs - word.startMs).coerceAtLeast(120L)
    val isLongWord = durMs > 1500L // Exact BetterLyrics Bo = 1500ms threshold
    val bgDim = if (token.isBackground) 0.76f else 1f

    if (!animateWords) {
        val staticAlpha = when {
            isPassedLine -> 1f * bgDim
            else -> 0.85f * bgDim
        }
        Text(
            text = token.displayText,
            color = Color.White.copy(alpha = staticAlpha),
            style = style
        )
        return
    }

    val wordMod = Modifier.graphicsLayer {
        if (reduceMotion) return@graphicsLayer
        val nowMs = nowMsProvider()
        val elapsed = (nowMs - word.startMs).toFloat()
        if (elapsed < 0f) return@graphicsLayer

        val emPx = fontSizeSp.sp.toPx()
        val durF = durMs.toFloat()

        // Vertical letter wave (Xl): 0 -> -0.045em (at 0.4) -> -0.015em settle
        val waveDur = maxOf(750f, durF)
        val wt = (elapsed / waveDur).coerceIn(0f, 1f)
        var ty = if (wt < 0.4f) {
            lerp(0f, -0.045f * emPx, blyricsEaseInOut(wt / 0.4f))
        } else {
            lerp(-0.045f * emPx, -0.015f * emPx, blyricsEaseOut((wt - 0.4f) / 0.6f))
        }
        if (!isActiveLine) {
            val settleOut = ((nowMs - lineEndMs).toFloat() / 500f).coerceIn(0f, 1f)
            ty = lerp(ty, 0f, blyricsEaseOut(settleOut))
        }

        // Word wobble (Yl): peak at 0.125 of 1000ms (+0.025em X, 1.014f scaleX), settle at 0.75
        val wobT = (elapsed / 1000f).coerceIn(0f, 1f)
        val (tx, wobbleSx) = when {
            wobT < 0.125f -> {
                val p = blyricsEaseInOut(wobT / 0.125f)
                lerp(0f, 0.025f * emPx, p) to lerp(1f, 1.014f, p)
            }
            wobT < 0.75f -> {
                val p = blyricsEaseOut((wobT - 0.125f) / 0.625f)
                lerp(0.025f * emPx, 0f, p) to lerp(1.014f, 1f, p)
            }
            else -> 0f to 1f
        }

        // Long-word emphasis scale (data-long-word): gentle 1.08x swell ONLY on words > 1500ms
        val longScale = if (isLongWord) {
            if (wt < 0.4f) lerp(1f, 1.08f, blyricsEaseInOut(wt / 0.4f))
            else lerp(1.08f, 1f, blyricsEaseOut((wt - 0.4f) / 0.6f))
        } else 1f

        translationX = tx
        translationY = ty
        scaleX = wobbleSx * longScale
        scaleY = longScale
        transformOrigin = TransformOrigin(0.5f, 0.65f)
    }

    var layout by remember(token.displayText) { mutableStateOf<TextLayoutResult?>(null) }
    val canLetterize = remember(token.displayText, reduceMotion) {
        !reduceMotion && isSimpleLatinWord(token.displayText)
    }

    Box(modifier = wordMod) {
        // 1. BetterLyrics inactive word base (transparent once letter wave overlay takes over)
        val hideWholeWordForLetters = canLetterize && layout != null
        Text(
            text = token.displayText,
            color = if (hideWholeWordForLetters) Color.Transparent else Color.White.copy(alpha = 0.30f * bgDim),
            style = style,
            onTextLayout = { layout = it }
        )

        // 2. Held-word soft white glow (data-long-word > 1500ms ONLY; normal words stay unblurred)
        if (enableGlow && isLongWord) {
            Text(
                text = token.displayText,
                color = Color.White,
                style = style,
                modifier = Modifier
                    .blur(10.dp, BlurredEdgeTreatment.Unbounded)
                    .graphicsLayer {
                        val nowMs = nowMsProvider()
                        val elapsed = (nowMs - word.startMs).toFloat()
                        if (elapsed < 0f) {
                            alpha = 0f
                            return@graphicsLayer
                        }
                        val glowDur = maxOf(durMs * 1.2f, 1200f)
                        val gt = (elapsed / glowDur).coerceIn(0f, 1f)
                        val peak = 0.72f * bgDim
                        val a = if (gt < 0.16f) {
                            lerp(0f, peak, blyricsEaseOut(gt / 0.16f))
                        } else {
                            lerp(peak, 0f, blyricsEaseOut((gt - 0.16f) / 0.84f))
                        }
                        alpha = if (!isActiveLine) a * 0.5f else a
                    }
            )
        }

        // 3A. Desktop BetterLyrics per-letter wave (`blyrics--letter` + `gi` stagger, exact kerning)
        val measured = layout
        if (hideWholeWordForLetters && measured != null) {
            val n = token.displayText.length
            for (ci in 0 until n) {
                val xPos = remember(measured, ci) {
                    measured.getHorizontalPosition(ci, true)
                }
                val charStr = remember(token.displayText, ci) { token.displayText[ci].toString() }
                Box(
                    modifier = Modifier
                        .offset { IntOffset(xPos.roundToInt(), 0) }
                        .graphicsLayer {
                            val nowMs = nowMsProvider()
                            val durF = durMs.toFloat()
                            val swipeLead = durF * 0.1f
                            val swipeDur = maxOf(durF * 1.6f, 180f)
                            val letterDelay = (swipeDur * (ci.toFloat() / n)) - swipeLead
                            val el = (nowMs - word.startMs).toFloat() - letterDelay
                            if (el >= 0f) {
                                val emPx = fontSizeSp.sp.toPx()
                                val waveDur = maxOf(750f, durF / n.coerceAtLeast(1) * 1.4f)
                                val wt = (el / waveDur).coerceIn(0f, 1f)
                                var ty = if (wt < 0.4f) {
                                    lerp(0f, -0.045f * emPx, blyricsEaseInOut(wt / 0.4f))
                                } else {
                                    lerp(-0.045f * emPx, -0.015f * emPx, blyricsEaseOut((wt - 0.4f) / 0.6f))
                                }
                                if (!isActiveLine) {
                                    val settleOut = ((nowMs - lineEndMs).toFloat() / 500f).coerceIn(0f, 1f)
                                    ty = lerp(ty, 0f, blyricsEaseOut(settleOut))
                                }
                                val ls = if (isLongWord) {
                                    if (wt < 0.4f) lerp(1f, 1.09f, blyricsEaseInOut(wt / 0.4f))
                                    else lerp(1.09f, 1f, blyricsEaseOut((wt - 0.4f) / 0.6f))
                                } else 1f
                                translationY = ty
                                scaleX = ls
                                scaleY = ls
                                transformOrigin = TransformOrigin(0.5f, 0.7f)
                            }
                        }
                ) {
                    Text(
                        text = charStr,
                        color = Color.White.copy(alpha = 0.30f * bgDim),
                        style = style
                    )
                    Text(
                        text = charStr,
                        color = Color.White.copy(alpha = bgDim),
                        style = style,
                        modifier = Modifier.graphicsLayer {
                            val nowMs = nowMsProvider()
                            val durF = durMs.toFloat()
                            val swipeLead = durF * 0.1f
                            val swipeDur = maxOf(durF * 1.6f, 180f)
                            val t = (((nowMs - word.startMs).toFloat() + swipeLead) / swipeDur).coerceIn(0f, 1f)
                            val sweepPos = lerp(-0.15f, 1.35f, t)
                            val letterStart = ci.toFloat() / n
                            val letterEnd = (ci + 1).toFloat() / n
                            val lit = ((sweepPos - letterStart) / (letterEnd - letterStart + 0.18f)).coerceIn(0f, 1f)
                            alpha = blyricsEaseOut(lit)
                        }
                    )
                }
            }
        } else {
            // 3B. Whole-word smooth BetterLyrics sweep (Indic / Arabic / CJK / ligatures)
            Text(
                text = token.displayText,
                color = Color.White.copy(alpha = bgDim),
                style = style,
                modifier = Modifier
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        val w = size.width
                        val h = size.height
                        if (w <= 0f || h <= 0f) return@drawWithContent
                        val nowMs = nowMsProvider()
                        val durF = durMs.toFloat()
                        val elapsed = (nowMs - word.startMs).toFloat()
                        val swipeLead = durF * 0.1f
                        val swipeDur = maxOf(durF * 1.6f, 180f)
                        val t = ((elapsed + swipeLead) / swipeDur).coerceIn(0f, 1f)
                        if (t <= 0f) return@drawWithContent

                        val solidX = lerp(-0.20f, 1.38f, t) * w
                        val fadeX = lerp(-0.10f, 1.60f, t) * w
                        if (fadeX <= 0f) return@drawWithContent
                        if (solidX >= w) {
                            drawContent()
                            return@drawWithContent
                        }

                        val clipRight = fadeX.coerceIn(1f, w)
                        clipRect(left = 0f, top = -4.dp.toPx(), right = clipRight, bottom = h + 4.dp.toPx()) {
                            this@drawWithContent.drawContent()
                            val maskStart = solidX.coerceAtLeast(0f)
                            val maskEnd = fadeX.coerceAtLeast(maskStart + 1f)
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(Color.Black, Color.Transparent),
                                    startX = maskStart,
                                    endX = maskEnd
                                ),
                                topLeft = Offset(maskStart, -4.dp.toPx()),
                                size = Size(clipRight - maskStart + 1f, h + 8.dp.toPx()),
                                blendMode = BlendMode.DstIn
                            )
                        }
                    }
            )
        }
    }
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
