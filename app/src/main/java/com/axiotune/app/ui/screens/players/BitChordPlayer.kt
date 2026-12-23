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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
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

private const val BC_CHROME_ALPHA = 0.73f
private val BC_THIN_WHITE = Color.White.copy(alpha = BC_CHROME_ALPHA)
private val BROWSER_LYRICS_EASE = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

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
        // 1. Ambient Backdrop dissolves smoothly when minimizing so zero screen flash occurs
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = backdropAlpha }
        ) {
            BitChordAmbientBackdrop(
                coverUrl = track.coverUrl,
                showFullBlur = panelOpen || !state.settings.ambientBlur,
                brightness = state.settings.backdropBrightness
            )
        }

        // 2. Full screen coordinate frame for smooth poster flight straight into MiniPlayer
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 10.dp)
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
            val controlsH = with(density) {
                if (measuredControlsPx > 0) measuredControlsPx.toDp() else 252.dp
            }
            val stageH = (totalH - controlsH - 6.dp).coerceAtLeast(220.dp)

            val headerH = 56.dp
            val thumbSize = 50.dp
            val artTitleGap = 22.dp
            val fullArt = minOf(maxW, (stageH - headerH - artTitleGap - 18.dp).coerceAtLeast(180.dp))
            val groupTop = (stageH - fullArt - artTitleGap - headerH).coerceAtLeast(0.dp) * 0.58f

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

                    Spacer(Modifier.height(22.dp))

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

                    Spacer(Modifier.height(24.dp))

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
                    Spacer(Modifier.height(18.dp))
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
 * Exact AxioTune Browser Lyrics View (`mobile_polish.css` + `style_mobile_fix_v4.css`):
 * - Active line centers smoothly in viewport so only a clean focus window of lines shows
 * - 28sp Bold typography, browser CubicBezier(0.22,1,0.36,1) scale/opacity/blur transition
 * - Liquid word-by-word horizontal wipe (100% white -> 45% future) + subtle active-word lift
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
    val activeIdx = remember(lines, effectiveMs) {
        if (lines.isEmpty()) -1 else lines.indexOfLast { effectiveMs >= it.startMs }
    }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val fontSizeSp = (state.settings.lyricsFontSize + 2f).coerceIn(25f, 34f)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewportPx = with(density) { maxHeight.toPx() }
        val centerOffsetPx = -(viewportPx * 0.30f).toInt()

        LaunchedEffect(activeIdx) {
            if (activeIdx >= 0 && lines.isNotEmpty()) {
                listState.animateScrollToItem(activeIdx, scrollOffset = centerOffsetPx)
            }
        }

        when {
            state.lyricsLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
            }
            lines.isNotEmpty() -> {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = 48.dp, bottom = 76.dp),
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
                        val targetAlpha = when {
                            isActive -> 1f
                            step == 1 -> 0.40f
                            step == 2 -> 0.30f
                            else -> 0.22f
                        }
                        val targetBlur = when {
                            state.settings.reduceMotion || isActive -> 0.dp
                            step == 1 -> 1.2.dp
                            else -> 2.0.dp
                        }
                        BrowserLyricRow(
                            line = line,
                            isActive = isActive,
                            isPassed = activeIdx >= 0 && idx < activeIdx,
                            targetAlpha = targetAlpha,
                            blurDp = targetBlur,
                            currentMs = effectiveMs,
                            fontSizeSp = fontSizeSp,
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

/**
 * Exact AxioTune Browser Lyric Line (`style_mobile_fix_v4.css` + `mobile_polish.css`):
 * - Browser CubicBezier(0.22,1,0.36,1) 460ms transition on opacity, scale (0.975 -> 1.0), blur
 * - Active line base at 45% white + smooth 20dp feathered liquid wipe to 100% #FFFFFF
 * - Subtle active-line vertical micro-lift + optional soft glow on held words (>= 480ms)
 */
@Composable
private fun BrowserLyricRow(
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
    val lineAlpha by animateFloatAsState(targetAlpha, tween(460, easing = BROWSER_LYRICS_EASE), label = "brAlpha")
    val lineScale by animateFloatAsState(if (isActive) 1f else 0.975f, tween(460, easing = BROWSER_LYRICS_EASE), label = "brScale")
    val activeLift by animateDpAsState(if (isActive) (-1.5).dp else 0.dp, tween(420, easing = BROWSER_LYRICS_EASE), label = "brLift")
    val textStyle = remember(fontSizeSp) {
        TextStyle(
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.35f).sp,
            letterSpacing = (-0.02f * fontSizeSp).sp,
            fontWeight = FontWeight.Bold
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
            color = if (isActive) Color.White else Color.White.copy(alpha = if (isPassed) 0.88f else 0.85f),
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
    val activeSpan = remember(line, wordSpans, currentMs) {
        val idx = line.words.indexOfFirst { w -> currentMs in w.startMs..w.endMs }
        if (idx >= 0 && idx < wordSpans.size) {
            val w = line.words[idx]
            val dur = (w.endMs - w.startMs).coerceAtLeast(1L)
            val p = ((currentMs - w.startMs).toFloat() / dur).coerceIn(0f, 1f)
            Triple(wordSpans[idx], p, dur)
        } else null
    }

    Box(modifier = rowMod) {
        // 1. Future-word 45% white base (`rgba(255,255,255,0.45)`)
        Text(
            text = line.text,
            color = Color.White.copy(alpha = 0.45f),
            style = textStyle,
            onTextLayout = { layout = it }
        )

        // 2. Soft held-word glow (only when held >= 480ms & enabled)
        if (enableGlow && activeSpan != null && activeSpan.third >= 480L) {
            val strength = (1f - abs(activeSpan.second * 2f - 1f)).coerceIn(0f, 1f) * 0.56f
            if (strength > 0.02f) {
                val span = activeSpan.first
                Text(
                    text = line.text,
                    color = Color.White,
                    style = textStyle,
                    modifier = Modifier
                        .graphicsLayer { alpha = strength }
                        .blur(10.dp, BlurredEdgeTreatment.Unbounded)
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
        }

        // 3. Smooth horizontal liquid fill to pure #FFFFFF (`--lrc-fill-smoothness: 20px`)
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
                    val featherMax = 20.dp.toPx()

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
                        val liftPx = if (cut) (-1.2).dp.toPx() else 0f
                        clipRect(left = clipL, top = top - 3.dp.toPx(), right = clipR, bottom = bottom) {
                            translate(top = liftPx) {
                                this@drawWithContent.drawContent()
                            }
                            if (feather > 1f) {
                                val grad = if (rtl) {
                                    Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = lead, endX = cutX)
                                } else {
                                    Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = cutX, endX = lead)
                                }
                                drawRect(
                                    brush = grad,
                                    topLeft = Offset(if (rtl) lead else cutX, top - 3.dp.toPx()),
                                    size = Size(feather, bottom - top + 3.dp.toPx()),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                        }
                    }
                }
        )
    }
}

private fun computeWordSpans(text: String, words: List<LyricWord>): List<IntRange> {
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
