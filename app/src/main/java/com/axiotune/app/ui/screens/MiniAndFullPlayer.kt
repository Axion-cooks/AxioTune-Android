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
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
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
import com.axiotune.app.ui.theme.AxioColors
import com.axiotune.app.ui.theme.formatTime
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * BitChord-spec floating slim pill mini player (56dp height) with shared artwork slot
 * and morphing play/pause + conveyor skip controls.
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
            .padding(horizontal = 12.dp)
            .height(56.dp)
            .clip(CircleShape)
            .background(Color(0xD91C1C20))
            .border(0.5.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .springClickable(pressedScale = 0.97f) {
                flight?.rememberOrigin(ArtworkFlightController.MINI_ART_KEY, track.coverUrl)
                onOpen()
            }
            .padding(horizontal = 10.dp)
    ) {
        AsyncImage(
            model = track.coverUrl,
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(40.dp)
                .artworkFlightSlot(ArtworkFlightController.MINI_ART_KEY, 8f, track.coverUrl)
                .clip(RoundedCornerShape(8.dp))
                .background(AxioColors.SurfaceHigh)
        )
        Spacer(Modifier.width(10.dp))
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
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .springClickable(pressedScale = 0.86f, onClick = onPlayPause)
        ) {
            if (isBuffering) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            } else {
                AxioPlayPauseGlyph(isPlaying = isPlaying, tint = Color.White, size = 20.dp)
            }
        }
        AxioSkipButton(
            previous = false,
            tint = Color.White,
            iconSize = 20.dp,
            buttonSize = 40.dp,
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
                                    scope.launch {
                                        dragY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 420f))
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch { dragY.animateTo(0f, AxioMotion.SpringGentle) }
                            },
                            onVerticalDrag = { _, delta ->
                                scope.launch { dragY.snapTo((dragY.value + delta).coerceAtLeast(0f)) }
                            }
                        )
                    }
                }
        ) {
            // Smooth cross-fading ambient blurred album-art backdrop
            Crossfade(
                targetState = track.coverUrl,
                animationSpec = tween(480, easing = AxioMotion.EaseOut),
                label = "playerBg"
            ) { url ->
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .scale(1.25f)
                        .blur(48.dp)
                        .alpha(0.55f)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.25f),
                                Color.Black.copy(alpha = 0.45f),
                                Color.Black.copy(alpha = 0.78f)
                            )
                        )
                    )
            )

            // Main player controls (clean fade when switching to/from lyrics)
            AnimatedVisibility(
                visible = !lyricsOpen,
                enter = fadeIn(tween(260, easing = AxioMotion.EaseOut)),
                exit = fadeOut(tween(170, easing = AxioMotion.EaseIn))
            ) {
                val isLiked = state.likes.any { it.id == track.id }
                val progress = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
                val artScale by animateFloatAsState(
                    targetValue = if (state.isPlaying) 1f else 0.90f,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessLow),
                    label = "artScale"
                )
                val shuffleTint by animateColorAsState(
                    if (state.shuffle) AxioColors.Accent else Color.White.copy(alpha = 0.72f),
                    tween(200),
                    label = "shuffleTint"
                )
                val repeatTint by animateColorAsState(
                    if (state.repeatMode != RepeatMode.OFF) AxioColors.Accent else Color.White.copy(alpha = 0.72f),
                    tween(200),
                    label = "repeatTint"
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Animated style switch (Classic <-> Poster)
                    AnimatedContent(
                        targetState = state.playerStyle,
                        transitionSpec = {
                            (fadeIn(tween(260, easing = AxioMotion.EaseOut)) +
                                scaleIn(tween(280, easing = AxioMotion.EaseOut), initialScale = 0.95f))
                                .togetherWith(fadeOut(tween(160)))
                        },
                        label = "playerStyle",
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) { style ->
                        if (style == PlayerStyle.POSTER) {
                            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                                Text(
                                    text = track.title.uppercase(),
                                    color = Color.White,
                                    fontSize = 38.sp,
                                    lineHeight = 38.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(18.dp))
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    AsyncImage(
                                        model = track.coverUrl,
                                        contentDescription = track.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(96.dp)
                                            .artworkFlightSlot(
                                                slotKey = ArtworkFlightController.PLAYER_ART_KEY,
                                                cornerDp = 10f,
                                                coverUrl = track.coverUrl,
                                                isDestination = true
                                            )
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(track.artist, color = Color.White.copy(alpha = 0.88f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Spacer(Modifier.height(4.dp))
                                        Text(if (track.isOffline) "Saved Offline" else "AxioTune", color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp)
                                    }
                                }
                            }
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                AsyncImage(
                                    model = track.coverUrl,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .scale(artScale)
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
                        }
                    }

                    Column {
                        // Title + Artist (BitChord SongInfo-style slide) + Like pop + More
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
                                label = "songInfo",
                                modifier = Modifier.weight(1f)
                            ) { cur ->
                                Column {
                                    Text(cur.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(cur.artist, color = Color.White.copy(alpha = 0.68f), fontSize = 16.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

                        Spacer(Modifier.height(18.dp))
                        ThinSlider(value = progress, onSeek = { f -> onSeek((f * state.durationMs).toLong()) })
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(formatTime(state.positionMs), color = Color.White.copy(alpha = 0.58f), fontSize = 12.sp)
                            Text("-${formatTime((state.durationMs - state.positionMs).coerceAtLeast(0L))}", color = Color.White.copy(alpha = 0.58f), fontSize = 12.sp)
                        }

                        Spacer(Modifier.height(18.dp))
                        // 3-button BitChord transport row
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            AxioSkipButton(
                                previous = true,
                                tint = Color.White,
                                iconSize = 34.dp,
                                buttonSize = 58.dp,
                                onClick = onPrev
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(74.dp)
                                    .springClickable(pressedScale = 0.88f, onClick = onPlayPause)
                            ) {
                                if (state.isBuffering) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
                                } else {
                                    AxioPlayPauseGlyph(isPlaying = state.isPlaying, tint = Color.White, size = 44.dp)
                                }
                            }
                            AxioSkipButton(
                                previous = false,
                                tint = Color.White,
                                iconSize = 34.dp,
                                buttonSize = 58.dp,
                                onClick = onNext
                            )
                        }

                        Spacer(Modifier.height(16.dp))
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

            // Lyrics Overlay (smooth cross-fade while poster glides up/down via ArtworkFlight)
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
}
