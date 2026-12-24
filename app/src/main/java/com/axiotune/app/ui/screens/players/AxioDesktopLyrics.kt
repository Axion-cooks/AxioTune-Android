package com.axiotune.app.ui.screens.players

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axiotune.app.model.LyricLine
import com.axiotune.app.model.LyricWord
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.FrostedGlassBox
import com.axiotune.app.ui.components.springClickable
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sin

// Exact Desktop AxioTune `cinematic` preset curves from `braccato_unison_bundle.js`
private val DESKTOP_SCROLL_EASE = CubicBezierEasing(0.28f, 0.06f, 0.18f, 1f)
private val DESKTOP_LINE_EASE = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

// Exact Desktop AxioTune letter wave constants (`braccato_unison_bundle.js` `ea`, `gi`, `Xl`)
private const val SWIPE_START_FROM = -0.20f
private const val SWIPE_START_TO = 1.40f
private const val SWIPE_END_FROM = -0.10f
private const val SWIPE_END_TO = 1.55f
private const val WAVE_PEAK_OFFSET = 0.40f // Zt = 0.4
private const val LETTER_WAVE_DUR_MS = 750f
private const val WAVE_PEAK_EM = -0.045f
private const val WAVE_SETTLE_EM = -0.015f
private const val LONG_WORD_EMPHASIS_SCALE = 1.09f

private data class LetterWaveTiming(val delayMs: Float, val durationMs: Float)

/** Exact port of desktop `braccato_unison_bundle.js` `ea()` + `gi()` + `ra()`. */
private fun computeLetterWaveTimings(
    letterCount: Int,
    wordDurMs: Float,
    swipeDurMs: Float,
    swipeLeadMs: Float
): List<LetterWaveTiming> {
    if (letterCount <= 0) return emptyList()
    if (swipeDurMs <= 0f) {
        return List(letterCount) { i ->
            LetterWaveTiming(delayMs = wordDurMs * i / letterCount, durationMs = LETTER_WAVE_DUR_MS)
        }
    }
    val peakDur = LETTER_WAVE_DUR_MS * WAVE_PEAK_OFFSET
    val startSpan = SWIPE_START_TO - SWIPE_START_FROM
    val endSpan = SWIPE_END_TO - SWIPE_END_FROM
    return List(letterCount) { i ->
        val rawDelay = (swipeDurMs * (i.toFloat() / letterCount - SWIPE_END_FROM) / endSpan).coerceIn(0f, swipeDurMs)
        val rawEnd = (swipeDurMs * ((i + 1).toFloat() / letterCount - SWIPE_START_FROM) / startSpan).coerceIn(0f, swipeDurMs)
        val letterSwipeDur = maxOf(rawEnd - rawDelay, 1f)
        val shiftedDelay = rawDelay - swipeLeadMs
        if (letterSwipeDur > peakDur) {
            LetterWaveTiming(delayMs = shiftedDelay, durationMs = letterSwipeDur / WAVE_PEAK_OFFSET)
        } else {
            LetterWaveTiming(delayMs = shiftedDelay + letterSwipeDur - peakDur, durationMs = LETTER_WAVE_DUR_MS)
        }
    }
}

/** Only split non-connected scripts (Latin/Greek/Cyrillic/ASCII) so Indic/Arabic ligatures never break. */
private fun canSplitLetters(word: String): Boolean {
    if (word.length !in 2..24) return false
    for (ch in word) {
        val c = ch.code
        val ok = (c in 0x20..0x024F) || (c in 0x0370..0x052F) || (c in 0x2010..0x2027)
        if (!ok) return false
    }
    return true
}

private fun deskEaseInOut(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return if (x < 0.5f) 2f * x * x else 1f - ((-2f * x + 2f) * (-2f * x + 2f)) / 2f
}

private fun deskEaseOut(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return 1f - (1f - x) * (1f - x) * (1f - x)
}

private fun dlerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private data class DesktopLyricToken(
    val word: LyricWord,
    val displayText: String,
    val spaceAfter: Boolean,
    val isBackground: Boolean
)

/**
 * Splits a lyric line into main tokens and bracketed background vocal tokens so
 * background vocals render cleanly in their own `.blyrics-background-line` row below,
 * matching Desktop AxioTune (`braccato_unison_bundle.js` `Kc()`).
 */
private fun splitDesktopLineTokens(line: LyricLine): Pair<List<DesktopLyricToken>, List<DesktopLyricToken>> {
    if (line.words.isEmpty()) {
        val text = line.text.trim()
        val match = Regex("""^(.*?\S)\s+(\([^()]+\))$""").find(text)
        if (match != null) {
            val main = DesktopLyricToken(LyricWord(match.groupValues[1], line.startMs, line.endMs, false), match.groupValues[1], false, false)
            val bg = DesktopLyricToken(LyricWord(match.groupValues[2], line.startMs, line.endMs, false), match.groupValues[2], false, true)
            return listOf(main) to listOf(bg)
        }
        return emptyList<DesktopLyricToken>() to emptyList()
    }
    var depth = 0
    val main = mutableListOf<DesktopLyricToken>()
    val bg = mutableListOf<DesktopLyricToken>()
    line.words.forEachIndexed { idx, w ->
        val raw = w.text.trimEnd()
        val startsParen = raw.contains('(')
        val closesParen = raw.contains(')')
        val isBg = depth > 0 || startsParen
        for (ch in raw) {
            if (ch == '(') depth++
            else if (ch == ')' && depth > 0) depth--
        }
        val next = line.words.getOrNull(idx + 1)
        val needsSpace = idx < line.words.lastIndex && w.spaceAfter && !raw.endsWith("-") && next?.text != "," && next?.text != "."
        val tok = DesktopLyricToken(
            word = w,
            displayText = raw,
            spaceAfter = needsSpace || (w.text.endsWith(" ") && idx < line.words.lastIndex),
            isBackground = isBg || (closesParen && depth == 0 && startsParen)
        )
        if (tok.isBackground) bg.add(tok) else main.add(tok)
    }
    return main to bg
}

/**
 * Exact Desktop AxioTune Lyrics Engine (`braccato_unison_bundle.js` default `cinematic` mode):
 * - Cinematic scroll: `cubic-bezier(0.28, 0.06, 0.18, 1)`, distance-weighted duration (`1150ms+`)
 * - Line hierarchy: passed `0.24` / `blur(2.8dp)` / `0.95x`, upcoming `0.48` / `blur(1.2dp)` / `0.955x`,
 *   current `1.0` / `blur(0dp)` / `0.968x` -> scaled smoothly with `cubic-bezier(0.25, 0.1, 0.25, 1)`
 * - Word physics: horizontal wobble (`+0.03em / 1.015x`), vertical wave (`-0.045em -> -0.015em`),
 *   long-word (`>1500ms`) emphasis `1.09x` + soft white glow (`0.72` peak), swipe stops `-0.2/-0.1 -> 1.4/1.55`
 * - Separate `.blyrics-background-line` row below the main line (`0.72em`, Medium, `0.86/0.96` opacity).
 */
@Composable
internal fun AxioDesktopLyricsPanel(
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
    var prevActiveIdx by remember { mutableIntStateOf(-1) }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val fontSizeSp = (state.settings.lyricsFontSize + 1f).coerceIn(22f, 32f)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewportPx = with(density) { maxHeight.toPx() }
        val targetTopPx = viewportPx * 0.28f
        val centerOffsetPx = -targetTopPx.toInt()

        LaunchedEffect(activeIdx) {
            if (activeIdx >= 0 && lines.isNotEmpty()) {
                val dist = if (prevActiveIdx >= 0) abs(activeIdx - prevActiveIdx).toDouble() else 1.0
                prevActiveIdx = activeIdx
                val durMs = if (state.settings.reduceMotion) 0 else {
                    (1150.0 + ln(dist + 2.0) * 115.0 + (dist + 1.0) * 28.0).toInt().coerceIn(850, 1650)
                }
                val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIdx }
                if (visible != null) {
                    val delta = visible.offset - targetTopPx
                    if (abs(delta) > 2f) {
                        listState.animateScrollBy(
                            value = delta,
                            animationSpec = tween(durationMillis = durMs, easing = DESKTOP_SCROLL_EASE)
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
                    contentPadding = PaddingValues(top = 48.dp, bottom = 128.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 42.dp)
                        .clickable(enabled = optionsOpen) { optionsOpen = false }
                ) {
                    itemsIndexed(lines, key = { i, l -> "dxl_${i}_${l.startMs}" }) { idx, line ->
                        val isActive = idx == activeIdx
                        val isPassed = activeIdx >= 0 && idx < activeIdx
                        val isSettling = !isActive && isPassed && (effectiveMs - line.endMs) in 0L..900L
                        val targetAlpha = when {
                            isActive -> 1f
                            isPassed -> 0.24f
                            else -> 0.48f
                        }
                        val targetBlurDp = if (state.settings.reduceMotion) 0.dp else when {
                            isActive -> 0.dp
                            isPassed -> 2.8.dp
                            else -> 1.2.dp
                        }
                        DesktopLyricLineRow(
                            line = line,
                            isActive = isActive,
                            isPassed = isPassed,
                            isSettling = isSettling,
                            targetAlpha = targetAlpha,
                            targetBlurDp = targetBlurDp,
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
                        Text(source.plainText, color = Color.White.copy(alpha = 0.9f), fontSize = 21.sp, lineHeight = 31.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No lyrics found for this track", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp)
            }
        }

        // Frosted bottom-right provider/timing pill
        FrostedGlassBox(
            shape = CircleShape,
            blurRadius = 24f,
            overlayColor = Color(0xD815151C),
            tintAlphaWhenBlurred = 0.72f,
            saturationBoost = 1.8f,
            borderWidth = 0.85.dp,
            borderTopAlpha = 0.40f,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 8.dp)
                .height(30.dp)
                .springClickable(pressedScale = 0.90f) { optionsOpen = !optionsOpen }
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 13.dp)) {
                val pillText = source?.name?.substringBefore("•")?.trim()?.ifBlank { "lrc.red" } ?: "Options"
                Text(pillText, color = Color.White.copy(alpha = 0.95f), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }

        AnimatedVisibility(
            visible = optionsOpen,
            enter = fadeIn(tween(160)) + scaleIn(tween(200), initialScale = 0.88f, transformOrigin = TransformOrigin(1f, 1f)),
            exit = fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.92f, transformOrigin = TransformOrigin(1f, 1f)),
            modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 44.dp)
        ) {
            FrostedGlassBox(
                shape = RoundedCornerShape(20.dp),
                blurRadius = 32f,
                overlayColor = Color(0xE815151C),
                tintAlphaWhenBlurred = 0.84f,
                saturationBoost = 1.85f,
                borderWidth = 0.95.dp,
                borderTopAlpha = 0.42f,
                modifier = Modifier.width(250.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("TIMING OFFSET", color = Color.White.copy(alpha = 0.5f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        listOf(-500L to "-0.5", -100L to "-0.1").forEach { (d, t) ->
                            Box(Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.12f)).clickable { onAdjustOffset(d) }.padding(horizontal = 8.dp, vertical = 5.dp)) {
                                Text(t, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        val sec = state.lyricsOffsetMs / 1000.0
                        Text((if (sec > 0) "+" else "") + "%.1fs".format(sec), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onAdjustOffset(0L) })
                        listOf(100L to "+0.1", 500L to "+0.5").forEach { (d, t) ->
                            Box(Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.12f)).clickable { onAdjustOffset(d) }.padding(horizontal = 8.dp, vertical = 5.dp)) {
                                Text(t, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    if (state.lyricsSources.isNotEmpty()) {
                        HorizontalDivider(color = Color.White.copy(alpha = 0.14f), thickness = 0.5.dp, modifier = Modifier.padding(vertical = 8.dp))
                        Text("AXIOTUNE PROVIDERS", color = Color.White.copy(alpha = 0.5f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
                                Text(src.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(tag, color = Color.White.copy(alpha = 0.65f), fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DesktopLyricLineRow(
    line: LyricLine,
    isActive: Boolean,
    isPassed: Boolean,
    isSettling: Boolean,
    targetAlpha: Float,
    targetBlurDp: androidx.compose.ui.unit.Dp,
    nowMsProvider: () -> Long,
    fontSizeSp: Float,
    reduceMotion: Boolean,
    enableGlow: Boolean,
    onTap: () -> Unit
) {
    val lineAlpha by animateFloatAsState(targetAlpha, tween(if (reduceMotion) 0 else 1050, easing = DESKTOP_LINE_EASE), label = "dxAlpha")
    val lineScale by animateFloatAsState(if (isActive) 1.0f else if (isPassed) 0.95f else 0.955f, tween(if (reduceMotion) 0 else 1150, easing = DESKTOP_LINE_EASE), label = "dxScale")
    val lineBlur by animateDpAsState(targetBlurDp, tween(if (reduceMotion) 0 else 1150, easing = DESKTOP_LINE_EASE), label = "dxBlur")

    val mainStyle = remember(fontSizeSp) {
        TextStyle(
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.38f).sp,
            letterSpacing = (-0.02f * fontSizeSp).sp,
            fontWeight = FontWeight.SemiBold
        )
    }
    val bgStyle = remember(fontSizeSp) {
        TextStyle(
            fontSize = (fontSizeSp * 0.72f).sp,
            lineHeight = (fontSizeSp * 0.72f * 1.32f).sp,
            letterSpacing = (-0.01f * fontSizeSp).sp,
            fontWeight = FontWeight.Medium
        )
    }

    val colMod = Modifier
        .fillMaxWidth()
        .graphicsLayer {
            alpha = lineAlpha
            scaleX = lineScale
            scaleY = lineScale
            transformOrigin = TransformOrigin(0f, 0.5f)
        }
        .let { if (lineBlur > 0.1.dp) it.blur(lineBlur) else it }
        .clickable(onClick = onTap)

    if (line.isInstrumental) {
        val instDur = (line.endMs - line.startMs).coerceAtLeast(1000L).toFloat()
        Canvas(modifier = colMod.height(30.dp).padding(vertical = 4.dp)) {
            val nowMs = nowMsProvider()
            val p = ((nowMs - line.startMs).toFloat() / instDur).coerceIn(0f, 1f)
            val r = 5.dp.toPx()
            val stepX = 16.dp.toPx()
            val cy = size.height * 0.5f
            for (d in 0 until 3) {
                val fillDot = if (isActive) ((p - d / 3f) * 3f).coerceIn(0f, 1f) else if (isPassed) 1f else 0f
                val waveY = if (isActive && !reduceMotion) sin((nowMs / 360.0) - d * 0.85).toFloat() * 3.dp.toPx() else 0f
                drawCircle(Color.White.copy(alpha = 0.28f + 0.72f * fillDot), r * (0.88f + 0.14f * fillDot), Offset(r + d * stepX, cy + waveY))
            }
        }
        return
    }

    val (mainTokens, bgTokens) = remember(line) { splitDesktopLineTokens(line) }
    val animateWords = isActive || isSettling

    if (mainTokens.isEmpty() && bgTokens.isEmpty()) {
        Text(text = line.text, color = Color.White, style = mainStyle, modifier = colMod)
        return
    }

    val mainSpaceDp = remember(fontSizeSp) { (fontSizeSp * 0.24f).dp }
    val bgSpaceDp = remember(fontSizeSp) { (fontSizeSp * 0.18f).dp }

    Column(modifier = colMod) {
        if (mainTokens.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(mainSpaceDp),
                verticalArrangement = Arrangement.spacedBy((fontSizeSp * 0.10f).dp)
            ) {
                mainTokens.forEach { token ->
                    DesktopKaraokeWord(
                        token = token,
                        lineEndMs = line.endMs,
                        animateWords = animateWords,
                        isActiveLine = isActive,
                        isPassedLine = isPassed,
                        nowMsProvider = nowMsProvider,
                        style = mainStyle,
                        fontSizeSp = fontSizeSp,
                        reduceMotion = reduceMotion,
                        enableGlow = enableGlow
                    )
                }
            }
        }
        // Exact `.blyrics-background-line` placed cleanly underneath the main lyric line
        if (bgTokens.isNotEmpty()) {
            val bgAlpha by animateFloatAsState(if (isActive) 0.96f else 0.86f, tween(250), label = "dxBgAlpha")
            Spacer(Modifier.height((fontSizeSp * 0.14f).dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(bgSpaceDp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.graphicsLayer { alpha = bgAlpha }
            ) {
                bgTokens.forEach { token ->
                    DesktopKaraokeWord(
                        token = token,
                        lineEndMs = line.endMs,
                        animateWords = animateWords,
                        isActiveLine = isActive,
                        isPassedLine = isPassed,
                        nowMsProvider = nowMsProvider,
                        style = bgStyle,
                        fontSizeSp = fontSizeSp * 0.72f,
                        reduceMotion = reduceMotion,
                        enableGlow = enableGlow
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopKaraokeWord(
    token: DesktopLyricToken,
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
    val isLongWord = durMs > 1500L
    val bgDim = if (token.isBackground) 0.82f else 1f

    if (!animateWords) {
        Text(
            text = token.displayText,
            color = Color.White.copy(alpha = (if (isPassedLine) 1f else 0.90f) * bgDim),
            style = style
        )
        return
    }

    val useLetterWave = !reduceMotion && canSplitLetters(token.displayText)
    val wordDurF = durMs.toFloat()
    val swipeLeadMs = wordDurF * 0.1f
    val swipeDurMs = maxOf(wordDurF * 1.5f, 170f)
    val letterTimings = remember(token.displayText, durMs, useLetterWave) {
        if (useLetterWave) computeLetterWaveTimings(token.displayText.length, wordDurF, swipeDurMs, swipeLeadMs)
        else emptyList()
    }

    val wordMod = Modifier.graphicsLayer {
        if (reduceMotion) return@graphicsLayer
        val nowMs = nowMsProvider()
        val elapsed = (nowMs - word.startMs).toFloat()
        if (elapsed < 0f) return@graphicsLayer

        val emPx = fontSizeSp.sp.toPx()

        // Horizontal wobble from desktop CSS: translateX(0.03em) scaleX(1.015) at 12.5%, settle at 75% over 1s
        val wtWobble = (elapsed / 1000f).coerceIn(0f, 1f)
        val wobX = when {
            wtWobble < 0.125f -> dlerp(0f, 0.03f * emPx, deskEaseInOut(wtWobble / 0.125f))
            wtWobble < 0.75f -> dlerp(0.03f * emPx, 0f, deskEaseOut((wtWobble - 0.125f) / 0.625f))
            else -> 0f
        }
        val wobScaleX = when {
            wtWobble < 0.125f -> dlerp(1f, 1.015f, deskEaseInOut(wtWobble / 0.125f))
            wtWobble < 0.75f -> dlerp(1.015f, 1f, deskEaseOut((wtWobble - 0.125f) / 0.625f))
            else -> 1f
        }

        // Only apply whole-word vertical wave when letter-by-letter wave is inactive (non-Latin / ligature words)
        var ty = 0f
        var emphasis = 1f
        if (!useLetterWave) {
            val waveDur = maxOf(LETTER_WAVE_DUR_MS, wordDurF)
            val wt = (elapsed / waveDur).coerceIn(0f, 1f)
            ty = if (wt < WAVE_PEAK_OFFSET) dlerp(0f, WAVE_PEAK_EM * emPx, deskEaseInOut(wt / WAVE_PEAK_OFFSET))
            else dlerp(WAVE_PEAK_EM * emPx, WAVE_SETTLE_EM * emPx, deskEaseOut((wt - WAVE_PEAK_OFFSET) / (1f - WAVE_PEAK_OFFSET)))
            if (!isActiveLine) {
                val outT = ((nowMs - lineEndMs).toFloat() / 500f).coerceIn(0f, 1f)
                ty = dlerp(ty, 0f, deskEaseOut(outT))
            }
            emphasis = if (isLongWord) {
                if (wt < WAVE_PEAK_OFFSET) dlerp(1f, LONG_WORD_EMPHASIS_SCALE, deskEaseInOut(wt / WAVE_PEAK_OFFSET))
                else dlerp(LONG_WORD_EMPHASIS_SCALE, 1f, deskEaseOut((wt - WAVE_PEAK_OFFSET) / (1f - WAVE_PEAK_OFFSET)))
            } else 1f
        }

        translationX = wobX
        translationY = ty
        scaleX = wobScaleX * emphasis
        scaleY = emphasis
        transformOrigin = TransformOrigin(0.5f, 0.65f)
    }

    // Long-word glow strictly for data-long-word (>1500ms), peak 0.72 alpha
    val glowElapsed = (nowMsProvider() - word.startMs).toFloat()
    val glowStyle = if (enableGlow && isLongWord && glowElapsed >= 0f) {
        val glowDur = maxOf(durMs * 1.2f, 1200f)
        val gt = (glowElapsed / glowDur).coerceIn(0f, 1f)
        val peak = 0.72f * bgDim
        val a = if (gt < 0.16f) dlerp(0f, peak, deskEaseOut(gt / 0.16f))
        else dlerp(peak, 0f, deskEaseOut((gt - 0.16f) / 0.84f))
        style.copy(shadow = Shadow(color = Color.White.copy(alpha = if (!isActiveLine) a * 0.4f else a), offset = Offset.Zero, blurRadius = 14f))
    } else style

    if (useLetterWave) {
        // True desktop per-letter wave: each letter lifts/scales on its own `gi()` schedule while
        // sweeping smoothly left-to-right with generous descender clip padding (zero broken 'j' glow!).
        val chars = remember(token.displayText) { token.displayText.toCharArray() }
        val count = chars.size.coerceAtLeast(1)
        Row(modifier = wordMod) {
            chars.forEachIndexed { i, ch ->
                val timing = letterTimings.getOrNull(i) ?: LetterWaveTiming(0f, LETTER_WAVE_DUR_MS)
                val charStr = remember(ch) { ch.toString() }
                val letterMod = Modifier.graphicsLayer {
                    val nowMs = nowMsProvider()
                    val elapsed = (nowMs - word.startMs).toFloat()
                    val lt = ((elapsed - timing.delayMs) / timing.durationMs.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    if (lt <= 0f) return@graphicsLayer
                    val emPx = fontSizeSp.sp.toPx()
                    var ty = if (lt < WAVE_PEAK_OFFSET) {
                        dlerp(0f, WAVE_PEAK_EM * emPx, deskEaseInOut(lt / WAVE_PEAK_OFFSET))
                    } else {
                        dlerp(WAVE_PEAK_EM * emPx, WAVE_SETTLE_EM * emPx, deskEaseOut((lt - WAVE_PEAK_OFFSET) / (1f - WAVE_PEAK_OFFSET)))
                    }
                    if (!isActiveLine) {
                        val outT = ((nowMs - lineEndMs).toFloat() / 500f).coerceIn(0f, 1f)
                        ty = dlerp(ty, 0f, deskEaseOut(outT))
                    }
                    val emp = if (isLongWord) {
                        if (lt < WAVE_PEAK_OFFSET) dlerp(1f, LONG_WORD_EMPHASIS_SCALE, deskEaseInOut(lt / WAVE_PEAK_OFFSET))
                        else dlerp(LONG_WORD_EMPHASIS_SCALE, 1f, deskEaseOut((lt - WAVE_PEAK_OFFSET) / (1f - WAVE_PEAK_OFFSET)))
                    } else 1f
                    translationY = ty
                    scaleX = emp
                    scaleY = emp
                    transformOrigin = TransformOrigin(0.5f, 0.72f)
                }
                Box(modifier = letterMod) {
                    Text(text = charStr, color = Color.White.copy(alpha = 0.30f * bgDim), style = style)
                    Text(
                        text = charStr,
                        color = Color.White.copy(alpha = bgDim),
                        style = glowStyle,
                        modifier = Modifier
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                val w = size.width
                                val h = size.height
                                if (w <= 0f || h <= 0f) return@drawWithContent
                                val elapsed = (nowMsProvider() - word.startMs).toFloat()
                                val t = ((elapsed + swipeLeadMs) / swipeDurMs).coerceIn(0f, 1f)
                                if (t <= 0f) return@drawWithContent
                                val solidNorm = dlerp(SWIPE_START_FROM, SWIPE_START_TO, t)
                                val fadeNorm = dlerp(SWIPE_END_FROM, SWIPE_END_TO, t)
                                val segStart = i.toFloat() / count
                                val segLen = 1f / count
                                val solidLocal = ((solidNorm - segStart) / segLen) * w
                                val fadeLocal = ((fadeNorm - segStart) / segLen) * w
                                if (fadeLocal <= -4f) return@drawWithContent
                                if (solidLocal >= w + 4f) {
                                    drawContent()
                                    return@drawWithContent
                                }
                                val padX = 8.dp.toPx()
                                val padY = 14.dp.toPx()
                                val clipRight = fadeLocal.coerceIn(1f, w + padX)
                                clipRect(left = -padX, top = -padY, right = clipRight, bottom = h + padY) {
                                    this@drawWithContent.drawContent()
                                    val maskStart = solidLocal.coerceAtLeast(-padX)
                                    val maskEnd = fadeLocal.coerceAtLeast(maskStart + 1f)
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            listOf(Color.Black, Color.Transparent),
                                            startX = maskStart,
                                            endX = maskEnd
                                        ),
                                        topLeft = Offset(maskStart, -padY),
                                        size = Size(clipRight - maskStart + 1f, h + padY * 2f),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                            }
                    )
                }
            }
        }
        return
    }

    Box(modifier = wordMod) {
        Text(text = token.displayText, color = Color.White.copy(alpha = 0.30f * bgDim), style = style)
        Text(
            text = token.displayText,
            color = Color.White.copy(alpha = bgDim),
            style = glowStyle,
            modifier = Modifier
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@drawWithContent
                    val elapsed = (nowMsProvider() - word.startMs).toFloat()
                    val t = ((elapsed + swipeLeadMs) / swipeDurMs).coerceIn(0f, 1f)
                    if (t <= 0f) return@drawWithContent
                    val solidX = dlerp(SWIPE_START_FROM, SWIPE_START_TO, t) * w
                    val fadeX = dlerp(SWIPE_END_FROM, SWIPE_END_TO, t) * w
                    if (fadeX <= 0f) return@drawWithContent
                    if (solidX >= w) {
                        drawContent()
                        return@drawWithContent
                    }
                    val padY = 14.dp.toPx()
                    val clipRight = fadeX.coerceIn(1f, w + padY)
                    clipRect(left = -padY, top = -padY, right = clipRight, bottom = h + padY) {
                        this@drawWithContent.drawContent()
                        val maskStart = solidX.coerceAtLeast(0f)
                        val maskEnd = fadeX.coerceAtLeast(maskStart + 1f)
                        drawRect(
                            brush = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = maskStart, endX = maskEnd),
                            topLeft = Offset(maskStart, -padY),
                            size = Size(clipRight - maskStart + 1f, h + padY * 2f),
                            blendMode = BlendMode.DstIn
                        )
                    }
                }
        )
    }
}

/**
 * Tiny live word-by-word karaoke peek line shown on the AxioTune Main Player stage.
 * Sweeps word-by-word exactly synced to [nowMs]; falls back to line-progress wipe if line has no word timings.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DesktopKaraokePeekLine(
    line: LyricLine,
    nowMs: Long,
    modifier: Modifier = Modifier
) {
    val style = remember {
        TextStyle(
            fontSize = 12.5.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
    }
    if (line.words.isEmpty()) {
        val dur = (line.endMs - line.startMs).coerceAtLeast(400L).toFloat()
        val p = ((nowMs - line.startMs).toFloat() / dur).coerceIn(0f, 1f)
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(line.text, color = Color.White.copy(alpha = 0.34f), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                line.text,
                color = Color.White.copy(alpha = 0.94f),
                style = style,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        val w = size.width
                        if (w <= 0f || p <= 0f) return@drawWithContent
                        val cut = p * w
                        clipRect(0f, 0f, (cut + 12f).coerceAtMost(w), size.height) {
                            this@drawWithContent.drawContent()
                        }
                    }
            )
        }
        return
    }
    val words = remember(line.words) { line.words.filter { it.text.isNotBlank() } }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(3.5.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.Center,
        maxLines = 1,
        modifier = modifier
    ) {
        words.forEach { w ->
            val clean = w.text.trim()
            val dur = (w.endMs - w.startMs).coerceAtLeast(100L).toFloat()
            val t = ((nowMs - w.startMs).toFloat() / dur).coerceIn(0f, 1f)
            Box {
                Text(clean, color = Color.White.copy(alpha = 0.32f), style = style)
                if (t > 0f) {
                    Text(
                        clean,
                        color = Color.White.copy(alpha = 0.96f),
                        style = style,
                        modifier = Modifier
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                val width = size.width
                                if (width <= 0f) return@drawWithContent
                                if (t >= 1f) {
                                    drawContent()
                                    return@drawWithContent
                                }
                                val solidX = dlerp(-0.15f, 1.25f, t) * width
                                val fadeX = dlerp(0f, 1.45f, t) * width
                                val right = fadeX.coerceIn(1f, width)
                                clipRect(0f, 0f, right, size.height) {
                                    this@drawWithContent.drawContent()
                                    val ms = solidX.coerceAtLeast(0f)
                                    val me = fadeX.coerceAtLeast(ms + 1f)
                                    drawRect(
                                        brush = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = ms, endX = me),
                                        topLeft = Offset(ms, 0f),
                                        size = Size(right - ms + 1f, size.height),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                            }
                    )
                }
            }
        }
    }
}
