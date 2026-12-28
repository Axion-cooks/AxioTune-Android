package com.axiotune.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.axiotune.app.model.LyricLine
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.AxioSkipButton
import com.axiotune.app.ui.components.ThinSlider
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.screens.players.DevanagariRomanizer
import com.axiotune.app.ui.screens.players.LyricWordWrapLayout
import com.axiotune.app.ui.screens.players.groupDesktopLineWords
import com.axiotune.app.ui.screens.players.hasComplexScript
import com.axiotune.app.ui.screens.players.resolveLyricTextStyle
import com.axiotune.app.ui.theme.AxioFontFamily
import com.axiotune.app.ui.theme.LyricsBoldFontFamily
import com.axiotune.app.ui.theme.formatTime

/**
 * Apple Music–inspired synced lyrics overlay matching AxioTune mobile geometry:
 * - Tight top header: 2dp-corner shared poster + title/artist + conveyor Next button
 * - Smooth word-by-word animated lyrics (opacity sweep + BitChord held-note subtle lift/glow)
 * - Bottom dock: long knobless ThinSlider (left) + Queue, merged Options, Back (right)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LyricsOverlay(
    track: Track,
    state: PlayerUiState,
    onClose: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onOpenQueue: () -> Unit,
    onSelectSource: (Int) -> Unit,
    onAdjustOffset: (Long) -> Unit,
    onNotify: (String) -> Unit = {}
) {
    var optionsOpen by remember { mutableStateOf(false) }
    var shareLineIdx by remember { mutableStateOf<Int?>(null) }
    BackHandler(enabled = optionsOpen || shareLineIdx != null) {
        if (shareLineIdx != null) shareLineIdx = null else optionsOpen = false
    }
    val view = LocalView.current
    DisposableEffect(state.settings.keepScreenOnLyrics) {
        if (state.settings.keepScreenOnLyrics) view.keepScreenOn = true
        onDispose { if (state.settings.keepScreenOnLyrics) view.keepScreenOn = false }
    }
    val source = state.lyricsSources.getOrNull(state.selectedLyricIndex)
    val lines = source?.lines.orEmpty()
    val builtInLeadMs = when (source?.type) {
        "word_synced" -> 150L
        "line_synced" -> 115L
        else -> 0L
    }
    val anchorPosMs = (state.positionMs + state.lyricsOffsetMs + builtInLeadMs).coerceAtLeast(0L)
    val anchorPosRef = remember { mutableLongStateOf(anchorPosMs) }
    val anchorWallRef = remember { mutableLongStateOf(System.nanoTime()) }
    val frameClockMs = remember { mutableDoubleStateOf(anchorPosMs.toDouble()) }
    LaunchedEffect(anchorPosMs) {
        if (anchorPosMs != anchorPosRef.longValue) {
            anchorPosRef.longValue = anchorPosMs
            anchorWallRef.longValue = System.nanoTime()
            if (!state.isPlaying) {
                frameClockMs.doubleValue = anchorPosMs.toDouble()
            }
        }
    }
    LaunchedEffect(state.isPlaying, lines) {
        frameClockMs.doubleValue = anchorPosRef.longValue.toDouble()
        if (!state.isPlaying || lines.isEmpty()) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                val dtMs = if (lastNs == 0L) 0.0 else ((frameNs - lastNs) / 1_000_000.0).coerceIn(0.0, 50.0)
                lastNs = frameNs
                val elapsedAnchorMs = ((frameNs - anchorWallRef.longValue) / 1_000_000.0).coerceIn(0.0, 350.0)
                val target = anchorPosRef.longValue + elapsedAnchorMs
                val predicted = frameClockMs.doubleValue + dtMs
                val drift = target - predicted
                frameClockMs.doubleValue = if (kotlin.math.abs(drift) > 250.0) target else predicted + drift * 0.14
            }
        }
    }
    val activeIdx by remember(lines) {
        derivedStateOf {
            if (lines.isEmpty()) -1 else lines.indexOfLast { frameClockMs.doubleValue >= it.startMs }
        }
    }
    val listState = rememberLazyListState()
    val scrollEase = remember { CubicBezierEasing(0.32f, 0.0f, 0.16f, 1.0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Tight header: shared 2dp-corner poster + sliding title/artist + Next button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 16.dp, top = 6.dp, bottom = 8.dp)
            ) {
                AsyncImage(
                    model = track.coverUrl,
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
                Spacer(Modifier.width(12.dp))
                AnimatedContent(
                    targetState = track,
                    transitionSpec = {
                        (fadeIn(tween(220, easing = AxioMotion.EaseOut)) +
                            slideInHorizontally(tween(240, easing = AxioMotion.EaseOut)) { it / 5 })
                            .togetherWith(
                                fadeOut(tween(140)) +
                                    slideOutHorizontally(tween(200, easing = AxioMotion.EaseIn)) { -it / 5 }
                            )
                    },
                    label = "lyricsHeaderSong",
                    modifier = Modifier.weight(1f)
                ) { cur ->
                    Column {
                        Text(
                            text = cur.title,
                            color = Color.White,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = cur.artist,
                            color = Color.White.copy(alpha = 0.64f),
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (lines.isNotEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .springClickable(pressedScale = 0.88f) {
                                shareLineIdx = activeIdx.coerceIn(0, lines.lastIndex)
                            }
                    ) {
                        Icon(AxioIcons.More, contentDescription = "Share or copy lyrics", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                ) {
                    AxioSkipButton(
                        previous = false,
                        tint = Color.White,
                        iconSize = 18.dp,
                        buttonSize = 36.dp,
                        onClick = onNext
                    )
                }
            }

            // Lyrics viewport
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable(enabled = optionsOpen) { optionsOpen = false }
            ) {
                val topAnchorDp = (maxHeight * 0.22f).coerceIn(56.dp, 132.dp)
                val bottomPadDp = (maxHeight * 0.58f).coerceAtLeast(160.dp)

                LaunchedEffect(activeIdx, lines) {
                    if (activeIdx >= 0 && lines.isNotEmpty() && !listState.isScrollInProgress) {
                        val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIdx }
                        if (visible != null) {
                            val delta = visible.offset.toFloat()
                            val blockedByEdge = (delta < 0f && !listState.canScrollBackward) ||
                                (delta > 0f && !listState.canScrollForward)
                            if (kotlin.math.abs(delta) > 3f && !blockedByEdge) {
                                listState.animateScrollBy(
                                    value = delta,
                                    animationSpec = tween(
                                        durationMillis = if (state.settings.reduceMotion) 0 else 760,
                                        easing = scrollEase
                                    )
                                )
                            }
                        } else {
                            listState.animateScrollToItem(activeIdx, scrollOffset = 0)
                        }
                    }
                }

                when {
                    state.lyricsLoading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                        }
                    }
                    lines.isNotEmpty() -> {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = topAnchorDp, bottom = bottomPadDp),
                            verticalArrangement = Arrangement.spacedBy((20f * state.settings.lyricsLineSpacing.coerceIn(0.6f, 2.0f)).dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(lines, key = { i, l -> "${i}_${l.startMs}" }) { idx, line ->
                                LyricLineView(
                                    line = line,
                                    isActive = idx == activeIdx,
                                    nowMsProvider = { frameClockMs.doubleValue.toLong() },
                                    fontSizeSp = state.settings.lyricsFontSize,
                                    boldFont = state.settings.lyricsBoldFont,
                                    enableGlow = state.settings.showLyricsGlow,
                                    centered = state.settings.lyricsCentered,
                                    romanize = state.settings.lyricsRomanize,
                                    onTap = { onSeek((line.startMs - state.lyricsOffsetMs - builtInLeadMs).coerceAtLeast(0L)) },
                                    onLongPress = { shareLineIdx = idx }
                                )
                            }
                        }
                    }
                    source != null && source.plainText.isNotBlank() -> {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 36.dp, bottom = 120.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item {
                                val plainBold = state.settings.lyricsBoldFont
                                Text(
                                    text = source.plainText,
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontFamily = if (plainBold) LyricsBoldFontFamily else AxioFontFamily,
                                    fontSize = 23.sp,
                                    lineHeight = if (plainBold) 28.sp else 34.sp,
                                    letterSpacing = if (plainBold) (-0.026f * 23f).sp else 0.sp,
                                    fontWeight = if (plainBold) FontWeight.ExtraBold else FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    else -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No lyrics found for this track", color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp)
                        }
                    }
                }
            }

            // Bottom dock: long progress bar (left) + Queue, Options, Back (right)
            val progress = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    ThinSlider(
                        value = progress,
                        onSeek = { frac -> onSeek((frac * state.durationMs).toLong()) },
                        restHeight = 4.dp,
                        activeHeight = 7.dp
                    )
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(formatTime(state.positionMs), color = Color.White.copy(alpha = 0.56f), fontSize = 10.5.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                        Text("-${formatTime((state.durationMs - state.positionMs).coerceAtLeast(0L))}", color = Color.White.copy(alpha = 0.56f), fontSize = 10.5.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DockCircleButton(AxioIcons.Queue, "Queue", onOpenQueue)
                    DockCircleButton(AxioIcons.Sliders, "Lyrics options") { optionsOpen = !optionsOpen }
                    DockCircleButton(AxioIcons.Down, "Back", onClose)
                }
            }
        }

        // Combined Timing + Provider popover expanding smoothly from bottom-right dock button
        AnimatedVisibility(
            visible = optionsOpen,
            enter = fadeIn(tween(180, easing = AxioMotion.EaseOut)) +
                scaleIn(
                    animationSpec = tween(220, easing = AxioMotion.EaseOut),
                    initialScale = 0.86f,
                    transformOrigin = TransformOrigin(1f, 1f)
                ),
            exit = fadeOut(tween(140)) +
                scaleOut(
                    animationSpec = tween(160, easing = AxioMotion.EaseIn),
                    targetScale = 0.9f,
                    transformOrigin = TransformOrigin(1f, 1f)
                ),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 68.dp)
        ) {
            Column(
                modifier = Modifier
                    .width(260.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xE618181C))
                    .border(0.5.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(18.dp))
                    .padding(12.dp)
            ) {
                Text("LYRICS TIMING", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OffsetChip("-0.5") { onAdjustOffset(-500L) }
                    OffsetChip("-0.1") { onAdjustOffset(-100L) }
                    val sec = state.lyricsOffsetMs / 1000.0
                    Text(
                        text = (if (sec > 0) "+" else "") + "%.1fs".format(sec),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.springClickable(pressedScale = 0.9f) { onAdjustOffset(0L) }
                    )
                    OffsetChip("+0.1") { onAdjustOffset(100L) }
                    OffsetChip("+0.5") { onAdjustOffset(500L) }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.14f), thickness = 0.5.dp, modifier = Modifier.padding(vertical = 10.dp))
                Text(
                    "LYRICS PROVIDER (${if (state.lyricsSources.isEmpty()) 0 else state.selectedLyricIndex + 1}/${state.lyricsSources.size})",
                    color = Color.White.copy(alpha = 0.5f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                if (state.lyricsSources.isEmpty()) {
                    Text("No alternate sources", color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                } else {
                    state.lyricsSources.forEachIndexed { i, src ->
                        val active = i == state.selectedLyricIndex
                        val tag = when (src.type) {
                            "word_synced" -> "Word"
                            "plain_text" -> "Plain"
                            else -> "Line"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                                .springClickable(pressedScale = 0.96f) {
                                    onSelectSource(i)
                                    optionsOpen = false
                                }
                                .padding(horizontal = 10.dp, vertical = 9.dp)
                        ) {
                            Text(src.name, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(tag, color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        shareLineIdx?.let { initIdx ->
            if (lines.isNotEmpty()) {
                LyricShareDialog(
                    track = track,
                    lines = lines,
                    initialIndex = initIdx.coerceIn(0, lines.lastIndex),
                    romanize = state.settings.lyricsRomanize,
                    onDismiss = { shareLineIdx = null },
                    onNotify = onNotify
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun LyricLineView(
    line: LyricLine,
    isActive: Boolean,
    nowMsProvider: () -> Long,
    fontSizeSp: Float,
    boldFont: Boolean,
    enableGlow: Boolean,
    centered: Boolean = false,
    romanize: Boolean = false,
    onTap: () -> Unit,
    onLongPress: () -> Unit = {}
) {
    val lineAlpha by animateFloatAsState(
        targetValue = if (isActive) 1f else 0.38f,
        animationSpec = tween(240, easing = AxioMotion.EaseOut),
        label = "lineAlpha"
    )
    val lineScale by animateFloatAsState(
        targetValue = if (isActive) 1f else 0.972f,
        animationSpec = tween(280, easing = AxioMotion.EaseOut),
        label = "lineScale"
    )
    val romanized = remember(line.text, romanize) {
        if (romanize && !line.isInstrumental && DevanagariRomanizer.containsDevanagari(line.text)) {
            DevanagariRomanizer.romanize(line.text)
        } else ""
    }
    val lineMod = Modifier
        .fillMaxWidth()
        .graphicsLayer {
            alpha = lineAlpha
            scaleX = lineScale
            scaleY = lineScale
            transformOrigin = TransformOrigin(if (centered) 0.5f else 0f, 0.5f)
        }
        .combinedClickable(onClick = onTap, onLongClick = onLongPress)

    val groupedWords = remember(line) { groupDesktopLineWords(line).first }
    val baseStyle = remember(fontSizeSp, boldFont) {
        TextStyle(
            fontFamily = if (boldFont) LyricsBoldFontFamily else AxioFontFamily,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * if (boldFont) 1.20f else 1.40f).sp,
            letterSpacing = if (boldFont) (-0.025f * fontSizeSp).sp else 0.sp,
            fontWeight = if (boldFont) FontWeight.ExtraBold else FontWeight.Bold
        )
    }
    if (groupedWords.isNotEmpty() && isActive) {
        Column(horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start, modifier = lineMod) {
        LyricWordWrapLayout(
            horizontalGap = (fontSizeSp * 0.25f).dp,
            verticalGap = (fontSizeSp * 0.14f).dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            groupedWords.forEach { w ->
                val durF = (w.endMs - w.startMs).coerceAtLeast(120L).toFloat()
                val isComplex = remember(w.fullText) { hasComplexScript(w.fullText) }
                val wordBaseStyle = remember(w.fullText, baseStyle) { resolveLyricTextStyle(w.fullText, baseStyle) }
                val isLong = enableGlow && durF >= 1500f
                val litStyle = if (isLong) {
                    wordBaseStyle.copy(
                        shadow = Shadow(
                            color = Color.White.copy(alpha = 0.52f),
                            offset = Offset.Zero,
                            blurRadius = fontSizeSp * 0.40f
                        )
                    )
                } else wordBaseStyle
                // Unified continuous sub-pixel horizontal gradient sweep matching AxioDesktopLyricsPanel
                Box {
                    Text(
                        text = w.fullText,
                        color = Color.White.copy(alpha = 0.34f),
                        maxLines = if (isComplex) Int.MAX_VALUE else 1,
                        softWrap = isComplex,
                        overflow = TextOverflow.Visible,
                        style = wordBaseStyle
                    )
                    Text(
                        text = w.fullText,
                        color = Color.White,
                        maxLines = if (isComplex) Int.MAX_VALUE else 1,
                        softWrap = isComplex,
                        overflow = TextOverflow.Visible,
                        style = litStyle,
                        modifier = Modifier
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                val width = size.width
                                val height = size.height
                                if (width <= 0f || height <= 0f) return@drawWithContent
                                val elapsed = (nowMsProvider() - w.startMs).toFloat()
                                val lead = durF * 0.1f
                                val swipeDur = maxOf(durF * 1.6f, 180f)
                                val t = ((elapsed + lead) / swipeDur).coerceIn(0f, 1f)
                                if (t <= 0f) return@drawWithContent
                                val solidX = (-0.20f + 1.552f * t) * width
                                val fadeX = (-0.10f + 1.672f * t) * width
                                if (fadeX <= 0f) return@drawWithContent
                                if (solidX >= width) {
                                    drawContent()
                                    return@drawWithContent
                                }
                                val padY = 8.dp.toPx()
                                val clipRight = fadeX.coerceIn(1f, width + padY)
                                clipRect(left = -padY, top = -padY, right = clipRight, bottom = height + padY) {
                                    this@drawWithContent.drawContent()
                                    val rectLeft = solidX.coerceAtLeast(-padY)
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(Color.Black, Color.Transparent),
                                            startX = solidX,
                                            endX = fadeX.coerceAtLeast(solidX + 1f)
                                        ),
                                        topLeft = Offset(rectLeft, -padY),
                                        size = Size((clipRight - rectLeft + 1f).coerceAtLeast(1f), height + padY * 2f),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                            }
                    )
                }
            }
        }
        if (romanized.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = romanized,
                color = Color.White.copy(alpha = 0.68f),
                fontSize = (fontSizeSp * 0.56f).coerceAtLeast(13f).sp,
                fontWeight = FontWeight.Medium,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
        }
        }
    } else {
        Column(horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start, modifier = lineMod) {
            Text(
                text = if (line.isInstrumental) "• • •" else line.text,
                color = Color.White,
                fontSize = fontSizeSp.sp,
                lineHeight = (fontSizeSp + 7f).sp,
                fontWeight = FontWeight.Bold,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
            if (romanized.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = romanized,
                    color = Color.White.copy(alpha = 0.60f),
                    fontSize = (fontSizeSp * 0.54f).coerceAtLeast(12.5f).sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun DockCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color(0x8F18181C))
            .border(0.5.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            .springClickable(pressedScale = 0.86f, onClick = onClick)
    ) {
        Icon(icon, contentDescription = label, tint = Color.White.copy(alpha = 0.94f), modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun OffsetChip(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .springClickable(pressedScale = 0.90f, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Text(text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
