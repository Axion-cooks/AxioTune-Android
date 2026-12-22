package com.axiotune.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.axiotune.app.model.PlayerStyle
import com.axiotune.app.model.RepeatMode
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.ArtworkFlightController
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioLikeButton
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.AxioPlayPauseGlyph
import com.axiotune.app.ui.components.AxioSkipButton
import com.axiotune.app.ui.components.LocalArtworkFlight
import com.axiotune.app.ui.components.ThinSlider
import com.axiotune.app.ui.components.artworkFlightSlot
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.screens.players.HorizonPlayerTheme
import com.axiotune.app.ui.screens.players.PosterPlayerTheme
import com.axiotune.app.ui.screens.players.Stage3DPlayerTheme
import com.axiotune.app.ui.theme.AxioColors
import com.axiotune.app.ui.theme.formatTime
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Exact Clean Home HTML Mini Player geometry:
 * 60dp height, 16dp corner radius (rounded rectangle), 44dp art (6dp radius), 8dp horizontal margin.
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
    val flight = LocalArtworkFlight.current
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
            .springClickable(pressedScale = 0.975f) {
                flight?.rememberOrigin(ArtworkFlightController.MINI_ART_KEY, track.coverUrl)
                onOpen()
            }
            .padding(start = 8.dp, end = 6.dp)
    ) {
        AsyncImage(
            model = track.coverUrl,
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(44.dp)
                .artworkFlightSlot(ArtworkFlightController.MINI_ART_KEY, 6f, track.coverUrl)
                .clip(RoundedCornerShape(6.dp))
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
                .size(44.dp)
                .springClickable(pressedScale = 0.86f, onClick = onPlayPause)
        ) {
            if (isBuffering) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            } else {
                AxioPlayPauseGlyph(isPlaying = isPlaying, tint = Color.White, size = 21.dp)
            }
        }
        AxioSkipButton(
            previous = false,
            tint = Color.White,
            iconSize = 22.dp,
            buttonSize = 44.dp,
            onClick = onNext
        )
    }
}

@Composable
fun FullPlayerOverlay(
    visible: Boolean,
    lyricsOpen: Boolean,
    state: PlayerUiState,
    onDismiss: (dragOffsetY: Float) -> Unit,
    onToggleLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenMore: (Track) -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleLike: (Track) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSelectLyricSource: (Int) -> Unit,
    onAdjustLyricsOffset: (Long) -> Unit
) {
    val track = state.currentTrack ?: return
    val scope = rememberCoroutineScope()
    val dragY = remember { Animatable(0f) }
    var posterLyricsMode by remember(state.settings.playerStyle) {
        mutableStateOf(state.settings.playerStyle == PlayerStyle.LYRICS_POSTER)
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(240, easing = AxioMotion.EaseOut)),
        exit = fadeOut(tween(210, easing = AxioMotion.EaseIn))
    ) {
        val bgAlpha = (1f - (dragY.value / 720f)).coerceIn(0.35f, 1f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, dragY.value.roundToInt()) }
                .graphicsLayer { alpha = bgAlpha }
                .background(AxioColors.PlayerBg)
                .pointerInput(lyricsOpen) {
                    if (!lyricsOpen) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dragY.value > 180f) {
                                    val y = dragY.value
                                    onDismiss(y)
                                    scope.launch { dragY.snapTo(0f) }
                                } else {
                                    scope.launch { dragY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 420f)) }
                                }
                            },
                            onDragCancel = { scope.launch { dragY.animateTo(0f, AxioMotion.SpringGentle) } },
                            onVerticalDrag = { _, delta ->
                                scope.launch { dragY.snapTo((dragY.value + delta).coerceAtLeast(0f)) }
                            }
                        )
                    }
                }
        ) {
            AnimatedContent(
                targetState = state.settings.playerStyle,
                transitionSpec = { fadeIn(tween(260)).togetherWith(fadeOut(tween(180))) },
                label = "playerThemeHost"
            ) { style ->
                when (style) {
                    PlayerStyle.POSTER, PlayerStyle.LYRICS_POSTER -> {
                        PosterPlayerTheme(
                            track = track,
                            state = state,
                            showLyrics = posterLyricsMode,
                            onDismiss = { onDismiss(0f) },
                            onToggleLyricsMode = { posterLyricsMode = !posterLyricsMode },
                            onOpenQueue = onOpenQueue,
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
                                    onOpenQueue = onOpenQueue,
                                    onOpenMore = onOpenMore,
                                    onPlayPause = onPlayPause,
                                    onNext = onNext,
                                    onPrev = onPrev,
                                    onSeek = onSeek
                                )
                            }
                            AnimatedVisibility(visible = lyricsOpen, enter = fadeIn(tween(240)), exit = fadeOut(tween(160))) {
                                Box(Modifier.fillMaxSize().background(Color(0xE00D0C22))) {
                                    LyricsOverlay(track, state, onToggleLyrics, onNext, onSeek, onOpenQueue, onSelectLyricSource, onAdjustLyricsOffset)
                                }
                            }
                        }
                    }
                    PlayerStyle.STAGE_3D -> {
                        Stage3DPlayerTheme(
                            track = track,
                            state = state,
                            onDismiss = { onDismiss(0f) },
                            onOpenQueue = onOpenQueue,
                            onOpenMore = onOpenMore,
                            onPlayPause = onPlayPause,
                            onNext = onNext,
                            onPrev = onPrev,
                            onSeek = onSeek
                        )
                    }
                    PlayerStyle.CLASSIC -> {
                        BitChordClassicPlayer(
                            track = track,
                            lyricsOpen = lyricsOpen,
                            state = state,
                            onToggleLyrics = onToggleLyrics,
                            onOpenQueue = onOpenQueue,
                            onOpenMore = onOpenMore,
                            onPlayPause = onPlayPause,
                            onNext = onNext,
                            onPrev = onPrev,
                            onSeek = onSeek,
                            onToggleLike = onToggleLike,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                            onSelectLyricSource = onSelectLyricSource,
                            onAdjustLyricsOffset = onAdjustLyricsOffset
                        )
                    }
                }
            }
        }
    }
}

/**
 * Exact BitChord portrait Now Playing screen geometry:
 * - No top handle bar line
 * - 24dp horizontal pad, 14dp art corners, 20dp art-to-title gap
 * - TransportRow with SpaceAround, 74dp/92dp morphing Play/Pause, 42dp/58dp conveyor Skip
 * - Bottom row: Lyrics | Shuffle/Repeat pill | Queue
 */
@Composable
private fun BitChordClassicPlayer(
    track: Track,
    lyricsOpen: Boolean,
    state: PlayerUiState,
    onToggleLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenMore: (Track) -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleLike: (Track) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSelectLyricSource: (Int) -> Unit,
    onAdjustLyricsOffset: (Long) -> Unit
) {
    val brightness = state.settings.backdropBrightness
    Box(modifier = Modifier.fillMaxSize()) {
        // Cross-fading ambient artwork backdrop
        Crossfade(
            targetState = track.coverUrl,
            animationSpec = tween(480, easing = AxioMotion.EaseOut),
            label = "bcBg"
        ) { url ->
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(1.26f)
                    .let { if (state.settings.ambientBlur) it.blur(54.dp) else it }
                    .alpha(brightness)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.22f),
                            Color.Black.copy(alpha = 0.42f),
                            Color.Black.copy(alpha = 0.78f)
                        )
                    )
                )
        )

        AnimatedVisibility(
            visible = !lyricsOpen,
            enter = fadeIn(tween(240, easing = AxioMotion.EaseOut)),
            exit = fadeOut(tween(160, easing = AxioMotion.EaseIn))
        ) {
            val isLiked = state.likes.any { it.id == track.id }
            val progress = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
            val artScale by animateFloatAsState(
                targetValue = if (state.isPlaying) 1f else 0.89f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessLow),
                label = "bcArtScale"
            )
            val shuffleTint by animateColorAsState(if (state.shuffle) AxioColors.Accent else Color.White.copy(alpha = 0.72f), tween(200), label = "shT")
            val repeatTint by animateColorAsState(if (state.repeatMode != RepeatMode.OFF) AxioColors.Accent else Color.White.copy(alpha = 0.72f), tween(200), label = "rpT")

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Heroic square album art (BitChord 14dp corners, 8dp top pad)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(top = 8.dp, bottom = 20.dp)
                ) {
                    AsyncImage(
                        model = track.coverUrl,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .scale(artScale)
                            .shadow(28.dp, RoundedCornerShape(14.dp), ambientColor = Color.Black, spotColor = Color.Black)
                            .artworkFlightSlot(
                                slotKey = ArtworkFlightController.PLAYER_ART_KEY,
                                cornerDp = 14f,
                                coverUrl = track.coverUrl,
                                isDestination = true
                            )
                            .clip(RoundedCornerShape(14.dp))
                            .background(AxioColors.SurfaceHigh)
                    )
                }

                // Bottom deck: SongInfo -> ThinSlider -> SpaceAround TransportRow -> Bottom row
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        AnimatedContent(
                            targetState = track,
                            transitionSpec = {
                                (fadeIn(tween(240, easing = AxioMotion.EaseOut)) +
                                    slideInHorizontally(tween(280, easing = AxioMotion.EaseOut)) { it / 6 })
                                    .togetherWith(
                                        fadeOut(tween(150)) +
                                            slideOutHorizontally(tween(220, easing = AxioMotion.EaseIn)) { -it / 6 }
                                    )
                            },
                            label = "bcInfo",
                            modifier = Modifier.weight(1f)
                        ) { cur ->
                            Column {
                                Text(cur.title, color = Color.White, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(cur.artist, color = Color.White.copy(alpha = 0.68f), fontSize = 18.sp, lineHeight = 23.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        AxioLikeButton(isLiked = isLiked, onClick = { onToggleLike(track) })
                        Spacer(Modifier.width(8.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .springClickable(pressedScale = 0.88f) { onOpenMore(track) }
                        ) {
                            Icon(AxioIcons.More, contentDescription = "More", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    ThinSlider(value = progress, onSeek = { f -> onSeek((f * state.durationMs).toLong()) })
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(formatTime(state.positionMs), color = Color.White.copy(alpha = 0.60f), fontSize = 12.sp)
                        if (state.streamBitrateKbps > 0) {
                            Text("${state.streamBitrateKbps} kbps AAC", color = Color.White.copy(alpha = 0.44f), fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
                        }
                        Text("-${formatTime((state.durationMs - state.positionMs).coerceAtLeast(0L))}", color = Color.White.copy(alpha = 0.60f), fontSize = 12.sp)
                    }

                    Spacer(Modifier.height(14.dp))
                    // Exact BitChord TransportRow: SpaceAround, 92dp Play target (74dp glyph)
                    Row(
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AxioSkipButton(previous = true, tint = Color.White, iconSize = 40.dp, buttonSize = 58.dp, onClick = onPrev)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(92.dp)
                                .springClickable(pressedScale = 0.88f, onClick = onPlayPause)
                        ) {
                            if (state.isBuffering) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(38.dp))
                            } else {
                                AxioPlayPauseGlyph(isPlaying = state.isPlaying, tint = Color.White, size = 50.dp)
                            }
                        }
                        AxioSkipButton(previous = false, tint = Color.White, iconSize = 40.dp, buttonSize = 58.dp, onClick = onNext)
                    }

                    Spacer(Modifier.height(12.dp))
                    // Bottom row: Lyrics | Shuffle/Repeat pill | Queue
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(44.dp).springClickable(pressedScale = 0.86f, onClick = onToggleLyrics)
                        ) {
                            Icon(AxioIcons.Lyrics, contentDescription = "Lyrics", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(23.dp))
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .height(40.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                                .padding(horizontal = 8.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(34.dp).springClickable(pressedScale = 0.84f, onClick = onToggleShuffle)
                            ) {
                                Icon(AxioIcons.Shuffle, contentDescription = "Shuffle", tint = shuffleTint, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(34.dp).springClickable(pressedScale = 0.84f, onClick = onCycleRepeat)
                            ) {
                                Icon(AxioIcons.Repeat, contentDescription = "Repeat", tint = repeatTint, modifier = Modifier.size(18.dp))
                            }
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(44.dp).springClickable(pressedScale = 0.86f, onClick = onOpenQueue)
                        ) {
                            Icon(AxioIcons.Queue, contentDescription = "Queue", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(23.dp))
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = lyricsOpen,
            enter = fadeIn(tween(240, easing = AxioMotion.EaseOut)),
            exit = fadeOut(tween(160, easing = AxioMotion.EaseIn))
        ) {
            LyricsOverlay(
                track = track,
                state = state,
                onClose = onToggleLyrics,
                onNext = onNext,
                onSeek = onSeek,
                onOpenQueue = onOpenQueue,
                onSelectSource = onSelectLyricSource,
                onAdjustOffset = onAdjustLyricsOffset
            )
        }
    }
}
