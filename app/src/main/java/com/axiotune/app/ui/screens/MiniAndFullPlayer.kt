package com.axiotune.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.axiotune.app.model.PlayerStyle
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.AxioPlayPauseGlyph
import com.axiotune.app.ui.components.AxioSkipButton
import com.axiotune.app.ui.components.LocalPlayerDock
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.screens.players.BitChordPlayerScreen
import com.axiotune.app.ui.screens.players.HorizonPlayerTheme
import com.axiotune.app.ui.screens.players.PosterPlayerTheme
import com.axiotune.app.ui.screens.players.Stage3DPlayerTheme
import com.axiotune.app.ui.theme.AxioColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Clean Home HTML + BitChord MiniPlayer bar:
 * 60dp height, 16dp rounded corners (or 28dp pill when BitChord style active), 44dp artwork (8dp corners),
 * BitChord morphing Play/Pause + double-triangle Skip controls.
 * Reports cover coordinates to [LocalPlayerDock] for clean vertical sheet docking.
 */
@Composable
fun MiniPlayerPill(
    track: Track,
    isPlaying: Boolean,
    isBuffering: Boolean,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dock = LocalPlayerDock.current
    var artCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    DisposableEffect(Unit) {
        onDispose { artCoords?.let { dock?.releaseMiniArt(it) } }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .height(60.dp)
            .shadow(10.dp, RoundedCornerShape(16.dp), ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xF02C2C2E))
            .border(0.5.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            .springClickable(pressedScale = 0.975f, onClick = onOpen)
            .padding(start = 8.dp, end = 6.dp)
    ) {
        AsyncImage(
            model = track.coverUrl,
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(44.dp)
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        artCoords = coords
                        dock?.reportMiniArt(coords, 8.dp)
                    }
                }
                .clip(RoundedCornerShape(8.dp))
                .background(AxioColors.SurfaceHigh)
        )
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
            modifier = Modifier.weight(1f)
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
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(42.dp)
                .springClickable(pressedScale = 0.86f, onClick = onPlayPause)
        ) {
            if (isBuffering) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            } else {
                AxioPlayPauseGlyph(isPlaying = isPlaying, tint = Color.White, size = 24.dp)
            }
        }
        AxioSkipButton(
            previous = false,
            tint = Color.White,
            iconSize = 26.dp,
            buttonSize = 42.dp,
            onClick = onNext
        )
    }
}

/**
 * Full Player sheet:
 * Uses BitChord's vertical modal sheet motion (slide up from MiniPlayer & rubber-band swipe down)
 * instead of jumping posters sideways across scrolled lists.
 * Inside [PlayerStyle.CLASSIC], hosts the 100% BitChord screen (sleeve collapse to Lyrics OR Inline Queue).
 */
@Composable
fun FullPlayerOverlay(
    visible: Boolean,
    lyricsOpen: Boolean,
    inlineQueueOpen: Boolean,
    state: PlayerUiState,
    onDismiss: () -> Unit,
    onToggleLyrics: () -> Unit,
    onToggleInlineQueue: () -> Unit,
    onCloseInlinePanels: () -> Unit,
    onOpenQueueModal: () -> Unit,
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
    val track = state.currentTrack ?: return
    val scope = rememberCoroutineScope()
    val dock = LocalPlayerDock.current
    val dragY = remember { Animatable(0f) }

    LaunchedEffect(visible) {
        dock?.isOpen = visible
        if (visible) dragY.snapTo(0f)
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(tween(420, easing = AxioMotion.CollapseEase)) { it } + fadeIn(tween(220)),
        exit = slideOutVertically(tween(340, easing = AxioMotion.CollapseEase)) { it } + fadeOut(tween(200))
    ) {
        val scrimAlpha = (1f - (dragY.value / 950f)).coerceIn(0.45f, 1f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { dock?.sheetTravel = it.height.toFloat() }
                .offset { IntOffset(0, dragY.value.roundToInt()) }
                .graphicsLayer { alpha = scrimAlpha }
                .background(AxioColors.PlayerBg)
                .pointerInput(lyricsOpen, inlineQueueOpen) {
                    if (!lyricsOpen && !inlineQueueOpen) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dragY.value > 200f) {
                                    onDismiss()
                                    scope.launch { dragY.snapTo(0f) }
                                } else {
                                    scope.launch {
                                        dragY.animateTo(0f, spring(dampingRatio = 0.80f, stiffness = 420f))
                                        dock?.sheetOffset = 0f
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    dragY.animateTo(0f, AxioMotion.SpringGentle)
                                    dock?.sheetOffset = 0f
                                }
                            },
                            onVerticalDrag = { _, delta ->
                                val next = (dragY.value + delta).coerceAtLeast(0f)
                                dock?.sheetOffset = next
                                scope.launch { dragY.snapTo(next) }
                            }
                        )
                    }
                }
        ) {
            var posterLyricsMode by remember(state.settings.playerStyle) {
                mutableStateOf(state.settings.playerStyle == PlayerStyle.LYRICS_POSTER)
            }

            AnimatedContent(
                targetState = state.settings.playerStyle,
                transitionSpec = { fadeIn(tween(260)).togetherWith(fadeOut(tween(180))) },
                label = "playerThemeHost"
            ) { style ->
                when (style) {
                    PlayerStyle.CLASSIC -> {
                        BitChordPlayerScreen(
                            track = track,
                            state = state,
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
                    }
                    PlayerStyle.POSTER, PlayerStyle.LYRICS_POSTER -> {
                        PosterPlayerTheme(
                            track = track,
                            state = state,
                            showLyrics = posterLyricsMode,
                            onDismiss = onDismiss,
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
                                    onDismiss = onDismiss,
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
                            onDismiss = onDismiss,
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
                }
            }
        }
    }
}
