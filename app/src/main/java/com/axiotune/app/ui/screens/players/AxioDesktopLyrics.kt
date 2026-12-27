package com.axiotune.app.ui.screens.players

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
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
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axiotune.app.model.LyricLine
import com.axiotune.app.model.LyricWord
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.FrostedGlassBox
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.theme.AxioFontFamily
import com.axiotune.app.ui.theme.LyricsBoldFontFamily
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.delay

// Calm, weighted easing curves (gentle takeoff + long effortless glide — zero snap/yank or downward squash)
private val DESKTOP_SCROLL_EASE = CubicBezierEasing(0.32f, 0.0f, 0.16f, 1.0f)
private val DESKTOP_LINE_EASE = CubicBezierEasing(0.32f, 0.0f, 0.16f, 1.0f)

// Exact desktop AxioTune letter wave constants (`braccato_unison_bundle.js` + `app_v3.js` fillSmoothness = 20)
private const val SWIPE_START_FROM = -0.20f
private const val SWIPE_START_TO = 1.352f
private const val SWIPE_END_FROM = -0.10f
private const val SWIPE_END_TO = 1.572f
private const val WAVE_PEAK_OFFSET = 0.40f
private const val LETTER_WAVE_DUR_MS = 750f
// Smooth vertical wave constants (horizontal wobble/scaleX removed so words stay anchored on Android Skia)
private const val WAVE_PEAK_EM = -0.045f
private const val WAVE_SETTLE_EM = -0.015f
private const val LONG_WORD_THRESHOLD_MS = 1500L
private const val LONG_WORD_EMPHASIS_SCALE = 1.09f
private const val LONG_WORD_GLOW_PEAK_ALPHA = 0.72f
// Exact AxioTune web `cinematic` line depth-of-field constants (`braccato_unison_bundle.js`)
private const val PASSED_LINE_SCALE = 0.95f
private const val UPCOMING_LINE_SCALE = 0.955f
private const val PASSED_LINE_BLUR_DP = 2.8f
private const val UPCOMING_LINE_BLUR_DP = 1.2f
private const val BG_VOCAL_SCALE = 0.75f

/**
 * Deterministic word-level wrap layout used in place of Compose `FlowRow`.
 * Guarantees intact words (especially Devanagari Hindi like "हमें", "सज़ा", "दूरी")
 * NEVER split or stack vertically inside a row at ANY font size or screen width.
 */
@Composable
internal fun LyricWordWrapLayout(
    horizontalGap: Dp,
    verticalGap: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val hGapPx = horizontalGap.roundToPx()
        val vGapPx = verticalGap.roundToPx()
        val maxRowW = constraints.maxWidth
        val childConstraints = Constraints(
            minWidth = 0,
            maxWidth = if (constraints.hasBoundedWidth) maxRowW else Constraints.Infinity,
            minHeight = 0,
            maxHeight = Constraints.Infinity
        )
        val rows = mutableListOf<MutableList<Placeable>>()
        val rowHeights = mutableListOf<Int>()
        var curRow = mutableListOf<Placeable>()
        var curX = 0
        var curRowH = 0
        var widestRow = 0

        for (m in measurables) {
            val p = m.measure(childConstraints)
            val fits = curRow.isEmpty() || !constraints.hasBoundedWidth || (curX + hGapPx + p.width <= maxRowW)
            if (!fits) {
                rows.add(curRow)
                rowHeights.add(curRowH)
                widestRow = max(widestRow, curX)
                curRow = mutableListOf(p)
                curX = p.width
                curRowH = p.height
            } else {
                if (curRow.isNotEmpty()) curX += hGapPx
                curRow.add(p)
                curX += p.width
                curRowH = max(curRowH, p.height)
            }
        }
        if (curRow.isNotEmpty()) {
            rows.add(curRow)
            rowHeights.add(curRowH)
            widestRow = max(widestRow, curX)
        }

        val totalW = if (constraints.hasBoundedWidth) maxRowW else widestRow.coerceIn(constraints.minWidth, constraints.maxWidth)
        val totalH = (rowHeights.sum() + (rows.size - 1).coerceAtLeast(0) * vGapPx)
            .coerceIn(constraints.minHeight, constraints.maxHeight)

        layout(totalW, totalH) {
            var y = 0
            rows.forEachIndexed { rIdx, row ->
                val rh = rowHeights[rIdx]
                var x = 0
                row.forEach { p ->
                    val dy = (rh - p.height) / 2
                    p.placeRelative(x, y + dy)
                    x += p.width + hGapPx
                }
                y += rh + vGapPx
            }
        }
    }
}

private data class LetterWaveTiming(val delayMs: Float, val durationMs: Float)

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

/**
 * Detects complex/shaped scripts (Devanagari & Indic abugidas, Arabic, Hebrew, Thai, Myanmar, Khmer)
 * that require native system font metrics, zero negative tracking, and `includeFontPadding = true`
 * to prevent Compose/StaticLayout from dropping trailing syllables or clipping matras.
 */
internal fun hasComplexScript(text: String): Boolean {
    for (ch in text) {
        val c = ch.code
        if (c in 0x0590..0x06FF || // Hebrew, Arabic
            c in 0x0900..0x0DFF || // Devanagari, Bengali, Gurmukhi, Gujarati, Oriya, Tamil, Telugu, Kannada, Malayalam
            c in 0x0E00..0x0E7F || // Thai
            c in 0x1000..0x109F || // Myanmar
            c in 0x1780..0x17FF    // Khmer
        ) return true
    }
    return false
}

internal fun hasDevanagari(text: String): Boolean = text.any { it.code in 0x0900..0x097F }

internal fun resolveLyricTextStyle(text: String, base: TextStyle): TextStyle {
    if (!hasComplexScript(text)) return base
    return base.copy(
        fontFamily = FontFamily.SansSerif,
        letterSpacing = 0.sp,
        lineHeight = if (base.lineHeight.isSp) (base.lineHeight.value * 1.06f).sp else base.lineHeight,
        platformStyle = PlatformTextStyle(includeFontPadding = true),
        localeList = if (hasDevanagari(text)) LocaleList(Locale("hi")) else base.localeList
    )
}

/**
 * Matches AxioTune Web (`braccato_unison_bundle.js` `Ho`):
 * ONLY splits non-connected scripts (Latin, Greek, Cyrillic, Han, Hangul, Hiragana, Katakana)
 * so Devanagari / Arabic matras & cursive ligatures stay 100% natively shaped.
 */
private fun canSplitLetters(word: String): Boolean {
    if (word.length !in 2..28) return false
    for (ch in word) {
        val c = ch.code
        val ok = (c in 0x20..0x024F) || // Basic Latin + Latin-1 + Extended
            (c in 0x0370..0x052F) || // Greek + Cyrillic
            (c in 0x2010..0x2027) || // Smart quotes / dashes
            (c in 0x3040..0x30FF) || // Hiragana + Katakana
            (c in 0x4E00..0x9FFF) || // CJK Han
            (c in 0xAC00..0xD7AF)    // Hangul syllables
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

/**
 * A REAL whole word assembled by gluing consecutive syllable tokens whose `spaceAfter == false`.
 * Fixes the `ह / में` vertical-stacking bug from `lrc.red` syllable-synced Hindi/English lyrics!
 */
internal data class DesktopLyricWordGroup(
    val fullText: String,
    val startMs: Long,
    val endMs: Long,
    val isBackground: Boolean,
    val syllables: List<LyricWord>
)

private val TRAILING_PAREN_RE = Regex("""^(.*?\S)\s+(\([^()]+\))$""")
private val WHITESPACE_RE = Regex("\\s+")
private val PUNCT_ONLY_RE = Regex("^[,.!?;:।]+$")

internal fun groupDesktopLineWords(line: LyricLine): Pair<List<DesktopLyricWordGroup>, List<DesktopLyricWordGroup>> {
    if (line.words.isEmpty()) {
        val text = line.text.trim()
        val match = TRAILING_PAREN_RE.find(text)
        if (match != null) {
            val mainParts = match.groupValues[1].split(WHITESPACE_RE).filter { it.isNotBlank() }
            val bgParts = match.groupValues[2].split(WHITESPACE_RE).filter { it.isNotBlank() }
            val dur = (line.endMs - line.startMs).coerceAtLeast(400L)
            val mainG = mainParts.mapIndexed { i, p ->
                val s = line.startMs + (dur * i) / mainParts.size.coerceAtLeast(1)
                val e = line.startMs + (dur * (i + 1)) / mainParts.size.coerceAtLeast(1)
                DesktopLyricWordGroup(p, s, e, false, emptyList())
            }
            val bgG = bgParts.mapIndexed { i, p ->
                val s = line.startMs + (dur * i) / bgParts.size.coerceAtLeast(1)
                val e = line.startMs + (dur * (i + 1)) / bgParts.size.coerceAtLeast(1)
                DesktopLyricWordGroup(p, s, e, true, emptyList())
            }
            return mainG to bgG
        }
        return emptyList<DesktopLyricWordGroup>() to emptyList()
    }

    var depth = 0
    val main = mutableListOf<DesktopLyricWordGroup>()
    val bg = mutableListOf<DesktopLyricWordGroup>()
    val curText = StringBuilder()
    val curSyllables = mutableListOf<LyricWord>()
    var curIsBg = false

    fun flushWord() {
        val txt = curText.toString().trim()
        if (txt.isNotEmpty() && curSyllables.isNotEmpty()) {
            val grp = DesktopLyricWordGroup(
                fullText = txt,
                startMs = curSyllables.first().startMs,
                endMs = curSyllables.last().endMs.coerceAtLeast(curSyllables.first().startMs + 120L),
                isBackground = curIsBg,
                syllables = curSyllables.toList()
            )
            if (curIsBg) bg.add(grp) else main.add(grp)
        }
        curText.clear()
        curSyllables.clear()
    }

    line.words.forEachIndexed { idx, w ->
        val raw = w.text
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            flushWord()
            return@forEachIndexed
        }
        val startsParen = trimmed.contains('(')
        val closesParen = trimmed.contains(')')
        val isBgTok = depth > 0 || startsParen
        for (ch in trimmed) {
            if (ch == '(') depth++
            else if (ch == ')' && depth > 0) depth--
        }

        // If switching between main & bracketed background vocal, flush previous word first
        if (curSyllables.isNotEmpty() && curIsBg != isBgTok) {
            flushWord()
        }
        if (curSyllables.isEmpty()) curIsBg = isBgTok

        // Glue syllable directly onto current word!
        val piece = raw.trimEnd()
        curText.append(if (curSyllables.isEmpty()) piece.trimStart() else piece)
        curSyllables.add(w)

        // Determine if this token ENDS the word (real whitespace / punctuation break)
        val next = line.words.getOrNull(idx + 1)
        val trailingWs = raw.endsWith(" ")
        val isPunctNext = next != null && next.text.trim().matches(PUNCT_ONLY_RE)
        val endsWord = idx == line.words.lastIndex ||
            (!isPunctNext && (trailingWs || w.spaceAfter)) ||
            (closesParen && depth == 0)

        if (endsWord) flushWord()
    }
    flushWord()
    return main to bg
}

/**
 * Silky 60/120fps Desktop AxioTune Lyrics Engine:
 * - **Glues consecutive syllables (`spaceAfter == false`) into REAL intact words** — completely eliminates
 *   the vertical `ह / में` syllable-splitting bug on `lrc.red` Hindi & English tracks!
 * - **Pixel-exact clip-band per-letter wave** on Latin words: renders the FULL shaped `wordLayout`
 *   once per vertical slice `[x0, x1]`, guaranteeing **100% native kerning, zero `i s p e` spacing bugs,
 *   and zero width jumps**, while keeping the independent per-letter lift, emphasis scale & held-word glow!
 * - **Devanagari / connected scripts** render as intact native-shaped words with silky continuous sweep!
 * - Display-synced `withFrameNanos` clock (zero `LazyColumn` recomposition stutter!).
 */
@Composable
internal fun AxioDesktopLyricsPanel(
    state: PlayerUiState,
    onSeek: (Long) -> Unit,
    onSelectSource: (Int) -> Unit,
    onAdjustOffset: (Long) -> Unit
) {
    var optionsOpen by remember { mutableStateOf(false) }
    BackHandler(enabled = optionsOpen) { optionsOpen = false }
    val source = state.lyricsSources.getOrNull(state.selectedLyricIndex)
    val lines = source?.lines.orEmpty()
    // Exact AxioTune Web built-in audio/frame lookahead (`braccato_unison.css`):
    // +150ms for word-synced (richsync), +115ms for line-synced so glow lands right on the beat!
    val builtInLeadMs = when (source?.type) {
        "word_synced" -> 150L
        "line_synced" -> 115L
        else -> 0L
    }
    val anchorPosMs = (state.positionMs + state.lyricsOffsetMs + builtInLeadMs).coerceAtLeast(0L)
    val anchorPosRef = remember { mutableLongStateOf(anchorPosMs) }
    val anchorWallRef = remember { mutableLongStateOf(System.nanoTime()) }
    val frameClockMs = remember { mutableDoubleStateOf(anchorPosMs.toDouble()) }
    val isPlaying = state.isPlaying
    LaunchedEffect(anchorPosMs) {
        if (anchorPosMs != anchorPosRef.longValue) {
            anchorPosRef.longValue = anchorPosMs
            anchorWallRef.longValue = System.nanoTime()
            if (!isPlaying) {
                frameClockMs.doubleValue = anchorPosMs.toDouble()
            }
        }
    }

    // Phase-locked monotonic vsync clock: advances smoothly by real frame delta and gently
    // slews drift toward ExoPlayer's 60ms ticks (eliminates forward/backward jitter & shaking).
    LaunchedEffect(isPlaying, lines) {
        frameClockMs.doubleValue = anchorPosRef.longValue.toDouble()
        if (!isPlaying || lines.isEmpty()) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                val dtMs = if (lastNs == 0L) 0.0 else ((frameNs - lastNs) / 1_000_000.0).coerceIn(0.0, 50.0)
                lastNs = frameNs
                val elapsedAnchorMs = ((frameNs - anchorWallRef.longValue) / 1_000_000.0).coerceIn(0.0, 350.0)
                val target = anchorPosRef.longValue + elapsedAnchorMs
                val predicted = frameClockMs.doubleValue + dtMs
                val drift = target - predicted
                frameClockMs.doubleValue = when {
                    abs(drift) > 250.0 -> target
                    else -> predicted + drift * 0.14
                }
            }
        }
    }

    // Drive activeIdx directly from frameClockMs so line transition & first word glow start on the exact frame!
    val activeIdx by remember(lines) {
        derivedStateOf {
            if (lines.isEmpty()) -1 else lines.indexOfLast { frameClockMs.doubleValue >= it.startMs }
        }
    }
    var prevActiveIdx by remember(lines) { mutableIntStateOf(-1) }
    var settlingIdx by remember(lines) { mutableIntStateOf(-1) }
    var userScrolling by remember { mutableStateOf(false) }
    var userScrollReleaseTick by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val measurer = rememberTextMeasurer()
    val fontSizeSp = (state.settings.lyricsFontSize + 1f).coerceIn(22f, 34f)
    val lineGapDp = remember(fontSizeSp, state.settings.lyricsLineSpacing) {
        (fontSizeSp * 0.85f * state.settings.lyricsLineSpacing.coerceIn(0.6f, 2.0f)).dp
    }

    // Distinguish REAL user touch/wheel drag from programmatic animateScrollBy() so
    // non-active lines never flash bright or unblur during automatic line changes.
    val userScrollConn = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    userScrolling = true
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                userScrollReleaseTick++
                return Velocity.Zero
            }
        }
    }

    LaunchedEffect(userScrollReleaseTick) {
        if (userScrollReleaseTick > 0) {
            delay(1_150L)
            if (!listState.isScrollInProgress) {
                userScrolling = false
            }
        }
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (!listState.isScrollInProgress && userScrolling) {
            delay(1_150L)
            if (!listState.isScrollInProgress) {
                userScrolling = false
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Reserve top padding equal to the active-line resting anchor (~22% from top) and generous
        // bottom padding so line 0 never hits top overscroll (which squashes lines downward on Android 12+)
        // and the final line glides cleanly up into focus.
        val targetTopDp = (maxHeight * 0.22f).coerceIn(56.dp, 132.dp)
        val bottomPadDp = (maxHeight * 0.58f).coerceAtLeast(160.dp)

        LaunchedEffect(settlingIdx) {
            if (settlingIdx >= 0) {
                delay(720L)
                settlingIdx = -1
            }
        }

        LaunchedEffect(activeIdx, lines) {
            val prev = prevActiveIdx
            if (prev >= 0 && prev != activeIdx) {
                settlingIdx = prev
            }
            if (activeIdx >= 0 && lines.isNotEmpty() && !userScrolling) {
                val dist = if (prev >= 0) abs(activeIdx - prev).toDouble() else 1.0
                prevActiveIdx = activeIdx
                val durMs = if (state.settings.reduceMotion) 0 else {
                    (680.0 + ln(dist + 1.0) * 140.0).toInt().coerceIn(660, 980)
                }
                val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIdx }
                if (visible != null) {
                    // With contentPadding.top == targetTopDp, visible.offset == 0 aligns the active line right at targetTopDp.
                    val delta = visible.offset.toFloat()
                    val blockedByEdge = (delta < 0f && !listState.canScrollBackward) ||
                        (delta > 0f && !listState.canScrollForward)
                    if (abs(delta) > 3f && !blockedByEdge) {
                        if (durMs == 0) {
                            listState.scrollToItem(activeIdx, scrollOffset = 0)
                        } else {
                            listState.animateScrollBy(
                                value = delta,
                                animationSpec = tween(durationMillis = durMs, easing = DESKTOP_SCROLL_EASE)
                            )
                        }
                    }
                } else {
                    listState.animateScrollToItem(activeIdx, scrollOffset = 0)
                }
            } else if (activeIdx >= 0) {
                prevActiveIdx = activeIdx
            }
        }

        when {
            state.lyricsLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
            }
            lines.isNotEmpty() -> {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = targetTopDp, bottom = bottomPadDp),
                    verticalArrangement = Arrangement.spacedBy(lineGapDp),
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(userScrollConn)
                        .clickable(enabled = optionsOpen) { optionsOpen = false }
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.10f to Color.Black,
                                    0.80f to Color.Black,
                                    0.94f to Color.Transparent,
                                    1f to Color.Transparent
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        }
                ) {
                    itemsIndexed(lines, key = { i, l -> "dxl_${i}_${l.startMs}" }) { idx, line ->
                        val isActive = idx == activeIdx
                        val isPassed = activeIdx >= 0 && idx < activeIdx
                        val isSettling = !isActive && idx == settlingIdx
                        val targetAlpha = when {
                            isActive -> 1f
                            userScrolling -> if (isPassed) 0.56f else 0.72f
                            isPassed -> 0.24f
                            else -> 0.48f
                        }
                        DesktopLyricLineRow(
                            line = line,
                            isActive = isActive,
                            isPassed = isPassed,
                            isSettling = isSettling,
                            isUserScrolling = userScrolling,
                            targetAlpha = targetAlpha,
                            nowMsProvider = { frameClockMs.doubleValue },
                            measurer = measurer,
                            fontSizeSp = fontSizeSp,
                            boldFont = state.settings.lyricsBoldFont,
                            reduceMotion = state.settings.reduceMotion,
                            enableGlow = state.settings.showLyricsGlow,
                            onTap = {
                                userScrolling = false
                                onSeek((line.startMs - state.lyricsOffsetMs - builtInLeadMs).coerceAtLeast(0L))
                            }
                        )
                    }
                }
            }
            source != null && source.plainText.isNotBlank() -> {
                LazyColumn(contentPadding = PaddingValues(top = 36.dp, bottom = 84.dp), modifier = Modifier.fillMaxSize()) {
                    item {
                        val plainBold = state.settings.lyricsBoldFont
                        Text(
                            text = source.plainText,
                            color = Color.White.copy(alpha = 0.9f),
                            fontFamily = if (plainBold) LyricsBoldFontFamily else AxioFontFamily,
                            fontSize = 21.sp,
                            lineHeight = if (plainBold) 26.sp else 33.sp,
                            letterSpacing = if (plainBold) (-0.026f * 21f).sp else (-0.01f * 21f).sp,
                            fontWeight = if (plainBold) FontWeight.ExtraBold else FontWeight.SemiBold
                        )
                    }
                }
            }
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No lyrics found for this track", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp)
            }
        }

        // Pure-Compose frosted bottom-right provider/timing pill (zero drawBackdrop RenderEffect
        // collision when held down at pressedScale = 0.90f over the player's GLSurfaceView backdrop).
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 4.dp)
                .height(26.dp)
                .springClickable(pressedScale = 0.90f) { optionsOpen = !optionsOpen }
                .clip(CircleShape)
                .background(Color(0x7814141B))
                .border(0.6.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                .padding(horizontal = 11.dp)
        ) {
            val pillText = source?.name?.substringBefore("•")?.trim()?.ifBlank { "lrc.red" } ?: "Options"
            Text(pillText, color = Color.White.copy(alpha = 0.84f), fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }

        AnimatedVisibility(
            visible = optionsOpen,
            enter = fadeIn(tween(160)) + scaleIn(tween(200), initialScale = 0.88f, transformOrigin = TransformOrigin(1f, 1f)),
            exit = fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.92f, transformOrigin = TransformOrigin(1f, 1f)),
            modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 44.dp)
        ) {
            FrostedGlassBox(
                shape = RoundedCornerShape(20.dp),
                blurRadius = 18f,
                overlayColor = Color(0xD815151C),
                tintAlphaWhenBlurred = 0.78f,
                lensHeightDp = 14.dp,
                lensAmountDp = 20.dp,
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

@Composable
private fun DesktopLyricLineRow(
    line: LyricLine,
    isActive: Boolean,
    isPassed: Boolean,
    isSettling: Boolean,
    isUserScrolling: Boolean,
    targetAlpha: Float,
    nowMsProvider: () -> Double,
    measurer: TextMeasurer,
    fontSizeSp: Float,
    boldFont: Boolean,
    reduceMotion: Boolean,
    enableGlow: Boolean,
    onTap: () -> Unit
) {
    val lineAlpha by animateFloatAsState(targetAlpha, tween(if (reduceMotion) 0 else 640, easing = DESKTOP_LINE_EASE), label = "dxAlpha")
    val targetScale = when {
        reduceMotion || isActive -> 1.0f
        isPassed -> PASSED_LINE_SCALE
        else -> UPCOMING_LINE_SCALE
    }
    val lineScale by animateFloatAsState(targetScale, tween(if (reduceMotion) 0 else 680, easing = DESKTOP_LINE_EASE), label = "dxScale")
    val targetBlurDp = when {
        reduceMotion || isActive || isUserScrolling -> 0f
        isPassed -> PASSED_LINE_BLUR_DP
        else -> UPCOMING_LINE_BLUR_DP
    }
    val lineBlurDp by animateFloatAsState(targetBlurDp, tween(if (reduceMotion) 0 else 680, easing = DESKTOP_LINE_EASE), label = "dxBlur")

    val mainStyle = remember(fontSizeSp, boldFont) {
        TextStyle(
            fontFamily = if (boldFont) LyricsBoldFontFamily else AxioFontFamily,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * if (boldFont) 1.20f else 1.40f).sp,
            letterSpacing = ((if (boldFont) -0.025f else -0.015f) * fontSizeSp).sp,
            fontWeight = if (boldFont) FontWeight.ExtraBold else FontWeight.SemiBold
        )
    }
    val bgFontSp = fontSizeSp * BG_VOCAL_SCALE
    val bgStyle = remember(bgFontSp, boldFont) {
        TextStyle(
            fontFamily = if (boldFont) LyricsBoldFontFamily else AxioFontFamily,
            fontSize = bgFontSp.sp,
            lineHeight = (bgFontSp * if (boldFont) 1.18f else 1.36f).sp,
            letterSpacing = ((if (boldFont) -0.018f else -0.01f) * bgFontSp).sp,
            fontWeight = if (boldFont) FontWeight.Bold else FontWeight.Medium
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
        .let { base ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lineBlurDp > 0.08f) {
                base.blur(radius = lineBlurDp.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
            } else base
        }
        .clickable(onClick = onTap)

    if (line.isInstrumental) {
        val instDur = (line.endMs - line.startMs).coerceAtLeast(1000L).toFloat()
        Canvas(modifier = colMod.height(34.dp).padding(vertical = 4.dp)) {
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

    val (mainWords, bgWords) = remember(line) { groupDesktopLineWords(line) }
    val animateWords = isActive || isSettling

    if (mainWords.isEmpty() && bgWords.isEmpty()) {
        val resolvedLineStyle = remember(line.text, mainStyle) { resolveLyricTextStyle(line.text, mainStyle) }
        Text(text = line.text, color = Color.White, style = resolvedLineStyle, modifier = colMod)
        return
    }

    val mainSpaceDp = remember(fontSizeSp) { (fontSizeSp * 0.26f).dp }
    val mainLineGapDp = remember(fontSizeSp) { (fontSizeSp * 0.14f).dp }
    val bgSpaceDp = remember(bgFontSp) { (bgFontSp * 0.26f).dp }
    val bgLineGapDp = remember(bgFontSp) { (bgFontSp * 0.12f).dp }

    Column(modifier = colMod) {
        if (mainWords.isNotEmpty()) {
            LyricWordWrapLayout(
                horizontalGap = mainSpaceDp,
                verticalGap = mainLineGapDp,
                modifier = Modifier.fillMaxWidth()
            ) {
                mainWords.forEach { grp ->
                    DesktopKaraokeWordGroup(
                        group = grp,
                        lineEndMs = line.endMs,
                        animateWords = animateWords,
                        isActiveLine = isActive,
                        isPassedLine = isPassed,
                        nowMsProvider = nowMsProvider,
                        measurer = measurer,
                        style = mainStyle,
                        fontSizeSp = fontSizeSp,
                        reduceMotion = reduceMotion,
                        enableGlow = enableGlow
                    )
                }
            }
        }
        if (bgWords.isNotEmpty()) {
            val bgAlpha by animateFloatAsState(if (isActive) 0.96f else 0.84f, tween(250), label = "dxBgAlpha")
            Spacer(Modifier.height((fontSizeSp * 0.18f).dp))
            LyricWordWrapLayout(
                horizontalGap = bgSpaceDp,
                verticalGap = bgLineGapDp,
                modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = bgAlpha }
            ) {
                bgWords.forEach { grp ->
                    DesktopKaraokeWordGroup(
                        group = grp,
                        lineEndMs = line.endMs,
                        animateWords = animateWords,
                        isActiveLine = isActive,
                        isPassedLine = isPassed,
                        nowMsProvider = nowMsProvider,
                        measurer = measurer,
                        style = bgStyle,
                        fontSizeSp = bgFontSp,
                        reduceMotion = reduceMotion,
                        enableGlow = enableGlow
                    )
                }
            }
        }
    }
}

/**
 * Renders one REAL intact word (`group.fullText`):
 * - For Latin/Greek/Cyrillic/CJK words (`canSplitLetters`): slices the FULL shaped `wordLayout`
 *   horizontally using exact `getBoundingBox(i)` boundaries — **100% native kerning, zero `i s p e`
 *   spacing bugs, zero width jumps**, with independent per-letter lift (`ty`), emphasis scale,
 *   proportional `emPx`-scaled padding, and decaying held-word glow (`> 1500ms`)!
 * - For Devanagari / connected scripts (e.g. Hindi `"हमें"`, `"सज़ा"`): renders as ONE intact shaped
 *   word with silky continuous sweep, wobble, lift, and decaying held-word glow (never breaks matras
 *   or stacks syllables vertically!).
 */
@Composable
private fun DesktopKaraokeWordGroup(
    group: DesktopLyricWordGroup,
    lineEndMs: Long,
    animateWords: Boolean,
    isActiveLine: Boolean,
    isPassedLine: Boolean,
    nowMsProvider: () -> Double,
    measurer: TextMeasurer,
    style: TextStyle,
    fontSizeSp: Float,
    reduceMotion: Boolean,
    enableGlow: Boolean
) {
    val durMs = (group.endMs - group.startMs).coerceAtLeast(120L)
    val isLongWord = durMs > LONG_WORD_THRESHOLD_MS
    val bgDim = if (group.isBackground) 0.78f else 1f
    val isComplex = remember(group.fullText) { hasComplexScript(group.fullText) }
    val wordStyle = remember(group.fullText, style) { resolveLyricTextStyle(group.fullText, style) }

    if (!animateWords) {
        Text(
            text = group.fullText,
            color = Color.White.copy(alpha = (if (isPassedLine) 1f else 0.90f) * bgDim),
            style = wordStyle,
            maxLines = if (isComplex) Int.MAX_VALUE else 1,
            softWrap = isComplex,
            overflow = TextOverflow.Visible
        )
        return
    }

    val useLetterWave = !reduceMotion && canSplitLetters(group.fullText)
    val wordDurF = durMs.toFloat()
    val swipeLeadMs = wordDurF * 0.1f
    val swipeDurMs = maxOf(wordDurF * 1.6f, 180f) // Matches web Nl = 1.6, Pl = 0.1
    val letterTimings = remember(group.fullText, durMs, useLetterWave) {
        if (useLetterWave) computeLetterWaveTimings(group.fullText.length, wordDurF, swipeDurMs, swipeLeadMs)
        else emptyList()
    }

    val wordMod = Modifier.graphicsLayer {
        if (reduceMotion) return@graphicsLayer
        val nowMs = nowMsProvider()
        val elapsed = (nowMs - group.startMs).toFloat()
        if (elapsed < 0f) return@graphicsLayer
        val emPx = fontSizeSp.sp.toPx()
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
        translationY = ty
        scaleX = emphasis
        scaleY = emphasis
        transformOrigin = TransformOrigin(0.5f, 0.68f)
    }

    val density = LocalDensity.current
    val wordLayout = remember(group.fullText, wordStyle, isComplex) {
        measurer.measure(
            text = group.fullText,
            style = wordStyle,
            maxLines = if (isComplex) Int.MAX_VALUE else 1,
            softWrap = isComplex,
            overflow = TextOverflow.Visible
        )
    }
    val wDp = remember(wordLayout, density.density) { with(density) { wordLayout.size.width.toDp() } }
    val hDp = remember(wordLayout, density.density) { with(density) { wordLayout.size.height.toDp() } }

    if (useLetterWave) {
        val count = group.fullText.length.coerceAtLeast(1)
        // Compute non-overlapping horizontal clip bands strictly from the FULL shaped wordLayout,
        // guarding against surrogate pairs/combining marks that can return reversed/invalid boxes.
        val bandEdges = remember(wordLayout, count) {
            val totalW = wordLayout.size.width.toFloat().coerceAtLeast(0f)
            val textLen = wordLayout.layoutInput.text.length
            val boxes = List(count) { i ->
                val safeIdx = i.coerceIn(0, (textLen - 1).coerceAtLeast(0))
                runCatching { wordLayout.getBoundingBox(safeIdx) }.getOrNull()
            }
            val rawEdges = FloatArray(count + 1) { idx ->
                when (idx) {
                    0 -> 0f
                    count -> totalW
                    else -> {
                        val prev = boxes[idx - 1]
                        val cur = boxes[idx]
                        if (prev != null && cur != null) (prev.right + cur.left) * 0.5f
                        else (totalW * idx) / count
                    }
                }
            }
            for (k in 1..count) {
                if (rawEdges[k] < rawEdges[k - 1]) rawEdges[k] = rawEdges[k - 1]
            }
            rawEdges
        }

        val maxLetterEndMs = remember(letterTimings) {
            letterTimings.maxOfOrNull { it.delayMs + it.durationMs } ?: LETTER_WAVE_DUR_MS
        }

        // Helper values computed once outside draw passes; each pass reads live frameClockMs directly
        // and collapses to single-draw fast paths before/after the active wave window.
        Box(modifier = wordMod.size(wDp, hDp)) {
            // Pass 1: Crisp dim white base letters riding the per-letter vertical wave
            Canvas(modifier = Modifier.fillMaxSize()) {
                val nowMs = nowMsProvider()
                val elapsed = (nowMs - group.startMs).toFloat()
                val emPx = fontSizeSp.sp.toPx()
                val dimColor = Color.White.copy(alpha = 0.40f * bgDim)
                if (elapsed <= 0f) {
                    drawText(textLayoutResult = wordLayout, color = dimColor)
                    return@Canvas
                }
                if (elapsed >= maxLetterEndMs) {
                    val settledTy = if (isActiveLine) {
                        WAVE_SETTLE_EM * emPx
                    } else {
                        val outT = ((nowMs - lineEndMs).toFloat() / 520f).coerceIn(0f, 1f)
                        dlerp(WAVE_SETTLE_EM * emPx, 0f, deskEaseOut(outT))
                    }
                    withTransform({ translate(top = settledTy) }) {
                        drawText(textLayoutResult = wordLayout, color = dimColor)
                    }
                    return@Canvas
                }
                val padX = emPx * 0.55f
                val padY = emPx * 0.65f
                for (i in 0 until count) {
                    val timing = letterTimings.getOrNull(i) ?: LetterWaveTiming(0f, LETTER_WAVE_DUR_MS)
                    val lt = ((elapsed - timing.delayMs) / timing.durationMs.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    var ty = 0f
                    var emp = 1f
                    if (lt > 0f) {
                        ty = if (lt < WAVE_PEAK_OFFSET) {
                            dlerp(0f, WAVE_PEAK_EM * emPx, deskEaseInOut(lt / WAVE_PEAK_OFFSET))
                        } else {
                            dlerp(WAVE_PEAK_EM * emPx, WAVE_SETTLE_EM * emPx, deskEaseOut((lt - WAVE_PEAK_OFFSET) / (1f - WAVE_PEAK_OFFSET)))
                        }
                        if (!isActiveLine) {
                            val outT = ((nowMs - lineEndMs).toFloat() / 500f).coerceIn(0f, 1f)
                            ty = dlerp(ty, 0f, deskEaseOut(outT))
                        }
                        if (isLongWord) {
                            emp = if (lt < WAVE_PEAK_OFFSET) dlerp(1f, LONG_WORD_EMPHASIS_SCALE, deskEaseInOut(lt / WAVE_PEAK_OFFSET))
                            else dlerp(LONG_WORD_EMPHASIS_SCALE, 1f, deskEaseOut((lt - WAVE_PEAK_OFFSET) / (1f - WAVE_PEAK_OFFSET)))
                        }
                    }
                    val left = if (i == 0) -padX else bandEdges[i]
                    val right = if (i == count - 1) bandEdges[count] + padX else bandEdges[i + 1]
                    val pivot = Offset((bandEdges[i] + bandEdges[i + 1]) * 0.5f, size.height * 0.72f)
                    clipRect(left = left, top = -padY, right = right, bottom = size.height + padY) {
                        withTransform({
                            translate(top = ty)
                            scale(scaleX = emp, scaleY = emp, pivot = pivot)
                        }) {
                            drawText(textLayoutResult = wordLayout, color = dimColor)
                        }
                    }
                }
            }

            // Pass 2: Truly unclipped soft halo for long held words (> 1500ms) — expanded saveLayer prevents
            // Android's word-sized Offscreen buffer from chopping the Gaussian shadow into a rectangle.
            if (enableGlow && isLongWord) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val nowMs = nowMsProvider()
                    val elapsed = (nowMs - group.startMs).toFloat()
                    if (elapsed < 0f || w <= 0f || h <= 0f) return@Canvas
                    val swipeT = ((elapsed + swipeLeadMs) / swipeDurMs).coerceIn(0f, 1f)
                    if (swipeT <= 0f) return@Canvas
                    val glowDur = maxOf(durMs * 1.2f, 1200f)
                    val gt = (elapsed / glowDur).coerceIn(0f, 1f)
                    val peak = LONG_WORD_GLOW_PEAK_ALPHA * bgDim
                    val raw = if (gt < 0.16f) dlerp(0f, peak, deskEaseOut(gt / 0.16f))
                    else dlerp(peak, 0f, deskEaseOut((gt - 0.16f) / 0.84f))
                    val glowAlpha = (if (!isActiveLine) raw * 0.4f else raw) * (swipeT / 0.25f).coerceIn(0f, 1f)
                    if (glowAlpha <= 0.02f) return@Canvas
                    val emPx = fontSizeSp.sp.toPx()
                    val solidX = dlerp(SWIPE_START_FROM, SWIPE_START_TO, swipeT) * w
                    val fadeX = dlerp(SWIPE_END_FROM, SWIPE_END_TO, swipeT) * w
                    val avgTy = if (isActiveLine) {
                        WAVE_SETTLE_EM * emPx
                    } else {
                        val outT = ((nowMs - lineEndMs).toFloat() / 520f).coerceIn(0f, 1f)
                        dlerp(WAVE_SETTLE_EM * emPx, 0f, deskEaseOut(outT))
                    }
                    val drawGlow = {
                        withTransform({ translate(top = avgTy) }) {
                            drawText(
                                textLayoutResult = wordLayout,
                                color = Color.White.copy(alpha = (glowAlpha * 0.10f).coerceIn(0f, 1f)),
                                shadow = Shadow(
                                    color = Color.White.copy(alpha = glowAlpha.coerceIn(0f, 1f)),
                                    offset = Offset.Zero,
                                    blurRadius = emPx * 0.42f
                                )
                            )
                        }
                    }
                    if (solidX >= w) {
                        drawGlow()
                    } else {
                        val bleed = emPx * 1.8f
                        val nc = drawContext.canvas.nativeCanvas
                        val saveCount = nc.saveLayer(-bleed, -bleed, w + bleed, h + bleed, null)
                        drawGlow()
                        val gradStart = solidX
                        val gradEnd = (fadeX + emPx * 0.70f).coerceAtLeast(gradStart + emPx * 0.50f)
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Black, Color.Transparent),
                                startX = gradStart,
                                endX = gradEnd
                            ),
                            topLeft = Offset(-bleed, -bleed),
                            size = Size(w + bleed * 2f, h + bleed * 2f),
                            blendMode = BlendMode.DstIn
                        )
                        nc.restoreToCount(saveCount)
                    }
                }
            }

            // Pass 3: Continuous sub-pixel horizontal gradient sweep (collapses to 1 draw once settled)
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            ) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas
                val nowMs = nowMsProvider()
                val elapsed = (nowMs - group.startMs).toFloat()
                val swipeT = ((elapsed + swipeLeadMs) / swipeDurMs).coerceIn(0f, 1f)
                if (swipeT <= 0f) return@Canvas

                val emPx = fontSizeSp.sp.toPx()
                val padX = emPx * 0.28f
                val padY = emPx * 0.45f
                val solidX = dlerp(SWIPE_START_FROM, SWIPE_START_TO, swipeT) * w
                val fadeX = dlerp(SWIPE_END_FROM, SWIPE_END_TO, swipeT) * w
                if (fadeX <= 0f) return@Canvas

                if (solidX >= w && elapsed >= maxLetterEndMs) {
                    val settledTy = if (isActiveLine) {
                        WAVE_SETTLE_EM * emPx
                    } else {
                        val outT = ((nowMs - lineEndMs).toFloat() / 520f).coerceIn(0f, 1f)
                        dlerp(WAVE_SETTLE_EM * emPx, 0f, deskEaseOut(outT))
                    }
                    withTransform({ translate(top = settledTy) }) {
                        drawText(textLayoutResult = wordLayout, color = Color.White.copy(alpha = bgDim))
                    }
                    return@Canvas
                }

                val litRight = if (solidX >= w) w + padX else fadeX.coerceIn(1f, w + padX)
                clipRect(left = -padX, top = -padY, right = litRight, bottom = h + padY) {
                    for (i in 0 until count) {
                        val timing = letterTimings.getOrNull(i) ?: LetterWaveTiming(0f, LETTER_WAVE_DUR_MS)
                        val lt = ((elapsed - timing.delayMs) / timing.durationMs.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        var ty = 0f
                        var emp = 1f
                        if (lt > 0f) {
                            ty = if (lt < WAVE_PEAK_OFFSET) {
                                dlerp(0f, WAVE_PEAK_EM * emPx, deskEaseInOut(lt / WAVE_PEAK_OFFSET))
                            } else {
                                dlerp(WAVE_PEAK_EM * emPx, WAVE_SETTLE_EM * emPx, deskEaseOut((lt - WAVE_PEAK_OFFSET) / (1f - WAVE_PEAK_OFFSET)))
                            }
                            if (!isActiveLine) {
                                val outT = ((nowMs - lineEndMs).toFloat() / 500f).coerceIn(0f, 1f)
                                ty = dlerp(ty, 0f, deskEaseOut(outT))
                            }
                            if (isLongWord) {
                                emp = if (lt < WAVE_PEAK_OFFSET) dlerp(1f, LONG_WORD_EMPHASIS_SCALE, deskEaseInOut(lt / WAVE_PEAK_OFFSET))
                                else dlerp(LONG_WORD_EMPHASIS_SCALE, 1f, deskEaseOut((lt - WAVE_PEAK_OFFSET) / (1f - WAVE_PEAK_OFFSET)))
                            }
                        }
                        val left = if (i == 0) -padX else bandEdges[i]
                        val right = minOf(if (i == count - 1) bandEdges[count] + padX else bandEdges[i + 1], litRight)
                        if (right <= left) continue
                        val pivot = Offset((bandEdges[i] + bandEdges[i + 1]) * 0.5f, h * 0.72f)
                        clipRect(left = left, top = -padY, right = right, bottom = h + padY) {
                            withTransform({
                                translate(top = ty)
                                scale(scaleX = emp, scaleY = emp, pivot = pivot)
                            }) {
                                drawText(
                                    textLayoutResult = wordLayout,
                                    color = Color.White.copy(alpha = bgDim)
                                )
                            }
                        }
                    }

                    // Apply true continuous gradient mask across the entire lifted word using UNCLAMPED solidX
                    if (solidX < w) {
                        val gradStart = solidX
                        val gradEnd = fadeX.coerceAtLeast(gradStart + 1f)
                        val rectLeft = gradStart.coerceAtLeast(-padX)
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Black, Color.Transparent),
                                startX = gradStart,
                                endX = gradEnd
                            ),
                            topLeft = Offset(rectLeft, -padY),
                            size = Size((litRight - rectLeft + 1f).coerceAtLeast(1f), h + padY * 2f),
                            blendMode = BlendMode.DstIn
                        )
                    }
                }
            }
        }
        return
    }

    // Connected scripts (Hindi / Devanagari / Arabic): intact word, zero matra break, silky swipe + decaying glow!
    Box(modifier = wordMod) {
        Text(
            text = group.fullText,
            color = Color.White.copy(alpha = 0.40f * bgDim),
            style = wordStyle,
            maxLines = if (isComplex) Int.MAX_VALUE else 1,
            softWrap = isComplex,
            overflow = TextOverflow.Visible
        )
        // Truly unclipped soft glow halo pass for held words (> 1500ms) — expanded saveLayer prevents
        // any rectangular border clipping around the Gaussian shadow on Hindi / connected scripts too.
        if (enableGlow && isLongWord) {
            Canvas(modifier = Modifier.size(wDp, hDp)) {
                val w = size.width
                val h = size.height
                val elapsed = (nowMsProvider() - group.startMs).toFloat()
                if (elapsed < 0f || w <= 0f || h <= 0f) return@Canvas
                val t = ((elapsed + swipeLeadMs) / swipeDurMs).coerceIn(0f, 1f)
                if (t <= 0f) return@Canvas
                val glowDur = maxOf(durMs * 1.2f, 1200f)
                val gt = (elapsed / glowDur).coerceIn(0f, 1f)
                val peak = LONG_WORD_GLOW_PEAK_ALPHA * bgDim
                val raw = if (gt < 0.16f) dlerp(0f, peak, deskEaseOut(gt / 0.16f))
                else dlerp(peak, 0f, deskEaseOut((gt - 0.16f) / 0.84f))
                val glowAlpha = (if (!isActiveLine) raw * 0.4f else raw) * (t / 0.25f).coerceIn(0f, 1f)
                if (glowAlpha > 0.02f) {
                    val emPx = fontSizeSp.sp.toPx()
                    val solidX = dlerp(SWIPE_START_FROM, SWIPE_START_TO, t) * w
                    val fadeX = dlerp(SWIPE_END_FROM, SWIPE_END_TO, t) * w
                    val drawGlow = {
                        drawText(
                            textLayoutResult = wordLayout,
                            color = Color.White.copy(alpha = (glowAlpha * 0.10f).coerceIn(0f, 1f)),
                            shadow = Shadow(
                                color = Color.White.copy(alpha = glowAlpha.coerceIn(0f, 1f)),
                                offset = Offset.Zero,
                                blurRadius = emPx * 0.42f
                            )
                        )
                    }
                    if (solidX >= w) {
                        drawGlow()
                    } else {
                        val bleed = emPx * 1.8f
                        val nc = drawContext.canvas.nativeCanvas
                        val saveCount = nc.saveLayer(-bleed, -bleed, w + bleed, h + bleed, null)
                        drawGlow()
                        val gradStart = solidX
                        val gradEnd = (fadeX + emPx * 0.70f).coerceAtLeast(gradStart + emPx * 0.50f)
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Black, Color.Transparent),
                                startX = gradStart,
                                endX = gradEnd
                            ),
                            topLeft = Offset(-bleed, -bleed),
                            size = Size(w + bleed * 2f, h + bleed * 2f),
                            blendMode = BlendMode.DstIn
                        )
                        nc.restoreToCount(saveCount)
                    }
                }
            }
        }
        Canvas(
            modifier = Modifier
                .size(wDp, hDp)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            val elapsed = (nowMsProvider() - group.startMs).toFloat()
            val emPx = fontSizeSp.sp.toPx()
            val padX = emPx * 0.45f
            val padY = emPx * 0.50f
            val t = ((elapsed + swipeLeadMs) / swipeDurMs).coerceIn(0f, 1f)
            if (t <= 0f) return@Canvas

            val solidX = dlerp(SWIPE_START_FROM, SWIPE_START_TO, t) * w
            val fadeX = dlerp(SWIPE_END_FROM, SWIPE_END_TO, t) * w
            if (fadeX <= 0f) return@Canvas
            if (solidX >= w) {
                drawText(textLayoutResult = wordLayout, color = Color.White.copy(alpha = bgDim))
                return@Canvas
            }
            val clipRight = fadeX.coerceIn(1f, w + padX)
            clipRect(left = -padX, top = -padY, right = clipRight, bottom = h + padY) {
                drawText(textLayoutResult = wordLayout, color = Color.White.copy(alpha = bgDim))
                val maskEnd = fadeX.coerceAtLeast(solidX + 1f)
                val rectLeft = solidX.coerceAtLeast(-padX)
                drawRect(
                    brush = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = solidX, endX = maskEnd),
                    topLeft = Offset(rectLeft, -padY),
                    size = Size((clipRight - rectLeft + 1f).coerceAtLeast(1f), h + padY * 2f),
                    blendMode = BlendMode.DstIn
                )
            }
        }
    }
}

@Composable
internal fun DesktopKaraokePeekLine(
    line: LyricLine,
    nowMs: Long,
    boldFont: Boolean = false,
    modifier: Modifier = Modifier
) {
    val style = remember(boldFont) {
        TextStyle(
            fontFamily = if (boldFont) LyricsBoldFontFamily else AxioFontFamily,
            fontSize = 12.5.sp,
            lineHeight = 16.sp,
            letterSpacing = if (boldFont) (-0.02f * 12.5f).sp else 0.sp,
            fontWeight = if (boldFont) FontWeight.Bold else FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
    }
    val (mainWords, _) = remember(line) { groupDesktopLineWords(line) }
    if (mainWords.isEmpty()) {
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
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clip(RoundedCornerShape(4.dp))
    ) {
        mainWords.forEach { w ->
            val dur = (w.endMs - w.startMs).coerceAtLeast(100L).toFloat()
            val t = ((nowMs - w.startMs).toFloat() / dur).coerceIn(0f, 1f)
            val isComplex = remember(w.fullText) { hasComplexScript(w.fullText) }
            val wStyle = remember(w.fullText, style) { resolveLyricTextStyle(w.fullText, style) }
            Box {
                Text(w.fullText, color = Color.White.copy(alpha = 0.32f), style = wStyle, maxLines = if (isComplex) Int.MAX_VALUE else 1, softWrap = isComplex, overflow = TextOverflow.Visible)
                if (t > 0f) {
                    Text(
                        w.fullText,
                        color = Color.White.copy(alpha = 0.96f),
                        style = wStyle,
                        maxLines = if (isComplex) Int.MAX_VALUE else 1,
                        softWrap = isComplex,
                        overflow = TextOverflow.Visible,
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
