package com.axiotune.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.axiotune.app.model.PlayerStyle
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.AxioPlayPauseGlyph
import com.axiotune.app.ui.components.AxioSkipButton
import com.axiotune.app.ui.components.FrostedGlassBox
import com.axiotune.app.ui.components.LocalPlayerDock
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.screens.players.AxioMainPlayerScreen
import com.axiotune.app.ui.screens.players.BitChordPlayerScreen
import com.axiotune.app.ui.screens.players.DotsPlayerScreen
import com.axiotune.app.ui.theme.AxioColors
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.tanh

/**
 * Clean Home HTML + BitChord MiniPlayer bar:
 * 60dp height, 16dp rounded corners, 44dp artwork (8dp corners),
 * BitChord morphing Play/Pause + double-triangle Skip controls.
 * Reports cover coordinates to [LocalPlayerDock] for direct poster docking.
 */
@Composable
fun MiniPlayerPill(
    track: Track,
    isPlaying: Boolean,
    isBuffering: Boolean,
    progress: Float = 0f,
    openFractionProvider: () -> Float = { 0f },
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit = {},
    onPullStart: () -> Unit = {},
    onPullDelta: (Float) -> Unit = {},
    onPullEnd: (Float) -> Unit = {},
    onPullCancel: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val dock = LocalPlayerDock.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    var artCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    DisposableEffect(Unit) {
        onDispose { artCoords?.let { dock?.releaseMiniArt(it) } }
    }

    // Outer unclipped jelly springs: never shears the glass top edge against RoundedCornerShape clip.
    val jellyX = remember { Animatable(0f) }
    val jellyY = remember { Animatable(0f) }
    val jellySquish = remember { Animatable(0f) }

    val maxUpPx = with(density) { 5.dp.toPx() }
    val maxDownPx = with(density) { 7.dp.toPx() }
    val maxSlidePx = with(density) { 38.dp.toPx() }
    val skipThresholdPx = with(density) { 68.dp.toPx() }
    val miniPalette = com.axiotune.app.ui.components.rememberArtworkPalette(track.coverUrl)
    val miniTint by androidx.compose.animation.animateColorAsState(
        targetValue = miniPalette.dominant.copy(alpha = 0.20f),
        animationSpec = tween(550),
        label = "miniTint"
    )
    val clampedProgress = progress.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .graphicsLayer {
                translationX = jellyX.value
                translationY = jellyY.value
                val sq = jellySquish.value
                scaleX = 1f + sq * 0.024f
                scaleY = 1f - sq * 0.032f
            }
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var totalDx = 0f
                    var totalDy = 0f
                    var mode = 0 // 0=undecided, 1=horizontal(skip), 2=vertical(open poster)
                    var verticalOpened = false
                    var skipTicked = false
                    var releasedCleanly = false
                    var pointerId = down.id
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            releasedCleanly = true
                            val vel = tracker.calculateVelocity()
                            when (mode) {
                                1 -> {
                                    val triggerNext = totalDx < -skipThresholdPx || vel.x < -650f
                                    val triggerPrev = totalDx > skipThresholdPx || vel.x > 650f
                                    if (triggerNext) onNext()
                                    else if (triggerPrev) onPrev()
                                    scope.launch {
                                        launch { jellyX.animateTo(0f, spring(dampingRatio = 0.52f, stiffness = 420f)) }
                                        launch { jellySquish.animateTo(0f, spring(dampingRatio = 0.48f, stiffness = 460f), initialVelocity = if (triggerNext || triggerPrev) 2.2f else 0f) }
                                    }
                                }
                                2 -> {
                                    if (verticalOpened) onPullEnd(vel.y)
                                    scope.launch {
                                        launch { jellyY.animateTo(0f, spring(dampingRatio = 0.50f, stiffness = 400f)) }
                                        launch { jellySquish.animateTo(0f, spring(dampingRatio = 0.48f, stiffness = 460f), initialVelocity = 1.4f) }
                                    }
                                }
                            }
                            break
                        }
                        if (change.isConsumed && mode == 0) {
                            break
                        }
                        val d = change.positionChange()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        totalDx += d.x
                        totalDy += d.y
                        if (mode == 0 && (abs(totalDx) > slop || abs(totalDy) > slop)) {
                            mode = if (abs(totalDx) > abs(totalDy) * 1.15f) 1 else 2
                            if (mode == 2 && totalDy < 0f) {
                                verticalOpened = true
                                onPullStart()
                            }
                        }
                        when (mode) {
                            1 -> {
                                change.consume()
                                if (!skipTicked && abs(totalDx) >= skipThresholdPx) {
                                    skipTicked = true
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                val dampedX = maxSlidePx * tanh(totalDx / (maxSlidePx * 2.1f))
                                val stretchAmt = (abs(totalDx) / (maxSlidePx * 2.4f)).coerceIn(0f, 1f)
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    jellyX.snapTo(dampedX)
                                    jellySquish.snapTo(stretchAmt * 0.65f)
                                }
                            }
                            2 -> {
                                change.consume()
                                if (verticalOpened) {
                                    onPullDelta(d.y)
                                    val upAmt = tanh((-totalDy).coerceAtLeast(0f) / 140f)
                                    // Subtle unclipped elastic lift that returns gently to 0 as poster launches away
                                    val fadeLift = (1f - (openFractionProvider() * 3.2f).coerceIn(0f, 1f))
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        jellyY.snapTo(-maxUpPx * upAmt * fadeLift)
                                        jellySquish.snapTo(upAmt * 0.55f * fadeLift)
                                    }
                                } else {
                                    if (totalDy < 0f) {
                                        verticalOpened = true
                                        onPullStart()
                                        onPullDelta(d.y)
                                    } else {
                                        val downAmt = tanh(totalDy / 110f)
                                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                            jellyY.snapTo(maxDownPx * downAmt)
                                            jellySquish.snapTo(-downAmt * 0.45f)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (!releasedCleanly) {
                        when (mode) {
                            1 -> scope.launch {
                                launch { jellyX.animateTo(0f, spring(dampingRatio = 0.52f, stiffness = 420f)) }
                                launch { jellySquish.animateTo(0f, spring(dampingRatio = 0.48f, stiffness = 460f)) }
                            }
                            2 -> {
                                if (verticalOpened) onPullCancel()
                                scope.launch {
                                    launch { jellyY.animateTo(0f, spring(dampingRatio = 0.50f, stiffness = 400f)) }
                                    launch { jellySquish.animateTo(0f, spring(dampingRatio = 0.48f, stiffness = 460f)) }
                                }
                            }
                        }
                    } else if (mode == 2 && verticalOpened && openFractionProvider() > 0f && openFractionProvider() < 0.02f) {
                        onPullCancel()
                    }
                }
            }
    ) {
        FrostedGlassBox(
            shape = RoundedCornerShape(28.dp),
            blurRadius = 28f,
            overlayColor = Color(0x9A1C1C24),
            tintAlphaWhenBlurred = 0.54f,
            borderWidth = 0.85.dp,
            borderTopAlpha = 0.36f,
            borderBottomAlpha = 0.12f,
            interactiveJiggle = false,
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .shadow(14.dp, RoundedCornerShape(28.dp), ambientColor = Color.Black, spotColor = Color.Black)
                .springClickable(pressedScale = 0.975f, onClick = onOpen)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Subtle artwork-extracted ambient tint bleeding inside the glass pill
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                0.0f to miniTint,
                                0.55f to miniTint.copy(alpha = miniTint.alpha * 0.25f),
                                1.0f to Color.Transparent
                            )
                        )
                )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 8.dp, end = 12.dp)
            ) {
                Box(modifier = Modifier.size(44.dp)) {
                    // Subtle recessed landing socket visible strictly while the flying poster is lifted out.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = if (openFractionProvider() > 0.015f) 1f else 0f }
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                    )
                    AsyncImage(
                        model = track.coverUrl,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { coords ->
                                if (coords.isAttached) {
                                    artCoords = coords
                                    dock?.reportMiniArt(coords, 8.dp)
                                }
                            }
                            .graphicsLayer { alpha = if (openFractionProvider() > 0.015f) 0f else 1f }
                            .clip(RoundedCornerShape(8.dp))
                            .background(AxioColors.SurfaceHigh)
                    )
                }
                Spacer(Modifier.width(12.dp))
                AnimatedContent(
                    targetState = track,
                    transitionSpec = {
                        (fadeIn(tween(220, easing = AxioMotion.EaseOut)) +
                            slideInHorizontally(tween(240, easing = AxioMotion.EaseOut)) { it / 4 })
                            .togetherWith(
                                fadeOut(tween(140)) +
                                    slideOutHorizontally(tween(200, easing = AxioMotion.EaseIn)) { -it / 4 }
                            )
                    },
                    label = "miniTitle",
                    modifier = Modifier.weight(1f).clipToBounds()
                ) { cur ->
                    Text(
                        text = cur.title,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .requiredSize(40.dp)
                            .springClickable(pressedScale = 0.86f) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPlayPause()
                            }
                    ) {
                        if (isBuffering) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        } else {
                            AxioPlayPauseGlyph(isPlaying = isPlaying, tint = Color.White, size = 23.dp)
                        }
                    }
                    AxioSkipButton(
                        previous = false,
                        tint = Color.White,
                        iconSize = 24.dp,
                        buttonSize = 40.dp,
                        onClick = onNext,
                        modifier = Modifier.requiredSize(40.dp)
                    )
                }
            }
                // Whisper-thin 1.5dp playback progress hairline tucked along the bottom edge
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .height(1.5.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.5.dp)
                            .graphicsLayer {
                                scaleX = clampedProgress
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            }
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(Color(0xFFF6F2EA).copy(alpha = 0.88f))
                    )
                }
            }
        }
    }
}

/**
 * Full Player overlay driven by a single continuous [openFraction] Animatable (0f = docked in MiniPlayer, 1f = full screen).
 * Eliminates dual AnimatedVisibility/dragY snap flashes and docks the BitChord sleeve directly into [MiniPlayerPill].
 */
@Composable
fun FullPlayerOverlay(
    visible: Boolean,
    lyricsOpen: Boolean,
    inlineQueueOpen: Boolean,
    state: PlayerUiState,
    openFraction: Animatable<Float, AnimationVector1D> = remember { Animatable(if (visible) 1f else 0f, visibilityThreshold = 0.001f) },
    isDraggingOpen: Boolean = false,
    consumeSettleVelocity: () -> Float = { 0f },
    onDismiss: (Float) -> Unit,
    onToggleLyrics: () -> Unit,
    onToggleInlineQueue: () -> Unit,
    onCloseInlinePanels: () -> Unit,
    onOpenQueueModal: () -> Unit,
    onOpenMore: (Track) -> Unit,
    isTrackCached: (String) -> Boolean = { false },
    onStartRadio: (Track) -> Unit = {},
    onPlayNext: (Track) -> Unit = {},
    onAddToQueue: (Track) -> Unit = {},
    onDownloadOrDelete: (Track) -> Unit = {},
    onRemoveFromCache: (Track) -> Unit = {},
    onOpenAlbum: (Track) -> Unit = {},
    onOpenArtist: (String) -> Unit = {},
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleLike: (Track) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> },
    onClearQueue: () -> Unit,
    onSelectLyricSource: (Int) -> Unit,
    onAdjustLyricsOffset: (Long) -> Unit
) {
    val dock = LocalPlayerDock.current
    val track = state.currentTrack
    if (track == null) {
        SideEffect { dock?.isOpen = false }
        return
    }
    val scope = rememberCoroutineScope()
    var sheetHeightPx by remember { mutableFloatStateOf(1600f) }

    LaunchedEffect(visible, isDraggingOpen) {
        if (isDraggingOpen) {
            dock?.isOpen = true
            return@LaunchedEffect
        }
        val initVel = consumeSettleVelocity()
        val reduce = state.settings.reduceMotion
        dock?.isOpen = visible
        val target = if (visible) 1f else 0f
        if (visible || openFraction.value > 0.001f) {
            if (reduce) {
                openFraction.snapTo(target)
            } else {
                openFraction.animateTo(
                    targetValue = target,
                    animationSpec = spring(dampingRatio = 0.90f, stiffness = 380f, visibilityThreshold = 0.001f),
                    initialVelocity = initVel
                )
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { dock?.isOpen = false }
    }

    val frac = openFraction.value
    SideEffect {
        dock?.openFractionState = frac
        dock?.sheetOffset = (1f - frac) * sheetHeightPx
    }

    if (!visible && !isDraggingOpen && frac <= 0.002f) return

    BackHandler(enabled = visible) {
        when {
            lyricsOpen -> onToggleLyrics()
            inlineQueueOpen -> onToggleInlineQueue()
            else -> onDismiss(0f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged {
                if (it.height > 0) {
                    sheetHeightPx = it.height.toFloat()
                    dock?.sheetTravel = sheetHeightPx
                }
            }
            .pointerInput(lyricsOpen, inlineQueueOpen, visible) {
                if (visible && !lyricsOpen && !inlineQueueOpen) {
                    var startFrac = openFraction.value
                    var dragged = 0f
                    val tracker = VelocityTracker()
                    detectVerticalDragGestures(
                        onDragStart = {
                            startFrac = openFraction.value
                            dragged = 0f
                            tracker.resetTracking()
                        },
                        onDragEnd = {
                            val travel = dock?.posterTravelPx?.takeIf { it > 200f }
                                ?: (sheetHeightPx * 0.56f).coerceAtLeast(360f)
                            val vFrac = (-tracker.calculateVelocity().y / travel).coerceIn(-12f, 12f)
                            val curFrac = openFraction.value
                            val shouldClose = (curFrac < 0.68f && vFrac > -1.2f) || vFrac < -1.1f
                            if (shouldClose) {
                                onDismiss(vFrac)
                            } else {
                                scope.launch {
                                    openFraction.animateTo(
                                        targetValue = 1f,
                                        animationSpec = if (state.settings.reduceMotion) tween(0) else spring(
                                            dampingRatio = 0.88f,
                                            stiffness = 400f,
                                            visibilityThreshold = 0.001f
                                        ),
                                        initialVelocity = vFrac
                                    )
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                openFraction.animateTo(1f, AxioMotion.SpringFlight)
                            }
                        },
                        onVerticalDrag = { change, delta ->
                            tracker.addPosition(change.uptimeMillis, change.position)
                            dragged += delta
                            val travel = dock?.posterTravelPx?.takeIf { it > 200f }
                                ?: (sheetHeightPx * 0.56f).coerceAtLeast(360f)
                            val next = (startFrac - dragged / travel).coerceIn(0f, 1f)
                            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                openFraction.snapTo(next)
                            }
                        }
                    )
                }
            }
    ) {
        if (state.settings.playerStyle == PlayerStyle.MAIN) {
            AxioMainPlayerScreen(
                track = track,
                state = state,
                openFraction = frac,
                lyricsOpen = lyricsOpen,
                queueOpen = inlineQueueOpen,
                isTrackCached = isTrackCached,
                onToggleLyrics = onToggleLyrics,
                onToggleQueue = onToggleInlineQueue,
                onClosePanels = onCloseInlinePanels,
                onOpenMore = onOpenMore,
                onStartRadio = onStartRadio,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                onDownloadOrDelete = onDownloadOrDelete,
                onRemoveFromCache = onRemoveFromCache,
                onOpenAlbum = onOpenAlbum,
                onOpenArtist = onOpenArtist,
                onPlayPause = onPlayPause,
                onNext = onNext,
                onPrev = onPrev,
                onSeek = onSeek,
                onToggleLike = onToggleLike,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                onPlayQueueIndex = onPlayQueueIndex,
                onMoveQueueItem = onMoveQueueItem,
                onSelectLyricSource = onSelectLyricSource,
                onAdjustLyricsOffset = onAdjustLyricsOffset
            )
        } else if (state.settings.playerStyle == PlayerStyle.APPLE_MUSIC) {
            BitChordPlayerScreen(
                track = track,
                state = state,
                openFraction = frac,
                lyricsOpen = lyricsOpen,
                queueOpen = inlineQueueOpen,
                onToggleLyrics = onToggleLyrics,
                onToggleQueue = onToggleInlineQueue,
                onClosePanels = onCloseInlinePanels,
                onOpenMore = onOpenMore,
                onPlayPause = onPlayPause,
                onNext = onNext,
                onPrev = onPrev,
                onSeek = onSeek,
                onToggleLike = onToggleLike,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                onToggleAutoplay = onToggleAutoplay,
                onPlayQueueIndex = onPlayQueueIndex,
                onClearQueue = onClearQueue,
                onSelectLyricSource = onSelectLyricSource,
                onAdjustLyricsOffset = onAdjustLyricsOffset
            )
        } else {
            val nonClassicOffset = (1f - frac) * sheetHeightPx * 0.35f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = frac.coerceIn(0f, 1f)
                        translationY = nonClassicOffset
                    }
                    .background(AxioColors.PlayerBg)
            ) {
                Box(Modifier.fillMaxSize()) {
                    AnimatedVisibility(visible = !lyricsOpen, enter = fadeIn(tween(220)), exit = fadeOut(tween(160))) {
                        DotsPlayerScreen(
                            track = track,
                            state = state,
                            visible = visible && !lyricsOpen,
                            onMinimise = { onDismiss(0f) },
                            onOpenLyrics = onToggleLyrics,
                            onOpenQueue = onOpenQueueModal,
                            onOpenMore = onOpenMore,
                            onPlayPause = onPlayPause,
                            onNext = onNext,
                            onPrev = onPrev,
                            onSeek = onSeek,
                            onToggleLike = onToggleLike,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat
                        )
                    }
                    AnimatedVisibility(visible = lyricsOpen, enter = fadeIn(tween(240)), exit = fadeOut(tween(160))) {
                        val toastCtx = androidx.compose.ui.platform.LocalContext.current
                        Box(Modifier.fillMaxSize().background(Color(0xEE07080D))) {
                            LyricsOverlay(
                                track = track,
                                state = state,
                                onClose = onToggleLyrics,
                                onNext = onNext,
                                onSeek = onSeek,
                                onOpenQueue = onOpenQueueModal,
                                onSelectSource = onSelectLyricSource,
                                onAdjustOffset = onAdjustLyricsOffset,
                                onNotify = { msg ->
                                    android.widget.Toast.makeText(toastCtx, msg, android.widget.Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
