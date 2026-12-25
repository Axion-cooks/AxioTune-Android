package com.axiotune.app.ui.screens.players

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.axiotune.app.model.RepeatMode
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioPlayPauseGlyph
import com.axiotune.app.ui.components.AxioSkipButton
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.theme.formatTime
import kotlin.math.abs

private data class PosterPalette(val bg: Color, val ink: Color)

private val posterPalettes = listOf(
    PosterPalette(Color(0xFF2340C8), Color(0xFFEEF1FF)),
    PosterPalette(Color(0xFFDBE64C), Color(0xFF17220F)),
    PosterPalette(Color(0xFFF4B6C6), Color(0xFF3D0B25)),
    PosterPalette(Color(0xFF19382E), Color(0xFFE8F4E5)),
    PosterPalette(Color(0xFF2B1B18), Color(0xFFF6DFCA)),
    PosterPalette(Color(0xFF3B2163), Color(0xFFF5EDFF))
)

/**
 * Exact implementation of both user-submitted printed poster themes:
 * - showLyrics = false -> "AxioTune — Now Playing"
 * - showLyrics = true  -> "AxioTune — Lyrics"
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PosterPlayerTheme(
    track: Track,
    state: PlayerUiState,
    showLyrics: Boolean,
    onDismiss: () -> Unit,
    onToggleLyricsMode: () -> Unit,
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
    val palette = posterPalettes[abs(track.id.hashCode()) % posterPalettes.size]
    val bg by animateColorAsState(palette.bg, tween(480), label = "posterBg")
    val ink by animateColorAsState(palette.ink, tween(480), label = "posterInk")
    val isLiked = state.likes.any { it.id == track.id }
    val progress = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    val trackNo = (state.queueIndex.coerceAtLeast(0) + 1)
    val trackTotal = state.queue.size.coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        // Top header matching HTML: Track X of Y  |  Queue, More, Close
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Track $trackNo of $trackTotal",
                color = ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.springClickable(pressedScale = 0.92f, onClick = onDismiss)
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "AxioTune",
                    color = ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = AxioIcons.Queue,
                    contentDescription = "Queue",
                    tint = ink,
                    modifier = Modifier.size(20.dp).springClickable(pressedScale = 0.86f, onClick = onOpenQueue)
                )
                Icon(
                    imageVector = AxioIcons.More,
                    contentDescription = "More",
                    tint = ink,
                    modifier = Modifier.size(20.dp).springClickable(pressedScale = 0.86f) { onOpenMore(track) }
                )
                Icon(
                    imageVector = AxioIcons.Down,
                    contentDescription = "Close",
                    tint = ink,
                    modifier = Modifier.size(20.dp).springClickable(pressedScale = 0.86f, onClick = onDismiss)
                )
            }
        }

        // Main center slot: Giant uppercase title OR big word-by-word lyrics
        AnimatedContent(
            targetState = showLyrics,
            transitionSpec = { fadeIn(tween(240)).togetherWith(fadeOut(tween(170))) },
            label = "posterCenter",
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { lyricsMode ->
            if (!lyricsMode) {
                // Giant editorial uppercase title filling the frame
                val words = remember(track.title) {
                    track.title.trim().split(Regex("\\s+")).take(4)
                }
                val longest = words.maxOfOrNull { it.length } ?: 6
                val fontSp = when {
                    longest >= 12 -> 42.sp
                    longest >= 9 -> 50.sp
                    longest >= 6 -> 60.sp
                    else -> 70.sp
                }
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxSize().padding(vertical = 10.dp)
                ) {
                    words.forEach { w ->
                        Text(
                            text = w.uppercase(),
                            color = ink,
                            fontSize = fontSp,
                            lineHeight = (fontSp.value * 0.90f).sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-1.5).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                // Big word-by-word lyrics with bottom fade mask
                val source = state.lyricsSources.getOrNull(state.selectedLyricIndex)
                val lines = source?.lines.orEmpty()
                val effectiveMs = (state.positionMs + state.lyricsOffsetMs).coerceAtLeast(0L)
                val activeIdx = remember(lines, effectiveMs) {
                    if (lines.isEmpty()) -1 else lines.indexOfLast { effectiveMs >= it.startMs }
                }
                val listState = rememberLazyListState()
                LaunchedEffect(activeIdx) {
                    if (activeIdx >= 0) listState.animateScrollToItem((activeIdx - 1).coerceAtLeast(0))
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 12.dp)
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(0f to Color.Black, 0.72f to Color.Black, 1f to Color.Transparent),
                                blendMode = BlendMode.DstIn
                            )
                        }
                ) {
                    when {
                        state.lyricsLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = ink, strokeWidth = 2.5.dp)
                        }
                        lines.isNotEmpty() -> {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                itemsIndexed(lines, key = { i, l -> "pl_${i}_${l.startMs}" }) { idx, line ->
                                    val active = idx == activeIdx
                                    val groupedWords = remember(line) { groupDesktopLineWords(line).first }
                                    if (active && groupedWords.isNotEmpty()) {
                                        LyricWordWrapLayout(
                                            horizontalGap = 6.dp,
                                            verticalGap = 2.dp,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onSeek((line.startMs - state.lyricsOffsetMs).coerceAtLeast(0L)) }
                                        ) {
                                            groupedWords.forEach { w ->
                                                val lit = effectiveMs >= w.startMs
                                                Text(
                                                    text = w.fullText,
                                                    color = ink.copy(alpha = if (lit) 1f else 0.28f),
                                                    fontSize = 30.sp,
                                                    lineHeight = 34.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    letterSpacing = (-0.5).sp,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Visible
                                                )
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = if (line.isInstrumental) "• • •" else line.text,
                                            color = ink.copy(alpha = if (active) 1f else 0.28f),
                                            fontSize = 30.sp,
                                            lineHeight = 34.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = (-0.5).sp,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onSeek((line.startMs - state.lyricsOffsetMs).coerceAtLeast(0L)) }
                                        )
                                    }
                                }
                            }
                        }
                        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No synced lyrics for this track", color = ink.copy(alpha = 0.65f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Credit row matching HTML: art (104dp / 56dp in lyrics) + artist + metadata + 1.5dp ink divider
        val artSize = if (showLyrics) 56.dp else 104.dp
        Row(
            verticalAlignment = if (showLyrics) Alignment.CenterVertically else Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = if (showLyrics) 12.dp else 18.dp)
        ) {
            AsyncImage(
                model = track.coverUrl,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(artSize)
                    .background(ink.copy(alpha = 0.12f))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(track.artist, color = ink, fontSize = 21.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!showLyrics) {
                    Spacer(Modifier.height(6.dp))
                    val detail = buildString {
                        if (track.isOffline) append("Saved offline • ")
                        if (state.streamBitrateKbps > 0) append("${state.streamBitrateKbps} kbps • ")
                        append("Direct stream")
                    }
                    Text(detail, color = ink.copy(alpha = 0.8f), fontSize = 13.5.sp)
                } else {
                    Text(track.title, color = ink.copy(alpha = 0.72f), fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        HorizontalDivider(color = ink, thickness = 1.5.dp)

        // Brutalist Poster seekbar (1.5dp track, 6dp filled bar, 4dp x 24dp tick thumb)
        PosterSeekBar(
            value = progress,
            ink = ink,
            onSeek = { f -> onSeek((f * state.durationMs).toLong()) }
        )
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(formatTime(state.positionMs), color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(formatTime(state.durationMs), color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }

        // Transport row: Prev | 88dp solid ink circle | Next
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp)
        ) {
            AxioSkipButton(previous = true, tint = ink, iconSize = 36.dp, buttonSize = 54.dp, onClick = onPrev)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(ink)
                    .springClickable(pressedScale = 0.90f, onClick = onPlayPause)
            ) {
                if (state.isBuffering) {
                    CircularProgressIndicator(color = bg, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
                } else {
                    AxioPlayPauseGlyph(isPlaying = state.isPlaying, tint = bg, size = 38.dp)
                }
            }
            AxioSkipButton(previous = false, tint = ink, iconSize = 36.dp, buttonSize = 54.dp, onClick = onNext)
        }

        // Bottom underline tabs matching HTML: Shuffle | Lyrics | Like | Repeat
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            PosterUnderlineTab("Shuffle", state.shuffle, ink, onToggleShuffle)
            PosterUnderlineTab("Lyrics", showLyrics, ink, onToggleLyricsMode)
            PosterUnderlineTab(if (isLiked) "Liked" else "Like", isLiked, ink) { onToggleLike(track) }
            PosterUnderlineTab(
                label = if (state.repeatMode == RepeatMode.ONE) "Repeat 1" else "Repeat",
                active = state.repeatMode != RepeatMode.OFF,
                ink = ink,
                onClick = onCycleRepeat
            )
        }
    }
}

@Composable
private fun PosterUnderlineTab(label: String, active: Boolean, ink: Color, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .springClickable(pressedScale = 0.90f, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        Text(label, color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(if (active) 38.dp else 0.dp)
                .height(2.dp)
                .background(if (active) ink else Color.Transparent)
        )
    }
}

@Composable
private fun PosterSeekBar(value: Float, ink: Color, onSeek: (Float) -> Unit) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    val latestOnSeek by rememberUpdatedState(onSeek)
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { off -> latestOnSeek((off.x / widthPx).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    latestOnSeek((change.position.x / widthPx).coerceIn(0f, 1f))
                }
            }
    ) {
        Box(Modifier.fillMaxWidth().height(1.5.dp).background(ink.copy(alpha = 0.55f)))
        Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).height(6.dp).background(ink))
        Box(
            modifier = Modifier
                .fillMaxWidth(value.coerceIn(0f, 1f))
                .height(24.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Box(Modifier.width(4.dp).height(24.dp).background(ink))
        }
    }
}
