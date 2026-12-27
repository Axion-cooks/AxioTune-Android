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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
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
import com.axiotune.app.ui.screens.players.HorizonPlayerTheme
import com.axiotune.app.ui.screens.players.PosterPlayerTheme
import com.axiotune.app.ui.screens.players.Stage3DPlayerTheme
import com.axiotune.app.ui.theme.AxioColors
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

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
    openFractionProvider: () -> Float = { 0f },
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPullStart: () -> Unit = {},
    onPullDelta: (Float) -> Unit = {},
    onPullEnd: (Float) -> Unit = {},
    onPullCancel: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val dock = LocalPlayerDock.current
    var artCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    DisposableEffect(Unit) {
        onDispose { artCoords?.let { dock?.releaseMiniArt(it) } }
    }

    FrostedGlassBox(
        shape = RoundedCornerShape(28.dp),
        blurRadius = 28f,
        overlayColor = Color(0x9A1C1C24),
        tintAlphaWhenBlurred = 0.54f,
        borderWidth = 0.85.dp,
        borderTopAlpha = 0.36f,
        borderBottomAlpha = 0.12f,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .height(58.dp)
            .shadow(14.dp, RoundedCornerShape(28.dp), ambientColor = Color.Black, spotColor = Color.Black)
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        onPullStart()
                    },
                    onDragEnd = {
                        onPullEnd(tracker.calculateVelocity().y)
                    },
                    onDragCancel = { onPullCancel() },
                    onVerticalDrag = { change, dragAmount ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        onPullDelta(dragAmount)
                    }
                )
            }
            .springClickable(pressedScale = 0.975f, onClick = onOpen)
    ) {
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
                        .springClickable(pressedScale = 0.86f, onClick = onPlayPause)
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
        var posterLyricsMode by remember(state.settings.playerStyle) {
            mutableStateOf(state.settings.playerStyle == PlayerStyle.LYRICS_POSTER)
        }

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
                AnimatedContent(
                    targetState = state.settings.playerStyle,
                    transitionSpec = { fadeIn(tween(240)).togetherWith(fadeOut(tween(160))) },
                    label = "playerThemeHost"
                ) { style ->
                    when (style) {
                        PlayerStyle.DOTS -> {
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
                                    Box(Modifier.fillMaxSize().background(Color(0xEE07080D))) {
                                        LyricsOverlay(track, state, onToggleLyrics, onNext, onSeek, onOpenQueueModal, onSelectLyricSource, onAdjustLyricsOffset)
                                    }
                                }
                            }
                        }
                        PlayerStyle.POSTER, PlayerStyle.LYRICS_POSTER -> {
                            BackHandler(enabled = posterLyricsMode && state.settings.playerStyle == PlayerStyle.POSTER) {
                                posterLyricsMode = false
                            }
                            PosterPlayerTheme(
                                track = track,
                                state = state,
                                showLyrics = posterLyricsMode,
                                onDismiss = { onDismiss(0f) },
                                onToggleLyricsMode = { posterLyricsMode = !posterLyricsMode },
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
                        PlayerStyle.HORIZON -> {
                            Box(Modifier.fillMaxSize()) {
                                AnimatedVisibility(visible = !lyricsOpen, enter = fadeIn(tween(220)), exit = fadeOut(tween(160))) {
                                    HorizonPlayerTheme(
                                        track = track,
                                        state = state,
                                        onDismiss = { onDismiss(0f) },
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
                                    Box(Modifier.fillMaxSize().background(Color(0xE00D0C22))) {
                                        LyricsOverlay(track, state, onToggleLyrics, onNext, onSeek, onOpenQueueModal, onSelectLyricSource, onAdjustLyricsOffset)
                                    }
                                }
                            }
                        }
                        PlayerStyle.STAGE_3D -> {
                            Stage3DPlayerTheme(
                                track = track,
                                state = state,
                                onDismiss = { onDismiss(0f) },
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
                        PlayerStyle.MAIN, PlayerStyle.APPLE_MUSIC -> Unit
                    }
                }
            }
        }
    }
}
