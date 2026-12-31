package com.axiotune.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.isFinished
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.axiotune.app.ui.theme.AxioColors
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Shared motion tokens matching BitChord's spring physics and Apple Music deceleration curves.
 */
object AxioMotion {
    val EaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val EaseIn = CubicBezierEasing(0.4f, 0f, 1f, 1f)
    val CollapseEase = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    val SpringFlight = spring<Float>(dampingRatio = 0.88f, stiffness = 360f, visibilityThreshold = 0.001f)
    val SpringGentle = spring<Float>(dampingRatio = 0.86f, stiffness = 340f)
    val SpringBouncy = spring<Float>(dampingRatio = 0.66f, stiffness = 380f)
    val SpringPress = spring<Float>(dampingRatio = 0.68f, stiffness = 540f)
    val SpringSheet = spring<IntOffset>(dampingRatio = 0.90f, stiffness = 360f)

    const val TabDurationMs = 260
    const val SheetEnterMs = 340
    const val SheetExitMs = 240
    const val CollapseMs = 420
}

/** Tactile spring press scale using an existing InteractionSource. */
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.95f
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = AxioMotion.SpringPress,
        label = "pressScale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Clickable wrapper with tactile spring scale (no harsh rectangular ripple). */
fun Modifier.springClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
    onClick: () -> Unit
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = AxioMotion.SpringPress,
        label = "springClick"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
}

/**
 * AxioTune Website `scroll_reveal.js` port for Android LazyColumn/Scroll views:
 * - Zero timer delay() so fast flings NEVER make rows appear blank or pop in late
 * - Continuously tracks element position inside the bottom viewport band:
 *   q = 1 - (1 - p)^3 -> smooth glide up (36dp -> 0), scale (0.955 -> 1.0), opacity (0.14 -> 1.0)
 * - Once past the bottom ~26% entrance band, snaps immediately crisp at 1.0 with zero GPU churn.
 */
fun Modifier.staggerEnter(index: Int, key: Any? = Unit): Modifier = composed {
    val view = LocalView.current
    val topYState = remember { mutableFloatStateOf(-1f) }
    var settled by remember(key) { mutableStateOf(false) }
    if (settled) return@composed this
    this
        .onGloballyPositioned { coords ->
            if (!settled && coords.isAttached) {
                val y = coords.positionInWindow().y
                val vh = view.height.toFloat()
                val band = maxOf(160f, vh * 0.26f)
                if (vh > 0f && y <= vh - band) {
                    settled = true
                } else {
                    topYState.floatValue = y
                }
            }
        }
        .graphicsLayer {
            val vh = view.height.toFloat()
            val topY = topYState.floatValue
            if (vh <= 0f || topY < 0f) return@graphicsLayer

            val band = maxOf(160f, vh * 0.26f)
            if (topY <= vh - band) return@graphicsLayer

            val raw = ((vh - topY) / band).coerceIn(0f, 1f)
            val inv = 1f - raw
            val q = 1f - inv * inv * inv
            alpha = 0.14f + 0.86f * q
            val s = 0.955f + 0.045f * q
            scaleX = s
            scaleY = s
            translationY = (1f - q) * 34.dp.toPx()
            transformOrigin = TransformOrigin(0.5f, 0.5f)
        }
}

/**
 * Effortless left-edge swipe-right back gesture for detail/settings overlays.
 * Triggers strictly within the leading 34dp so inner carousels and lists never conflict.
 */
fun Modifier.edgeSwipeBack(
    enabled: Boolean = true,
    edgeWidth: Dp = 34.dp,
    onBack: () -> Unit
): Modifier = composed {
    if (!enabled) return@composed this
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dragX = remember { Animatable(0f) }
    val edgePx = with(density) { edgeWidth.toPx() }
    val backThresholdPx = with(density) { 96.dp.toPx() }
    this
        .graphicsLayer {
            val x = dragX.value.coerceAtLeast(0f)
            if (x > 0f) {
                translationX = x
                alpha = (1f - (x / (size.width.coerceAtLeast(1f) * 1.4f))).coerceIn(0.65f, 1f)
            }
        }
        .pointerInput(enabled, onBack) {
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (down.position.x > edgePx) return@awaitEachGesture
                val tracker = VelocityTracker()
                tracker.addPosition(down.uptimeMillis, down.position)
                var totalDx = 0f
                var totalDy = 0f
                var tracking = false
                var released = false
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        released = true
                        if (tracking) {
                            val velX = tracker.calculateVelocity().x
                            if (totalDx > backThresholdPx || velX > 700f) {
                                onBack()
                            }
                            scope.launch {
                                dragX.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 420f))
                            }
                        }
                        break
                    }
                    val d = change.positionChange()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    totalDx += d.x
                    totalDy += d.y
                    if (!tracking) {
                        if (totalDx > slop && totalDx > abs(totalDy) * 1.25f) {
                            tracking = true
                        } else if (abs(totalDy) > slop || totalDx < -slop) {
                            break
                        }
                    }
                    if (tracking) {
                        change.consume()
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            dragX.snapTo(totalDx.coerceAtLeast(0f))
                        }
                    }
                }
                if (!released && tracking) {
                    scope.launch {
                        dragX.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 420f))
                    }
                }
            }
        }
}

/** Soft atmospheric bottom scroll-edge fade/blur overlay matching AxioTune Website (`scroll_reveal`). */
@Composable
fun BottomScrollEdgeFade(
    modifier: Modifier = Modifier,
    height: Dp = 132.dp
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.38f to AxioColors.Bg.copy(alpha = 0.34f),
                    0.72f to AxioColors.Bg.copy(alpha = 0.78f),
                    1.0f to AxioColors.Bg.copy(alpha = 0.96f)
                )
            )
    )
}

/**
 * BitChord-exact Play/Pause morph + spring pinch dip (0.14 -> ~1.05 -> 1.0) in 960x960 coords.
 */
@Composable
fun AxioPlayPauseGlyph(
    isPlaying: Boolean,
    tint: Color,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val morph = remember { Animatable(if (isPlaying) 1f else 0f, visibilityThreshold = 0.001f) }
    val pulse = remember { Animatable(1f, visibilityThreshold = 0.001f) }
    var initialized by remember { mutableStateOf(false) }
    var morphVel by remember { mutableFloatStateOf(0f) }
    var pulseVel by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying) {
        val target = if (isPlaying) 1f else 0f
        if (!initialized) {
            initialized = true
            morph.snapTo(target)
            pulse.snapTo(1f)
            return@LaunchedEffect
        }
        coroutineScope {
            launch {
                morph.animateTo(
                    targetValue = target,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessLow,
                        visibilityThreshold = 0.001f
                    ),
                    initialVelocity = morphVel
                ) { morphVel = velocity }
                morphVel = 0f
            }
            launch {
                launch {
                    pulse.animateTo(
                        targetValue = 0.14f,
                        animationSpec = spring(dampingRatio = 1f, stiffness = 2400f, visibilityThreshold = 0.001f),
                        initialVelocity = pulseVel
                    ) { pulseVel = velocity }
                }
                snapshotFlow { abs(pulse.value - 0.14f) <= 0.04f }.first { it }
                pulse.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 322f, visibilityThreshold = 0.001f),
                    initialVelocity = pulseVel
                ) { pulseVel = velocity }
                pulseVel = 0f
            }
        }
    }

    val playPath = remember { (AxioIcons.Play.root[0] as VectorPath).pathData.toPath() }
    val pausePath = remember { (AxioIcons.Pause.root[0] as VectorPath).pathData.toPath() }
    val blendPath = remember { Path() }

    Box(
        modifier = modifier
            .size(size)
            .drawWithContent {
                val p = morph.value.coerceIn(0f, 1f)
                val s = pulse.value
                scale(s) {
                    scale(this.size.width / 960f, this.size.height / 960f, pivot = Offset.Zero) {
                        when {
                            p <= 0.01f -> drawPath(playPath, tint)
                            p >= 0.99f -> drawPath(pausePath, tint)
                            else -> {
                                // Smooth geometric split morph between Play halves and Pause rounded bars
                                val l0x = lerpF(320f, 285f, p); val l0y = lerpF(289f, 240f, p)
                                val l1x = lerpF(520f, 445f, p); val l1y = lerpF(365f, 240f, p)
                                val l2x = lerpF(520f, 445f, p); val l2y = lerpF(595f, 720f, p)
                                val l3x = lerpF(320f, 285f, p); val l3y = lerpF(671f, 720f, p)
                                blendPath.rewind()
                                blendPath.moveTo(l0x, l0y); blendPath.lineTo(l1x, l1y)
                                blendPath.lineTo(l2x, l2y); blendPath.lineTo(l3x, l3y); blendPath.close()
                                drawPath(blendPath, tint)

                                val r0x = lerpF(520f, 515f, p); val r0y = lerpF(365f, 240f, p)
                                val r1x = lerpF(725f, 675f, p); val r1y = lerpF(465f, 240f, p)
                                val r2x = lerpF(725f, 675f, p); val r2y = lerpF(495f, 720f, p)
                                val r3x = lerpF(520f, 515f, p); val r3y = lerpF(595f, 720f, p)
                                blendPath.rewind()
                                blendPath.moveTo(r0x, r0y); blendPath.lineTo(r1x, r1y)
                                blendPath.lineTo(r2x, r2y); blendPath.lineTo(r3x, r3y); blendPath.close()
                                drawPath(blendPath, tint)
                            }
                        }
                    }
                }
            }
    )
}

/** State holder for BitChord double-triangle skip conveyor (zero tap backlog). */
class AxioSkipMotion {
    var cycles by mutableStateOf(AnimationState(0f))
    var trigger by mutableIntStateOf(0)
    var target by mutableFloatStateOf(0f)

    fun onTap() {
        val boundary = cycles.value - (cycles.value % 1f) + 1f
        target = if (cycles.value < target) boundary + 1f else boundary
        trigger++
    }
}

@Composable
fun rememberAxioSkipMotion(): AxioSkipMotion {
    val motion = remember { AxioSkipMotion() }
    LaunchedEffect(motion.trigger) {
        val dist = motion.target - motion.cycles.value
        if (dist > 0f) {
            val continuing = !motion.cycles.isFinished
            val duration = if (continuing) 420 else 580
            motion.cycles.animateTo(
                targetValue = motion.target,
                animationSpec = tween(duration, easing = Easing { t -> t + t * t * (1f - t) }),
                sequentialAnimation = continuing
            )
        }
    }
    return motion
}

/**
 * BitChord-exact double-triangle rounded skip glyph with 3-stage conveyor animation + soft feathered disc:
 * - Front triangle contracts & fades cleanly
 * - Back triangle glides forward into front slot (419.25f stride in 960 viewport)
 * - New triangle enters behind
 */
@Composable
fun AxioSkipButton(
    previous: Boolean,
    tint: Color,
    iconSize: Dp,
    buttonSize: Dp,
    onClick: () -> Unit,
    heightScale: Float = 0.85f,
    modifier: Modifier = Modifier
) {
    val motion = rememberAxioSkipMotion()
    val halo = remember { Animatable(0f) }
    var haloTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(haloTick) {
        if (haloTick == 0) return@LaunchedEffect
        halo.snapTo(0f)
        halo.animateTo(0.11f, tween(45))
        delay(100)
        halo.animateTo(0f, tween(130, easing = AxioMotion.EaseOut))
    }

    val nodes = remember(previous) {
        val vec = if (previous) AxioIcons.Prev else AxioIcons.Next
        (vec.root[0] as VectorPath).pathData
    }
    val arrows = remember(nodes, previous) {
        val firstClose = nodes.indexOfFirst { it == PathNode.Close }
        val firstNodes = if (firstClose >= 0) nodes.subList(0, firstClose + 1) else nodes
        val secondNodes = if (firstClose >= 0 && firstClose + 1 < nodes.size) nodes.subList(firstClose + 1, nodes.size) else emptyList()
        val frontNodes = if (previous) firstNodes else secondNodes
        val rearNodes = if (previous) secondNodes else firstNodes
        val front = frontNodes.toPath()
        val rear = rearNodes.toPath()
        val fb = front.getBounds()
        val rb = rear.getBounds()
        Triple(front, rear, Triple(fb.center, rb.center, rb.center.x - fb.center.x))
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(buttonSize)
            .drawBehind {
                val a = halo.value
                if (a > 0.001f) {
                    val r = size.minDimension * 0.56f
                    drawCircle(
                        brush = Brush.radialGradient(listOf(Color.White.copy(alpha = a), Color.White.copy(alpha = a * 0.4f), Color.Transparent), center, r),
                        radius = r
                    )
                }
            }
            .springClickable(pressedScale = 0.88f) {
                motion.onTap()
                haloTick++
                onClick()
            }
    ) {
        Box(
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer { scaleY = heightScale }
                .drawWithContent {
                    val p = motion.cycles.value % 1f
                    val (frontPath, rearPath, centers) = arrows
                    val (frontCenter, rearCenter, rearToFrontDx) = centers
                    scale(size.width / 960f, size.height / 960f, pivot = Offset.Zero) {
                        if (p <= 0.001f || p >= 0.90f) {
                            drawPath(rearPath, tint)
                            drawPath(frontPath, tint)
                        } else {
                            // Front arrow contracts & fades out (first 35%)
                            val contraction = (p / 0.35f).coerceIn(0f, 1f)
                            val fScale = 1f - smoothStep(contraction)
                            val fAlpha = 1f - smoothStep(contraction * contraction)
                            if (fAlpha > 0.01f && fScale > 0.01f) {
                                scale(fScale, pivot = frontCenter) {
                                    drawPath(frontPath, tint, alpha = fAlpha)
                                }
                            }
                            // Rear arrow travels across into front slot (0 -> 90%)
                            val travel = skipTravel(p / 0.90f)
                            translate(left = -rearToFrontDx * travel) {
                                drawPath(rearPath, tint)
                            }
                            // New arrow grows smoothly into rear slot (28% -> 90%)
                            val growth = smoothStep(((p - 0.28f) / 0.62f).coerceIn(0f, 1f))
                            if (growth > 0.01f) {
                                scale(growth, pivot = rearCenter) {
                                    drawPath(rearPath, tint, alpha = growth)
                                }
                            }
                        }
                    }
                }
        )
    }
}

/** BitChord CircleGlyph: 34dp translucent disc + 1dp top-lit glass rim + icon. */
@Composable
fun BitChordCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean = false,
    tint: Color = Color.White,
    iconSize: Dp = 19.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pop = remember { Animatable(1f) }
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (!initialized) {
            initialized = true
            return@LaunchedEffect
        }
        pop.snapTo(0.76f)
        pop.animateTo(1.18f, spring(dampingRatio = 0.55f, stiffness = 580f))
        pop.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 420f))
    }
    val discAlpha by animateFloatAsState(if (active) 0.34f else 0.18f, tween(200), label = "discA")

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(34.dp)
            .drawBehind {
                drawCircle(Color.White.copy(alpha = discAlpha))
                drawCircle(
                    brush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.14f))),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            .springClickable(pressedScale = 0.88f, onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
        )
    }
}

/** Animated Like button with spring heart pop + subtle ring burst. */
@Composable
fun AxioLikeButton(
    isLiked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pop = remember { Animatable(1f) }
    val ring = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(isLiked) {
        if (!initialized) {
            initialized = true
            return@LaunchedEffect
        }
        if (isLiked) {
            coroutineScope {
                launch {
                    pop.snapTo(0.72f)
                    pop.animateTo(1.24f, spring(dampingRatio = 0.52f, stiffness = 620f))
                    pop.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 420f))
                }
                launch {
                    ring.snapTo(0f)
                    ring.animateTo(1f, tween(380, easing = AxioMotion.EaseOut))
                }
            }
        } else {
            pop.snapTo(1f)
            pop.animateTo(0.84f, tween(90))
            pop.animateTo(1f, AxioMotion.SpringBouncy)
        }
    }

    val tint by animateColorAsState(if (isLiked) AxioColors.Accent else Color.White, tween(220), label = "likeTint")
    val bg by animateColorAsState(if (isLiked) AxioColors.Accent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.14f), tween(220), label = "likeBg")

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(34.dp)
            .drawBehind {
                drawCircle(color = bg)
                val r = ring.value
                if (r > 0.01f && r < 0.99f) {
                    drawCircle(
                        color = AxioColors.Accent.copy(alpha = (1f - r) * 0.65f),
                        radius = size.minDimension * (0.5f + r * 0.42f),
                        style = Stroke(width = 2.dp.toPx() * (1f - r))
                    )
                }
            }
            .springClickable(pressedScale = 0.88f, onClick = onClick)
    ) {
        Icon(
            imageVector = if (isLiked) AxioIcons.HeartFilled else AxioIcons.HeartOutline,
            contentDescription = "Like",
            tint = tint,
            modifier = Modifier.size(18.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }
        )
    }
}

private fun smoothStep(t: Float): Float = t * t * (3f - 2f * t)
private fun skipTravel(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    return t + t * t * (1f - t)
}
private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t
