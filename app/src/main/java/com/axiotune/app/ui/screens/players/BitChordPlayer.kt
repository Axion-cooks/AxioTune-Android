package com.axiotune.app.ui.screens.players

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.axiotune.app.ui.components.LivePosterSurface
import com.axiotune.app.ui.components.LocalPlayerDock
import com.axiotune.app.ui.components.ThinSlider
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.theme.AxioColors
import com.axiotune.app.ui.theme.AxioFontFamily
import com.axiotune.app.ui.theme.LyricsBoldFontFamily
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
    val haptics = LocalHapticFeedback.current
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

    val backdropAlpha = ((openFraction - 0.08f) / 0.84f).coerceIn(0f, 1f)
    val chromeAlpha = ((openFraction - 0.44f) / 0.48f).coerceIn(0f, 1f)

    var stageOriginX by remember { mutableFloatStateOf(0f) }
    var stageOriginY by remember { mutableFloatStateOf(0f) }
    var measuredControlsPx by remember { mutableIntStateOf(0) }

    // Lyrics mode: auto-hide bottom controls after 4s; any touch anywhere on screen wakes them immediately
    var lyricsControlsVisible by remember { mutableStateOf(true) }
    var lyricsTouchTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(lyricsOpen) {
        lyricsControlsVisible = true
        lyricsTouchTick++
    }
    LaunchedEffect(lyricsOpen, lyricsControlsVisible, lyricsTouchTick) {
        if (lyricsOpen && lyricsControlsVisible) {
            kotlinx.coroutines.delay(4000L)
            lyricsControlsVisible = false
        }
    }
    val lyricsControlsAlpha by animateFloatAsState(
        targetValue = if (!lyricsOpen || lyricsControlsVisible) 1f else 0f,
        animationSpec = tween(durationMillis = if (state.settings.reduceMotion) 0 else 360),
        label = "lyricsCtrlVis"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(lyricsOpen) {
                if (!lyricsOpen) return@pointerInput
                awaitPointerEventScope {
                    var wasPressed = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val anyPressed = event.changes.any { it.pressed }
                        if (anyPressed && !wasPressed) {
                            lyricsControlsVisible = true
                            lyricsTouchTick++
                        }
                        wasPressed = anyPressed
                    }
                }
            }
    ) {
        // 1. Desktop Kawarp fluid blur shader (strictly Player page) + instant mesh underlayer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = backdropAlpha }
        ) {
            BitChordAmbientBackdrop(
                coverUrl = track.coverUrl,
                showFullBlur = panelOpen,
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

            val headerH = 52.dp
            val thumbSize = 50.dp
            val artTitleGap = 10.dp
            // Reserve ~284dp for fixed controls; keep poster high & title/star/more pulled close underneath poster.
            val maxControlsH = 284.dp
            val baseStageH = (totalH - maxControlsH - 6.dp).coerceAtLeast(220.dp)
            val controlsH = with(density) {
                if (measuredControlsPx > 0) measuredControlsPx.toDp() else maxControlsH
            }
            val stageH = (totalH - controlsH - 6.dp).coerceAtLeast(210.dp)

            val fullArt = minOf(maxW, (baseStageH - headerH - artTitleGap - 14.dp).coerceAtLeast(180.dp))
            val unused = (baseStageH - fullArt - artTitleGap - headerH).coerceAtLeast(0.dp)
            val groupTop = (unused * 0.45f).coerceAtLeast(6.dp)

            val openArtSize = lerp(fullArt, thumbSize, collapse)
            val openArtTop = lerp(groupTop, 2.dp, collapse)
            val openArtStart = lerp((maxW - fullArt) / 2f, 0.dp, collapse)
            val openArtCorner = lerp(14.dp, 8.dp, collapse)

            // Dock targets from live MiniPlayerPill thumbnail coordinates (pure GPU flight, zero per-frame layout)
            val miniRect = dock?.miniArtOnScreen()
            val openArtSizePx = with(density) { openArtSize.toPx() }.coerceAtLeast(1f)
            val openArtXPx = with(density) { openArtStart.toPx() }
            val openArtYPx = with(density) { openArtTop.toPx() }
            val fullArtPx = with(density) { fullArt.toPx() }
            val groupTopPx = with(density) { groupTop.toPx() }
            val dockCollapse = (1f - openFraction).coerceIn(0f, 1f)
            val targetX = if (miniRect != null) miniRect.left - stageOriginX else with(density) { 12.dp.toPx() }
            val targetY = if (miniRect != null) miniRect.top - stageOriginY else with(density) { (totalH - 60.dp).toPx() }
            val targetSizeW = miniRect?.width ?: with(density) { 44.dp.toPx() }
            val targetSizeH = miniRect?.height ?: with(density) { 44.dp.toPx() }
            val miniCornerDp = dock?.miniArtCorner() ?: 8.dp
            val flightScaleX = lerp(1f, (targetSizeW / openArtSizePx).coerceIn(0.05f, 1f), dockCollapse)
            val flightScaleY = lerp(1f, (targetSizeH / openArtSizePx).coerceIn(0.05f, 1f), dockCollapse)
            val flightTx = lerp(openArtXPx, targetX, dockCollapse)
            val flightTy = lerp(openArtYPx, targetY, dockCollapse)
            val targetCornerDp = lerp(openArtCorner, miniCornerDp, dockCollapse)
            val minFlightScale = minOf(flightScaleX, flightScaleY).coerceAtLeast(0.05f)
            val compensatedCorner = targetCornerDp / minFlightScale
            val liveScale = lerp(1f, artScale + (1f - artScale) * collapse, openFraction)
            val shadowPx = if (openFraction > 0.02f) {
                with(density) { 22.dp.toPx() } * (1f - collapse) * openFraction
            } else {
                0f
            }
            val computedTravelPx = if (miniRect != null) {
                val openCenterYScreen = stageOriginY + groupTopPx + fullArtPx / 2f
                (miniRect.center.y - openCenterYScreen).coerceAtLeast(280f)
            } else {
                0f
            }
            SideEffect {
                if (computedTravelPx > 0f) dock?.posterTravelPx = computedTravelPx
            }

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
                    Spacer(Modifier.width(8.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (isLiked) AxioColors.Accent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.14f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                            .springClickable(pressedScale = 0.86f) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleLike(track)
                            }
                    ) {
                        Icon(
                            if (isLiked) AxioIcons.HeartFilled else AxioIcons.HeartOutline,
                            contentDescription = if (isLiked) "Unlike" else "Like",
                            tint = if (isLiked) AxioColors.Accent else BC_THIN_WHITE,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                            .springClickable(pressedScale = 0.86f) { onOpenMore(track) }
                    ) {
                        Icon(
                            AxioIcons.More,
                            contentDescription = "More",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // C. Fixed Bottom Controls (IDENTICAL Y-position in Main Player and Lyrics Page; auto-hides after 4s in Lyrics)
            val controlsInteractive = chromeAlpha * lyricsControlsAlpha > 0.08f
            if (chromeAlpha > 0.01f && controlsInteractive) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .onSizeChanged { measuredControlsPx = it.height }
                        .graphicsLayer { alpha = chromeAlpha * lyricsControlsAlpha }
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
                        Text(
                            formatTime(state.positionMs),
                            color = Color.White.copy(alpha = 0.56f),
                            fontSize = 11.5.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            "-${formatTime((state.durationMs - state.positionMs).coerceAtLeast(0L))}",
                            color = Color.White.copy(alpha = 0.56f),
                            fontSize = 11.5.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }

                    Spacer(Modifier.height(34.dp))

                    val canGoPrev = state.queueIndex > 0 || state.positionMs > 3000L || state.repeatMode == RepeatMode.ALL || state.shuffle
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
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPrev()
                            }
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(78.dp)
                                .springClickable(pressedScale = 0.88f) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onPlayPause()
                                }
                        ) {
                            if (state.isBuffering) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
                            } else {
                                AxioPlayPauseGlyph(isPlaying = state.isPlaying, tint = Color.White, size = 62.dp)
                            }
                        }
                        AxioSkipButton(
                            previous = false,
                            tint = Color.White,
                            iconSize = 44.dp,
                            buttonSize = 58.dp,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNext()
                            }
                        )
                    }

                    Spacer(Modifier.height(64.dp))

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
                    Spacer(Modifier.height(10.dp))
                }
            }

            // D. Continuous GPU Artwork Sleeve with optional Apple Music Live Poster MP4
            LivePosterSurface(
                coverUrl = track.coverUrl,
                livePosterUrl = state.livePosterUrl,
                contentDescription = track.title,
                isPlaying = state.isPlaying,
                enabled = state.settings.videoPosters && !state.isBuffering && !state.settings.reduceMotion && openFraction > 0.85f && !panelOpen,
                modifier = Modifier
                    .size(openArtSize)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0f, 0f)
                        translationX = flightTx
                        translationY = flightTy
                        scaleX = flightScaleX
                        scaleY = flightScaleY
                    }
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                        scaleX = liveScale
                        scaleY = liveScale
                        shape = RoundedCornerShape(compensatedCorner)
                        clip = true
                        shadowElevation = shadowPx
                        ambientShadowColor = Color.Black
                        spotShadowColor = Color.Black
                    }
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
internal fun AxioBrowserLyricsPanel(
    state: PlayerUiState,
    onSeek: (Long) -> Unit,
    onSelectSource: (Int) -> Unit,
    onAdjustOffset: (Long) -> Unit
) {
    var optionsOpen by remember { mutableStateOf(false) }
    BackHandler(enabled = optionsOpen) { optionsOpen = false }
    val source = state.lyricsSources.getOrNull(state.selectedLyricIndex)
    val lines = source?.lines.orEmpty()
    val effectiveMs = (state.positionMs + state.lyricsOffsetMs).coerceAtLeast(0L)
    val latestMsState = rememberUpdatedState(effectiveMs)
    val activeIdx = remember(lines, effectiveMs) {
        if (lines.isEmpty()) -1 else lines.indexOfLast { effectiveMs >= it.startMs }
    }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val fontSizeSp = (state.settings.lyricsFontSize + 5f).coerceIn(28f, 36f)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewportPx = with(density) { maxHeight.toPx() }
        val targetTopPx = (viewportPx * 0.28f)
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
                                durationMillis = if (state.settings.reduceMotion) 0 else 560,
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
                    contentPadding = PaddingValues(top = 48.dp, bottom = 86.dp),
                    verticalArrangement = Arrangement.spacedBy(26.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(enabled = optionsOpen) { optionsOpen = false }
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val topFade = 42.dp.toPx()
                            val botFade = 64.dp.toPx()
                            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, topFade), blendMode = BlendMode.DstIn)
                            drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - botFade, size.height), blendMode = BlendMode.DstIn)
                        }
                ) {
                    itemsIndexed(lines, key = { i, l -> "axl_${i}_${l.startMs}" }) { idx, line ->
                        val step = if (activeIdx < 0) 2 else abs(idx - activeIdx)
                        val isActive = idx == activeIdx
                        val isPassed = activeIdx >= 0 && idx < activeIdx
                        val isSettling = !isActive && isPassed && (effectiveMs - line.endMs) in 0L..900L
                        // Crisp BitChord / Apple Music hierarchy: ZERO muddy blur on inactive lines
                        val targetAlpha = when {
                            isActive -> 1f
                            isPassed -> 0.30f
                            step == 1 -> 0.54f
                            step == 2 -> 0.44f
                            else -> 0.34f
                        }
                        BetterLyricsLineRow(
                            line = line,
                            isActive = isActive,
                            isPassed = isPassed,
                            isSettling = isSettling,
                            targetAlpha = targetAlpha,
                            blurDp = 0.dp,
                            nowMsProvider = { latestMsState.value },
                            fontSizeSp = fontSizeSp,
                            boldFont = state.settings.lyricsBoldFont,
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
                        val plainBold = state.settings.lyricsBoldFont
                        Text(
                            text = source.plainText,
                            color = Color.White.copy(alpha = 0.9f),
                            fontFamily = if (plainBold) LyricsBoldFontFamily else AxioFontFamily,
                            fontSize = 24.sp,
                            lineHeight = if (plainBold) 28.sp else 34.sp,
                            letterSpacing = if (plainBold) (-0.026f * 24f).sp else (-0.015f * 24f).sp,
                            fontWeight = if (plainBold) FontWeight.ExtraBold else FontWeight.Bold
                        )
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

private fun hasConnectedScript(text: String): Boolean {
    for (ch in text) {
        val c = ch.code
        if (c in 0x0600..0x06FF || c in 0x0900..0x0D7F) return true
    }
    return false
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
    boldFont: Boolean,
    reduceMotion: Boolean,
    enableGlow: Boolean,
    onTap: () -> Unit
) {
    val lineAlpha by animateFloatAsState(targetAlpha, tween(680, easing = CINEMATIC_LINE_EASE), label = "blAlpha")
    val lineScale by animateFloatAsState(if (isActive) 1f else if (isPassed) 0.95f else 0.955f, tween(720, easing = CINEMATIC_LINE_EASE), label = "blScale")
    val activeLift by animateDpAsState(if (isActive && !reduceMotion) (-2).dp else 0.dp, tween(720, easing = CINEMATIC_LINE_EASE), label = "blLift")

    val mainStyle = remember(fontSizeSp, boldFont) {
        TextStyle(
            fontFamily = if (boldFont) LyricsBoldFontFamily else AxioFontFamily,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * if (boldFont) 1.13f else 1.18f).sp,
            letterSpacing = ((if (boldFont) -0.028f else -0.025f) * fontSizeSp).sp,
            fontWeight = if (boldFont) FontWeight.ExtraBold else FontWeight.Bold
        )
    }
    val bgStyle = remember(fontSizeSp, boldFont) {
        TextStyle(
            fontFamily = if (boldFont) LyricsBoldFontFamily else AxioFontFamily,
            fontSize = (fontSizeSp * 0.68f).sp,
            lineHeight = (fontSizeSp * 1.16f).sp,
            letterSpacing = ((if (boldFont) -0.020f else -0.015f) * fontSizeSp).sp,
            fontWeight = if (boldFont) FontWeight.Bold else FontWeight.Medium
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

    LyricWordWrapLayout(
        horizontalGap = 0.dp,
        verticalGap = rowLineGapDp,
        modifier = rowMod
    ) {
        wordGroups.forEachIndexed { gIdx, group ->
            val hasTrailingSpace = gIdx < wordGroups.lastIndex && (group.lastOrNull()?.spaceAfter == true)
            val joinedText = remember(group) { group.joinToString("") { it.displayText } }
            val glueConnected = group.size > 1 && hasConnectedScript(joinedText)
            if (glueConnected) {
                val first = group.first()
                val last = group.last()
                val mergedToken = BetterLyricsToken(
                    word = first.word.copy(text = joinedText, endMs = maxOf(last.word.endMs, first.word.startMs + 120L)),
                    displayText = joinedText,
                    spaceAfter = last.spaceAfter,
                    isBackground = first.isBackground
                )
                Box(modifier = if (hasTrailingSpace) Modifier.padding(end = wordSpaceDp) else Modifier) {
                    BetterLyricsWord(
                        token = mergedToken,
                        lineEndMs = line.endMs,
                        animateWords = animateWords,
                        isActiveLine = isActive,
                        isPassedLine = isPassed,
                        nowMsProvider = nowMsProvider,
                        style = if (mergedToken.isBackground) bgStyle else mainStyle,
                        fontSizeSp = if (mergedToken.isBackground) fontSizeSp * 0.68f else fontSizeSp,
                        reduceMotion = reduceMotion,
                        enableGlow = enableGlow
                    )
                }
            } else {
                Row(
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
                            fontSizeSp = if (token.isBackground) fontSizeSp * 0.68f else fontSizeSp,
                            reduceMotion = reduceMotion,
                            enableGlow = enableGlow,
                            modifier = Modifier.alignByBaseline()
                        )
                    }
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
    enableGlow: Boolean,
    modifier: Modifier = Modifier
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
            style = style,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
            modifier = modifier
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

        // Vertical lift: 0 -> -0.045em (at 0.4) -> -0.015em settle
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

        // Long-word emphasis scale (data-long-word): gentle 1.06x swell ONLY on words > 1500ms
        val longScale = if (isLongWord) {
            if (wt < 0.4f) lerp(1f, 1.06f, blyricsEaseInOut(wt / 0.4f))
            else lerp(1.06f, 1f, blyricsEaseOut((wt - 0.4f) / 0.6f))
        } else 1f

        translationY = ty
        scaleX = longScale
        scaleY = longScale
        transformOrigin = TransformOrigin(0.5f, 0.65f)
    }

    // Unified single-pass word rendering (fixes descender/'j' glow separation completely!)
    // Avoid reading clock during composition so active words don't recompose at 10Hz+.
    val longWordGlowStyle = if (enableGlow && isLongWord) {
        style.copy(shadow = Shadow(color = Color.White.copy(alpha = 0.42f * bgDim), offset = Offset.Zero, blurRadius = 16f))
    } else style

    Box(modifier = modifier.then(wordMod)) {
        // 1. Inactive base word (crisp unblurred white at 0.30 alpha)
        Text(
            text = token.displayText,
            color = Color.White.copy(alpha = 0.30f * bgDim),
            style = style,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible
        )

        // 2. Smooth unified liquid fill sweep (single glyph pass — zero broken letter boxes or detached 'j' glow)
        Text(
            text = token.displayText,
            color = Color.White.copy(alpha = bgDim),
            style = longWordGlowStyle,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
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
                    val swipeDur = maxOf(durF * 1.55f, 170f)
                    val t = ((elapsed + swipeLead) / swipeDur).coerceIn(0f, 1f)
                    if (t <= 0f) return@drawWithContent

                    val solidX = lerp(-0.18f, 1.36f, t) * w
                    val fadeX = lerp(-0.08f, 1.58f, t) * w
                    if (fadeX <= 0f) return@drawWithContent
                    if (solidX >= w) {
                        drawContent()
                        return@drawWithContent
                    }

                    val padY = 10.dp.toPx()
                    val clipRight = fadeX.coerceIn(1f, w + padY)
                    clipRect(left = -padY, top = -padY, right = clipRight, bottom = h + padY) {
                        this@drawWithContent.drawContent()
                        val maskEnd = fadeX.coerceAtLeast(solidX + 1f)
                        val rectLeft = solidX.coerceAtLeast(-padY)
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Black, Color.Transparent),
                                startX = solidX,
                                endX = maskEnd
                            ),
                            topLeft = Offset(rectLeft, -padY),
                            size = Size((clipRight - rectLeft + 1f).coerceAtLeast(1f), h + padY * 2f),
                            blendMode = BlendMode.DstIn
                        )
                    }
                }
        )
    }
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
