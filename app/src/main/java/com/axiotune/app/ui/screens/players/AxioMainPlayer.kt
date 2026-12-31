package com.axiotune.app.ui.screens.players

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.axiotune.app.model.RepeatMode
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioPlayPauseGlyph
import com.axiotune.app.ui.components.AxioSkipButton
import com.axiotune.app.ui.components.BitChordAmbientBackdrop
import com.axiotune.app.ui.components.BitChordBackdropCache
import com.axiotune.app.ui.components.FrostedGlassBox
import com.axiotune.app.ui.components.LivePosterSurface
import com.axiotune.app.ui.components.LocalPlayerDock
import com.axiotune.app.ui.components.ProvideBackdropBlur
import com.axiotune.app.ui.components.ThinSlider
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.theme.AxioColors
import com.axiotune.app.ui.theme.formatBytes
import com.axiotune.app.ui.theme.formatTime
import kotlinx.coroutines.launch
import kotlin.math.abs

// Exact prototype easing: cubic-bezier(.32, .72, 0, 1) over 650ms
private val FLOW_EASE = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private const val FLOW_MS = 650

private fun axLerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * AxioTune Main Player:
 * - Same fluid ambient shader backdrop as Apple Music Player (`BitChordAmbientBackdrop`)
 * - Real GPU frosted glass (`FrostedGlassBox` over `BackdropBlurSource`) for menus & pills
 * - No top back / three-dot buttons on main stage (kept shifted up cleanly); three-dot stays in Lyrics/Queue
 * - Tap center poster for real options menu (Start radio, Play next, Add to queue, Download, Remove from cache, Open album, Open artist, Song info)
 * - Live interactive 3D Cover Flow swipe following finger & smooth transition on track change
 * - Tiny live word-by-word karaoke peek line on main stage
 * - Exact Desktop AxioTune `cinematic` lyrics engine (`AxioDesktopLyricsPanel`)
 * - Continuous `openFraction` docking animation back into the MiniPlayer pill.
 */
@Composable
fun AxioMainPlayerScreen(
    track: Track,
    state: PlayerUiState,
    openFraction: Float,
    lyricsOpen: Boolean,
    queueOpen: Boolean,
    isTrackCached: (String) -> Boolean,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onClosePanels: () -> Unit,
    onOpenMore: (Track) -> Unit,
    onStartRadio: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onDownloadOrDelete: (Track) -> Unit,
    onRemoveFromCache: (Track) -> Unit,
    onOpenAlbum: (Track) -> Unit,
    onOpenArtist: (String) -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleLike: (Track) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> },
    onSelectLyricSource: (Int) -> Unit,
    onAdjustLyricsOffset: (Long) -> Unit
) {
    val panelOpen = lyricsOpen || queueOpen
    val isLiked = state.likes.any { it.id == track.id }
    val isDownloaded = state.downloads.any { it.track.id == track.id }
    val activeDlProgress = state.downloadProgress[track.id]
    val cachedNow by produceState(initialValue = false, track.id, state.downloads) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { isTrackCached(track.id) }
    }
    val reduce = state.settings.reduceMotion
    val animMs = if (reduce) 0 else FLOW_MS
    val scope = rememberCoroutineScope()
    val localDensity = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val dock = LocalPlayerDock.current

    var menuOpen by remember { mutableStateOf(false) }
    var posterOptionsOpen by remember { mutableStateOf(false) }
    var songInfoOpen by remember { mutableStateOf(false) }

    LaunchedEffect(panelOpen) {
        if (!panelOpen) menuOpen = false
    }

    BackHandler(enabled = songInfoOpen || posterOptionsOpen || menuOpen) {
        when {
            songInfoOpen -> songInfoOpen = false
            posterOptionsOpen -> posterOptionsOpen = false
            menuOpen -> menuOpen = false
        }
    }

    var stageOriginX by remember { mutableFloatStateOf(0f) }
    var stageOriginY by remember { mutableFloatStateOf(0f) }

    // Dismiss/open continuity: fade backdrop steadily so underlying screen & waiting mini-player slot show through,
    // peel neighbor cards early, and keep the actual flying poster solid (alpha = 1f) straight into the mini-player tray.
    val collapse = (1f - openFraction).coerceIn(0f, 1f)
    val backdropAlpha = ((openFraction - 0.08f) / 0.84f).coerceIn(0f, 1f)
    val chromeAlpha = ((openFraction - 0.44f) / 0.48f).coerceIn(0f, 1f)
    val neighborReveal = ((openFraction - 0.62f) / 0.36f).coerceIn(0f, 1f)

    // Interactive horizontal swipe state (-1f = next, 0f = current, +1f = prev)
    val swipeProgress = remember { Animatable(0f) }
    var isSwitching by remember { mutableStateOf(false) }

    val view = LocalView.current
    DisposableEffect(lyricsOpen && state.settings.keepScreenOnLyrics) {
        val active = lyricsOpen && state.settings.keepScreenOnLyrics
        if (active) view.keepScreenOn = true
        onDispose { if (active) view.keepScreenOn = false }
    }

    val panelFrac by animateFloatAsState(
        targetValue = if (panelOpen) 1f else 0f,
        animationSpec = tween(animMs, easing = FLOW_EASE),
        label = "axioPanelFrac"
    )

    val progress = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    val effectiveMs = (state.positionMs + state.lyricsOffsetMs).coerceAtLeast(0L)

    val filteredLyricLines = remember(state.lyricsSources, state.selectedLyricIndex) {
        state.lyricsSources.getOrNull(state.selectedLyricIndex)?.lines.orEmpty()
            .filter { !it.isInstrumental && it.text.isNotBlank() }
    }
    // Current active LyricLine for the tiny live word-by-word karaoke peek line
    val activeLyricLine = remember(filteredLyricLines, effectiveMs) {
        if (filteredLyricLines.isEmpty()) null
        else filteredLyricLines[filteredLyricLines.indexOfLast { effectiveMs >= it.startMs }.coerceAtLeast(0)]
    }
    val latestPositionMs by rememberUpdatedState(state.positionMs)

    // Queue neighbor tracks for 3D Cover Flow (`-1 = prev`, `0 = cur`, `+1 = next`) — respect repeat/shuffle bounds.
    val allowWrap = state.repeatMode == RepeatMode.ALL || state.shuffle
    val prevTrack = remember(state.queue, state.queueIndex, track.id, allowWrap) {
        when {
            state.queue.size <= 1 -> null
            state.queueIndex > 0 -> state.queue.getOrNull(state.queueIndex - 1)
            allowWrap -> state.queue.lastOrNull()?.takeIf { it.id != track.id }
            else -> null
        }
    }
    val nextTrack = remember(state.queue, state.queueIndex, track.id, allowWrap) {
        when {
            state.queue.size <= 1 -> null
            state.queueIndex in 0 until state.queue.lastIndex -> state.queue.getOrNull(state.queueIndex + 1)
            allowWrap -> state.queue.firstOrNull()?.takeIf { it.id != track.id }
            else -> null
        }
    }

    fun triggerSwipeNext() {
        if (isSwitching || nextTrack == null) return
        isSwitching = true
        scope.launch {
            try {
                swipeProgress.animateTo(-1f, tween(if (reduce) 0 else 280, easing = FLOW_EASE))
                onNext()
                swipeProgress.snapTo(0f)
            } finally {
                isSwitching = false
            }
        }
    }

    fun triggerSwipePrev() {
        if (isSwitching) return
        if (latestPositionMs > 3000L || prevTrack == null) {
            onPrev()
            return
        }
        isSwitching = true
        scope.launch {
            try {
                swipeProgress.animateTo(1f, tween(if (reduce) 0 else 280, easing = FLOW_EASE))
                onPrev()
                swipeProgress.snapTo(0f)
            } finally {
                isSwitching = false
            }
        }
    }

    // Dim & gently recess underlying stage whenever an option modal/menu is open
    val overlayDimFrac by animateFloatAsState(
        targetValue = if (posterOptionsOpen || songInfoOpen) 1f else 0f,
        animationSpec = tween(if (reduce) 0 else 220, easing = FLOW_EASE),
        label = "axOverlayDim"
    )
    val stageRecessAlpha = 1f - overlayDimFrac * 0.78f
    val stageRecessScale = 1f - overlayDimFrac * 0.035f

    val context = LocalContext.current
    var frostCover by remember(track.coverUrl) {
        mutableStateOf<ImageBitmap?>(
            BitChordBackdropCache.blurOf(track.coverUrl) ?: BitChordBackdropCache.meshOf(track.coverUrl)
        )
    }
    LaunchedEffect(track.coverUrl) {
        val loaded = BitChordBackdropCache.load(context, track.coverUrl)
        frostCover = loaded.second ?: loaded.first
    }

    // Never wrap BitChordAmbientBackdrop (contains GLSurfaceView) in LayerBackdrop:
    // recording a SurfaceView into a GraphicsLayer while scaled RenderEffect nodes animate
    // on top triggers HWUI clipping/black borders. Sample the cached CPU ImageBitmap instead.
    ProvideBackdropBlur(state = null, fallbackImage = frostCover) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = backdropAlpha }
            ) {
                BitChordAmbientBackdrop(
                    coverUrl = track.coverUrl,
                    showFullBlur = panelOpen,
                    brightness = state.settings.backdropBrightness,
                    isPlaying = state.isPlaying,
                    activeOnScreen = openFraction > 0.04f,
                    enableFluidShader = state.settings.ambientBlur && !reduce
                )
            }

            // Full-screen dim scrim placed cleanly ABOVE stage chrome (zIndex 28) & BELOW modals (zIndex 30+)
            if (menuOpen || posterOptionsOpen || songInfoOpen || overlayDimFrac > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(28f)
                        .background(
                            if (posterOptionsOpen || songInfoOpen || overlayDimFrac > 0.01f) {
                                Color.Black.copy(alpha = 0.64f * overlayDimFrac)
                            } else Color.Transparent
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            menuOpen = false
                            posterOptionsOpen = false
                            songInfoOpen = false
                        }
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = stageRecessScale
                        scaleY = stageRecessScale
                    }
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            val pos = coords.localToRoot(Offset.Zero)
                            stageOriginX = pos.x
                            stageOriginY = pos.y
                        }
                    }
            ) {
                val maxW = maxWidth
                val maxH = maxHeight
                val maxWPx = with(localDensity) { maxW.toPx() }
                val swipe = swipeProgress.value // -1f -> next comes center, +1f -> prev comes center

                // Shifted cleanly HIGHER since top back / three-dot buttons are removed on main stage
                val flowSize = (minOf(maxW * 0.84f, maxH - 360.dp)).coerceAtLeast(150.dp)
                val flowTop = 26.dp + ((maxH - 388.dp - flowSize) / 2f).coerceAtLeast(0.dp)
                val slotOffsetDp = flowSize * 0.66f

                val openCenterSize = lerp(flowSize, 62.dp, panelFrac)
                val openCenterX = lerp((maxW - flowSize) / 2f, 24.dp, panelFrac)
                val openCenterY = lerp(flowTop, 50.dp, panelFrac)
                val openCenterCorner = lerp(12.dp, 8.dp, panelFrac)

                // Exact GPU-interpolated poster flight: single LivePosterSurface node across ALL states
                // (never torn down/remounted mid-drag, never ghost-faded at openFraction < 0.35f, zero per-frame layout).
                val miniRect = dock?.miniArtOnScreen()
                val hasMiniTarget = miniRect != null && !panelOpen
                val openCenterSizePx = with(localDensity) { openCenterSize.toPx() }.coerceAtLeast(1f)
                val openCenterXPx = with(localDensity) { openCenterX.toPx() }
                val openCenterYPx = with(localDensity) { openCenterY.toPx() }
                val flowSizePx = with(localDensity) { flowSize.toPx() }
                val flowTopPx = with(localDensity) { flowTop.toPx() }

                val flightScaleX: Float
                val flightScaleY: Float
                val flightTx: Float
                val flightTy: Float
                val targetScreenCornerDp: androidx.compose.ui.unit.Dp
                if (miniRect != null && !panelOpen) {
                    val targetX = miniRect.left - stageOriginX
                    val targetY = miniRect.top - stageOriginY
                    val targetScaleX = (miniRect.width / openCenterSizePx).coerceIn(0.05f, 1f)
                    val targetScaleY = (miniRect.height / openCenterSizePx).coerceIn(0.05f, 1f)
                    flightScaleX = axLerp(1f, targetScaleX, collapse)
                    flightScaleY = axLerp(1f, targetScaleY, collapse)
                    flightTx = axLerp(openCenterXPx, targetX, collapse)
                    flightTy = axLerp(openCenterYPx, targetY, collapse)
                    targetScreenCornerDp = lerp(openCenterCorner, dock.miniArtCorner(), collapse)
                } else {
                    flightScaleX = 1f
                    flightScaleY = 1f
                    flightTx = openCenterXPx
                    flightTy = openCenterYPx + if (panelOpen) 0f else collapse * with(localDensity) { 180.dp.toPx() }
                    targetScreenCornerDp = openCenterCorner
                }

                // Publish exact center-to-center travel distance so finger drag tracks the poster 1:1.
                val computedTravelPx = if (miniRect != null) {
                    val openCenterYScreen = stageOriginY + flowTopPx + flowSizePx / 2f
                    (miniRect.center.y - openCenterYScreen).coerceAtLeast(280f)
                } else {
                    0f
                }
                SideEffect {
                    if (computedTravelPx > 0f) dock?.posterTravelPx = computedTravelPx
                }

                // Neighbor Cover Flow cards peel gently outward & fade early so the active poster detaches solo.
                val neighborStageAlpha = (1f - panelFrac) * neighborReveal
                if (neighborStageAlpha > 0.02f) {
                    val sideScaleBase = 0.74f
                    val peelDp = 28.dp * (1f - neighborReveal)

                    @Composable
                    fun CoverFlowNeighbor(neighborTrack: Track, slot: Float) {
                        val rel = slot + swipe // 0 = center, ±1 = side
                        val absRel = abs(rel).coerceIn(0f, 1.8f)
                        val scale = axLerp(1f, sideScaleBase, absRel.coerceIn(0f, 1f))
                        val cardAlpha = (neighborStageAlpha * axLerp(1f, 0.70f, absRel.coerceIn(0f, 1f)) *
                            (1f - ((absRel - 1f).coerceAtLeast(0f) * 1.4f))).coerceIn(0f, 1f)
                        val rotY = (-rel * 34f).coerceIn(-45f, 45f)
                        val peelSign = if (slot < 0f) -1f else 1f
                        val cardCenterX = maxW / 2f + slotOffsetDp * rel + peelDp * peelSign
                        val drawSize = flowSize * scale
                        val drawY = flowTop + (flowSize - drawSize) / 2f
                        Box(
                            modifier = Modifier
                                .offset(x = cardCenterX - drawSize / 2f, y = drawY)
                                .size(drawSize)
                                .zIndex(if (absRel < 0.45f) 11f else 8f)
                                .graphicsLayer {
                                    alpha = cardAlpha
                                    rotationY = rotY
                                    cameraDistance = 12f * density
                                }
                                .clip(RoundedCornerShape(lerp(12.dp, 8.dp, absRel.coerceIn(0f, 1f))))
                                .clickable(enabled = !panelOpen && openFraction > 0.9f) {
                                    menuOpen = false
                                    posterOptionsOpen = false
                                    if (slot < 0f) triggerSwipePrev() else triggerSwipeNext()
                                }
                        ) {
                            AsyncImage(
                                model = neighborTrack.coverUrl,
                                contentDescription = neighborTrack.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = (0.28f * absRel).coerceIn(0f, 0.42f)))
                            )
                        }
                    }

                    prevTrack?.let { CoverFlowNeighbor(it, -1f) }
                    nextTrack?.let { CoverFlowNeighbor(it, +1f) }
                }

                // Active poster — ALWAYS the single unified LivePosterSurface node across open, lyrics, queue, and docking!
                val isDockingFlight = !panelOpen && openFraction < 0.995f
                val absCenter = abs(swipe).coerceIn(0f, 1f)
                val allowSwipeEffects = !panelOpen && openFraction > 0.98f
                val centerScale = if (allowSwipeEffects) axLerp(1f, 0.74f, absCenter) else 1f
                val centerRotY = if (allowSwipeEffects) (-swipe * 34f).coerceIn(-42f, 42f) else 0f
                val centerTxPx = if (allowSwipeEffects) with(localDensity) { (slotOffsetDp * swipe).toPx() } else 0f
                val centerCardAlpha = if (allowSwipeEffects) axLerp(1f, 0.70f, absCenter) else 1f
                val sleeveVisibleAlpha = if (hasMiniTarget) 1f else openFraction
                val minFlightScale = minOf(flightScaleX, flightScaleY).coerceAtLeast(0.05f)
                val compensatedCorner = targetScreenCornerDp / minFlightScale
                val shadowPx = if (openFraction > 0.02f) {
                    with(localDensity) { 20.dp.toPx() } * (1f - panelFrac * 0.6f) * openFraction
                } else {
                    0f
                }

                LivePosterSurface(
                    coverUrl = track.coverUrl,
                    livePosterUrl = state.livePosterUrl,
                    contentDescription = track.title,
                    isPlaying = state.isPlaying,
                    enabled = state.settings.videoPosters && state.isPlaying && !reduce && !panelOpen && openFraction > 0.85f && absCenter < 0.08f,
                    modifier = Modifier
                        .size(openCenterSize)
                        .zIndex(if (isDockingFlight) 24f else if (!panelOpen && absCenter < 0.45f) 10f else if (panelOpen) 10f else 8f)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0f)
                            translationX = flightTx
                            translationY = flightTy
                            scaleX = flightScaleX
                            scaleY = flightScaleY
                            alpha = centerCardAlpha * sleeveVisibleAlpha * (if (panelOpen) 1f else stageRecessAlpha)
                        }
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                            translationX = centerTxPx
                            scaleX = centerScale
                            scaleY = centerScale
                            rotationY = centerRotY
                            cameraDistance = 12f * density
                            shape = RoundedCornerShape(compensatedCorner)
                            clip = true
                            shadowElevation = shadowPx
                            ambientShadowColor = Color.Black
                            spotShadowColor = Color.Black
                        }
                        .background(AxioColors.SurfaceHigh)
                        .pointerInput(panelOpen, prevTrack?.id, nextTrack?.id, isSwitching) {
                            if (panelOpen || isSwitching) return@pointerInput
                            val slotPx = (maxWPx * 0.64f).coerceAtLeast(220f)
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    val v = swipeProgress.value
                                    when {
                                        v < -0.22f && nextTrack != null -> triggerSwipeNext()
                                        v > 0.22f && prevTrack != null -> triggerSwipePrev()
                                        else -> scope.launch {
                                            swipeProgress.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 420f))
                                        }
                                    }
                                },
                                onDragCancel = {
                                    scope.launch {
                                        swipeProgress.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 420f))
                                    }
                                },
                                onHorizontalDrag = { _, delta ->
                                    val nextVal = (swipeProgress.value + delta / slotPx).coerceIn(-1.1f, 1.1f)
                                    scope.launch { swipeProgress.snapTo(nextVal) }
                                }
                            )
                        }
                        .clickable(enabled = openFraction > 0.85f) {
                            menuOpen = false
                            if (panelOpen) {
                                onClosePanels()
                            } else {
                                posterOptionsOpen = true
                            }
                        }
                )

                // Top-right More (`•••`) button — ONLY shown inside Lyrics/Queue section (removed on main stage!)
                if (panelFrac > 0.04f) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 59.dp, end = 16.dp)
                            .size(44.dp)
                            .zIndex(20f)
                            .graphicsLayer { alpha = panelFrac * openFraction }
                            .clip(CircleShape)
                            .springClickable(pressedScale = 0.88f) { menuOpen = !menuOpen }
                    ) {
                        Icon(
                            AxioIcons.More,
                            contentDescription = "More options",
                            tint = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Title & Artist (`#head`) — pulled closer up under cover flow
                val headTop = lerp(flowTop + flowSize + 14.dp, 58.dp, panelFrac) +
                    with(localDensity) { (collapse * 48f).toDp() }
                val headStart = lerp(24.dp, 98.dp, panelFrac)
                val headEnd = lerp(24.dp, 64.dp, panelFrac)
                Box(
                    modifier = Modifier
                        .padding(start = headStart, end = headEnd)
                        .offset(y = headTop)
                        .fillMaxWidth()
                        .zIndex(16f)
                        .graphicsLayer { alpha = chromeAlpha * stageRecessAlpha }
                        .clickable(enabled = panelOpen) {
                            menuOpen = false
                            onClosePanels()
                        }
                ) {
                    AnimatedContent(
                        targetState = track,
                        transitionSpec = { fadeIn(tween(240)).togetherWith(fadeOut(tween(140))) },
                        label = "axioMainHead"
                    ) { cur ->
                        Column(
                            horizontalAlignment = if (panelFrac > 0.5f) Alignment.Start else Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = cur.title,
                                color = Color.White,
                                fontSize = axLerp(20.5f, 16.5f, panelFrac).sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.02f * 20f).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = if (panelFrac > 0.5f) TextAlign.Start else TextAlign.Center
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = cur.artist,
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = axLerp(14f, 13.5f, panelFrac).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = if (panelFrac > 0.5f) TextAlign.Start else TextAlign.Center
                            )
                            val badgeText = remember(state.streamSourceLabel, state.streamBitrateKbps, state.settings.playbackSpeed, state.settings.offlineMode, cur.isOffline) {
                                val parts = mutableListOf<String>()
                                when {
                                    state.settings.offlineMode || cur.isOffline -> parts.add("OFFLINE")
                                    state.streamBitrateKbps > 0 -> {
                                        val codec = if (state.streamSourceLabel.contains("Opus", true)) "OPUS" else "AAC"
                                        parts.add("$codec ${state.streamBitrateKbps}K")
                                    }
                                }
                                if (kotlin.math.abs(state.settings.playbackSpeed - 1.0f) > 0.02f) {
                                    parts.add("${state.settings.playbackSpeed}×")
                                }
                                parts.joinToString(" • ")
                            }
                            if (state.settings.showAudioFormatBadge && badgeText.isNotBlank() && panelFrac < 0.25f) {
                                Spacer(Modifier.height(5.dp))
                                Box(
                                    modifier = Modifier
                                        .graphicsLayer { alpha = (1f - panelFrac * 4f).coerceIn(0f, 1f) }
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .border(0.5.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = badgeText,
                                        color = Color(0xFFF2EFE9).copy(alpha = 0.78f),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                        letterSpacing = 0.4.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // Very small live word-by-word karaoke peek line on main player screen
                if (state.settings.showMainPlayerLyrics && activeLyricLine != null && maxH > 640.dp) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = 28.dp, end = 28.dp, bottom = 222.dp)
                            .zIndex(14f)
                            .graphicsLayer {
                                alpha = ((1f - panelFrac * 2.2f) * chromeAlpha * stageRecessAlpha).coerceIn(0f, 1f)
                            }
                            .clickable(enabled = !panelOpen) { onToggleLyrics() }
                    ) {
                        DesktopKaraokePeekLine(
                            line = activeLyricLine,
                            nowMs = effectiveMs,
                            boldFont = state.settings.lyricsBoldFont
                        )
                    }
                }

                // Exact Desktop AxioTune Lyrics (`#ly`) — vertical fade lives strictly on LazyColumn inside
                // so the FrostedGlass provider pill & popover never trigger HWUI Offscreen/DstIn black corners on press.
                if (panelFrac > 0.02f && lyricsOpen) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 24.dp, end = 24.dp, top = 124.dp, bottom = 202.dp)
                            .zIndex(15f)
                            .graphicsLayer {
                                alpha = ((panelFrac - 0.12f) / 0.88f).coerceIn(0f, 1f) * openFraction
                            }
                    ) {
                        AxioDesktopLyricsPanel(
                            state = state,
                            onSeek = onSeek,
                            onSelectSource = onSelectLyricSource,
                            onAdjustOffset = onAdjustLyricsOffset
                        )
                    }
                }

                // Queue Sheet (`#sheet`): frosted Shuffle | Repeat pills + Playing Next list
                if (panelFrac > 0.02f && queueOpen) {
                    val upNext = state.queue.mapIndexed { idx, t -> idx to t }
                        .filter { (idx, _) -> if (state.queueIndex >= 0) idx > state.queueIndex else true }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 24.dp, end = 24.dp, top = 128.dp, bottom = 216.dp)
                            .zIndex(15f)
                            .graphicsLayer { alpha = ((panelFrac - 0.12f) / 0.88f).coerceIn(0f, 1f) * openFraction }
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            QueueSheetPill(
                                label = "Shuffle",
                                active = state.shuffle,
                                onClick = onToggleShuffle,
                                modifier = Modifier.weight(1f)
                            )
                            QueueSheetPill(
                                label = if (state.repeatMode == RepeatMode.ONE) "Repeat One" else "Repeat",
                                active = state.repeatMode != RepeatMode.OFF,
                                onClick = onCycleRepeat,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = "Playing Next",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 18.dp, bottom = 8.dp)
                        )
                        if (upNext.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Nothing here yet.", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp)
                            }
                        } else {
                            val keyedUpNext = remember(upNext) {
                                val counts = HashMap<String, Int>()
                                upNext.map { (origIdx, tr) ->
                                    val occ = counts.getOrDefault(tr.id, 0)
                                    counts[tr.id] = occ + 1
                                    Triple("${tr.id}#$occ", origIdx, tr)
                                }
                            }
                            LazyColumn(
                                contentPadding = PaddingValues(bottom = 12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                itemsIndexed(keyedUpNext, key = { _, item -> "axq_${item.first}" }) { rowPos, (_, idx, tr) ->
                                    var dragY by remember(tr.id) { mutableFloatStateOf(0f) }
                                    val latestIdx by rememberUpdatedState(idx)
                                    val latestQueueSize by rememberUpdatedState(state.queue.size)
                                    val latestQueueIdx by rememberUpdatedState(state.queueIndex)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .springClickable(pressedScale = 0.985f) { onPlayQueueIndex(latestIdx) }
                                            .padding(vertical = 7.dp)
                                    ) {
                                        AsyncImage(
                                            model = tr.coverUrl,
                                            contentDescription = tr.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(AxioColors.SurfaceHigh)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(tr.title, color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(tr.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        // Stack/drag handle to reorder Playing Next queue
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .pointerInput(tr.id) {
                                                    val stepPx = with(localDensity) { 54.dp.toPx() }
                                                    var curIdx = latestIdx
                                                    detectVerticalDragGestures(
                                                        onDragStart = {
                                                            curIdx = latestIdx
                                                            dragY = 0f
                                                        },
                                                        onDragEnd = { dragY = 0f },
                                                        onDragCancel = { dragY = 0f },
                                                        onVerticalDrag = { _, dy ->
                                                            dragY += dy
                                                            val minIdx = (latestQueueIdx + 1).coerceAtLeast(0)
                                                            val maxIdx = (latestQueueSize - 1).coerceAtLeast(0)
                                                            if (dragY > stepPx && curIdx < maxIdx) {
                                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                onMoveQueueItem(curIdx, curIdx + 1)
                                                                curIdx += 1
                                                                dragY -= stepPx
                                                            } else if (dragY < -stepPx && curIdx > minIdx) {
                                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                onMoveQueueItem(curIdx, curIdx - 1)
                                                                curIdx -= 1
                                                                dragY += stepPx
                                                            }
                                                        }
                                                    )
                                                }
                                                .clickable {
                                                    val minIdx = (latestQueueIdx + 1).coerceAtLeast(0)
                                                    if (rowPos > 0 && latestIdx > minIdx) onMoveQueueItem(latestIdx, latestIdx - 1)
                                                    else if (latestIdx < latestQueueSize - 1) onMoveQueueItem(latestIdx, latestIdx + 1)
                                                }
                                        ) {
                                            Icon(
                                                AxioIcons.DragHandle,
                                                contentDescription = "Reorder track",
                                                tint = Color.White.copy(alpha = 0.58f),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Dock (`#dock`) — smoothly slides/fades on dismiss
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(200.dp)
                        .padding(start = 28.dp, end = 28.dp, bottom = 12.dp)
                        .zIndex(18f)
                        .graphicsLayer {
                            alpha = chromeAlpha * stageRecessAlpha
                            translationY = collapse * 96f
                        },
                    verticalArrangement = Arrangement.Top
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth().height(28.dp)
                    ) {
                        Text(
                            text = formatTime(state.positionMs),
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 12.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        ThinSlider(
                            value = progress,
                            onSeek = { f -> onSeek((f * state.durationMs).toLong()) },
                            restHeight = 3.dp,
                            activeHeight = 6.dp,
                            previewLabel = if (state.durationMs > 0L) {
                                { f -> formatTime((f * state.durationMs).toLong()) }
                            } else null,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "-${formatTime((state.durationMs - state.positionMs).coerceAtLeast(0L))}",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 12.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }

                    Spacer(Modifier.height(22.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            AxioSkipButton(
                                previous = true,
                                tint = Color.White.copy(alpha = if (state.queueIndex > 0 || state.positionMs > 3000L) 0.9f else 0.45f),
                                iconSize = 32.dp,
                                buttonSize = 52.dp,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    triggerSwipePrev()
                                }
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(72.dp)
                                .springClickable(pressedScale = 0.88f) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onPlayPause()
                                }
                        ) {
                            if (state.isBuffering) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(32.dp))
                            } else {
                                AxioPlayPauseGlyph(isPlaying = state.isPlaying, tint = Color.White, size = 44.dp)
                            }
                        }
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            AxioSkipButton(
                                previous = false,
                                tint = Color.White.copy(alpha = if (nextTrack != null || allowWrap) 0.9f else 0.45f),
                                iconSize = 32.dp,
                                buttonSize = 52.dp,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (nextTrack != null) triggerSwipeNext()
                                    else if (allowWrap) onNext()
                                }
                            )
                        }
                    }

                    Spacer(Modifier.height(22.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            DockModeToggle(
                                icon = AxioIcons.Lyrics,
                                contentDescription = "Lyrics",
                                active = lyricsOpen,
                                onClick = { menuOpen = false; posterOptionsOpen = false; onToggleLyrics() }
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            DockModeToggle(
                                icon = AxioIcons.Queue,
                                contentDescription = "Queue",
                                active = queueOpen,
                                onClick = { menuOpen = false; posterOptionsOpen = false; onToggleQueue() }
                            )
                        }
                    }
                }

                // Real Frosted Glass Top-Right Lyrics/Queue Menu (`•••`)
                AnimatedVisibility(
                    visible = menuOpen && panelOpen,
                    enter = fadeIn(tween(150)) + scaleIn(tween(180), initialScale = 0.9f, transformOrigin = TransformOrigin(1f, 0f)),
                    exit = fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.94f, transformOrigin = TransformOrigin(1f, 0f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 108.dp, end = 20.dp)
                        .zIndex(30f)
                ) {
                    FrostedGlassBox(
                        shape = RoundedCornerShape(18.dp),
                        blurRadius = 32f,
                        overlayColor = Color(0xE614141A),
                        tintAlphaWhenBlurred = 0.68f,
                        minTintAlpha = 0.52f,
                        borderWidth = 0.9.dp,
                        borderTopAlpha = 0.40f,
                        modifier = Modifier
                            .width(208.dp)
                            .shadow(24.dp, RoundedCornerShape(18.dp), ambientColor = Color.Black, spotColor = Color.Black)
                    ) {
                        Column(modifier = Modifier.padding(6.dp)) {
                            PlayerMenuRow(
                                icon = if (isLiked) AxioIcons.HeartFilled else AxioIcons.HeartOutline,
                                label = if (isLiked) "Liked" else "Like",
                                active = isLiked,
                                onClick = { onToggleLike(track); menuOpen = false }
                            )
                            PlayerMenuRow(
                                icon = AxioIcons.Shuffle,
                                label = "Shuffle",
                                active = state.shuffle,
                                onClick = { onToggleShuffle(); menuOpen = false }
                            )
                            PlayerMenuRow(
                                icon = if (state.repeatMode == RepeatMode.ONE) AxioIcons.RepeatOne else AxioIcons.Repeat,
                                label = when (state.repeatMode) {
                                    RepeatMode.ONE -> "Repeat One"
                                    RepeatMode.ALL -> "Repeat All"
                                    RepeatMode.OFF -> "Repeat"
                                },
                                active = state.repeatMode != RepeatMode.OFF,
                                onClick = { onCycleRepeat(); menuOpen = false }
                            )
                            PlayerMenuRow(
                                icon = AxioIcons.More,
                                label = "Track options",
                                active = false,
                                onClick = { menuOpen = false; onOpenMore(track) }
                            )
                        }
                    }
                }

                // Real Frosted Glass Poster Click Options Sheet (solid readability + jiggle — moved outside recess Box!)
            }

            // Full-screen modals rendered strictly ABOVE scrim (zIndex 32/34) and OUTSIDE stageRecessScale Box!
            AnimatedVisibility(
                visible = posterOptionsOpen,
                enter = fadeIn(tween(170)) + scaleIn(spring(dampingRatio = 0.62f, stiffness = 360f), initialScale = 0.88f),
                exit = fadeOut(tween(130)) + scaleOut(tween(150), targetScale = 0.94f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
                    .zIndex(32f)
            ) {
                FrostedGlassBox(
                    shape = RoundedCornerShape(24.dp),
                    blurRadius = 36f,
                    overlayColor = Color(0xEB15151C),
                    tintAlphaWhenBlurred = 0.72f,
                    minTintAlpha = 0.54f,
                    borderWidth = 0.95.dp,
                    borderTopAlpha = 0.42f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(28.dp, RoundedCornerShape(24.dp), ambientColor = Color.Black, spotColor = Color.Black)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            AsyncImage(
                                model = track.coverUrl,
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).background(AxioColors.SurfaceHigh)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(track.artist, color = Color.White.copy(alpha = 0.68f), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        HorizontalDivider(color = Color.White.copy(alpha = 0.14f), thickness = 0.5.dp, modifier = Modifier.padding(vertical = 6.dp))
                        PlayerMenuRow(AxioIcons.Shuffle, "Start radio", false) {
                            posterOptionsOpen = false; onStartRadio(track)
                        }
                        PlayerMenuRow(AxioIcons.Play, "Play next", false) {
                            posterOptionsOpen = false; onPlayNext(track)
                        }
                        PlayerMenuRow(AxioIcons.Queue, "Add to queue", false) {
                            posterOptionsOpen = false; onAddToQueue(track)
                        }
                        PlayerMenuRow(
                            icon = AxioIcons.Download,
                            label = when {
                                activeDlProgress != null -> "Downloading ${(activeDlProgress * 100).toInt().coerceIn(0, 100)}%…"
                                isDownloaded -> "Downloaded offline"
                                else -> "Download"
                            },
                            active = isDownloaded || activeDlProgress != null
                        ) {
                            posterOptionsOpen = false; onDownloadOrDelete(track)
                        }
                        if (cachedNow) {
                            PlayerMenuRow(AxioIcons.Refresh, "Remove from cache", false) {
                                posterOptionsOpen = false; onRemoveFromCache(track)
                            }
                        }
                        PlayerMenuRow(AxioIcons.Library, "Open album", false) {
                            posterOptionsOpen = false; onOpenAlbum(track)
                        }
                        PlayerMenuRow(AxioIcons.User, "Open artist", false) {
                            posterOptionsOpen = false; onOpenArtist(track.artist)
                        }
                        PlayerMenuRow(AxioIcons.Sliders, "Song info", false) {
                            posterOptionsOpen = false; songInfoOpen = true
                        }
                    }
                }
            }

            // Real Frosted Glass Song Info Modal (strictly above scrim)
            AnimatedVisibility(
                visible = songInfoOpen,
                enter = fadeIn(tween(170)) + scaleIn(spring(dampingRatio = 0.62f, stiffness = 360f), initialScale = 0.88f),
                exit = fadeOut(tween(130)) + scaleOut(tween(150), targetScale = 0.94f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
                    .zIndex(34f)
            ) {
                val dlRec = state.downloads.firstOrNull { it.track.id == track.id }
                val lrcSrc = state.lyricsSources.getOrNull(state.selectedLyricIndex)
                FrostedGlassBox(
                    shape = RoundedCornerShape(24.dp),
                    blurRadius = 36f,
                    overlayColor = Color(0xEC15151C),
                    tintAlphaWhenBlurred = 0.74f,
                    minTintAlpha = 0.56f,
                    borderWidth = 0.95.dp,
                    borderTopAlpha = 0.42f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(28.dp, RoundedCornerShape(24.dp), ambientColor = Color.Black, spotColor = Color.Black)
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Song Info", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        HorizontalDivider(color = Color.White.copy(alpha = 0.14f), thickness = 0.5.dp)
                        InfoLine("Title", track.title)
                        InfoLine("Artist", track.artist)
                        InfoLine("Duration", if (state.durationMs > 0L) formatTime(state.durationMs) else "Unknown")
                        InfoLine("Track ID", track.id)
                        InfoLine(
                            "Audio",
                            when {
                                dlRec != null -> "Offline (${formatBytes(dlRec.sizeBytes)})"
                                state.streamSourceLabel.isNotBlank() -> state.streamSourceLabel
                                state.streamBitrateKbps > 0 -> "${state.streamBitrateKbps} kbps stream"
                                else -> state.settings.audioQuality.label
                            }
                        )
                        InfoLine(
                            "Lyrics",
                            lrcSrc?.let { "${it.name} (${it.type.replace('_', ' ')})" } ?: "None"
                        )
                        InfoLine(
                            "Live Poster",
                            when {
                                !state.settings.videoPosters -> "Off (Settings)"
                                state.livePosterUrl.isNotBlank() -> "Active (cached)"
                                else -> "Static cover"
                            }
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.16f))
                                .springClickable(pressedScale = 0.96f) { songInfoOpen = false }
                        ) {
                            Text("Close", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color.White.copy(alpha = 0.58f), fontSize = 12.5.sp)
        Spacer(Modifier.width(12.dp))
        Text(value, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun DockModeToggle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(if (active) Color(0xE6FFFFFF) else Color.Transparent, tween(200), label = "dockToggleBg")
    val tint by animateColorAsState(if (active) Color(0xFF111111) else Color.White.copy(alpha = 0.80f), tween(200), label = "dockToggleTint")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .springClickable(pressedScale = 0.88f, onClick = onClick)
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun QueueSheetPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FrostedGlassBox(
        shape = RoundedCornerShape(10.dp),
        blurRadius = 22f,
        overlayColor = if (active) Color(0xE6FFFFFF) else Color(0x4DFFFFFF),
        tintAlphaWhenBlurred = if (active) 0.82f else 0.18f,
        borderWidth = 0.5.dp,
        modifier = modifier
            .height(40.dp)
            .springClickable(pressedScale = 0.94f, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Text(label, color = if (active) Color(0xFF111111) else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun PlayerMenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
    ) {
        Icon(icon, contentDescription = label, tint = Color.White.copy(alpha = if (active) 1f else 0.82f), modifier = Modifier.size(19.dp))
        Text(label, color = Color.White.copy(alpha = if (active) 1f else 0.90f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}
