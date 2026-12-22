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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.axiotune.app.ui.theme.AxioColors
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Shared motion language for AxioTune Android.
 * Matches the web player's smooth deceleration curve and BitChord's spring physics.
 */
object AxioMotion {
    val EaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val EaseIn = CubicBezierEasing(0.4f, 0f, 1f, 1f)

    val SpringFlight = spring<Float>(dampingRatio = 0.88f, stiffness = 360f, visibilityThreshold = 0.001f)
    val SpringGentle = spring<Float>(dampingRatio = 0.86f, stiffness = 340f)
    val SpringBouncy = spring<Float>(dampingRatio = 0.66f, stiffness = 380f)
    val SpringPress = spring<Float>(dampingRatio = 0.68f, stiffness = 540f)
    val SpringSheet = spring<IntOffset>(dampingRatio = 0.90f, stiffness = 360f)

    const val TabDurationMs = 260
    const val SheetEnterMs = 340
    const val SheetExitMs = 240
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

/** Subtle GPU-only entrance stagger for sections and cards (capped at index 6). */
fun Modifier.staggerEnter(index: Int, key: Any? = Unit): Modifier = composed {
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        val delayMs = (index.coerceIn(0, 6) * 34).toLong()
        if (delayMs > 0L) delay(delayMs)
        progress.animateTo(1f, tween(340, easing = AxioMotion.EaseOut))
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 26f
    }
}

/**
 * BitChord-inspired Play/Pause morph + spring pinch dip (0.14 -> ~1.05 -> 1.0).
 * Interpolates 2 exact 4-vertex contours (Play halves <-> Pause bars) with zero allocations.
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

    val path = remember { Path() }
    Box(
        modifier = modifier
            .size(size)
            .drawWithContent {
                val p = morph.value.coerceIn(0f, 1f)
                val s = pulse.value
                scale(s) {
                    scale(this.size.width / 24f, this.size.height / 24f, pivot = Offset.Zero) {
                        // Left half: Play left trapezoid <-> Pause left bar
                        val l0x = lerpF(7f, 6f, p); val l0y = lerpF(4f, 4f, p)
                        val l1x = lerpF(13.5f, 10f, p); val l1y = lerpF(8f, 4f, p)
                        val l2x = lerpF(13.5f, 10f, p); val l2y = lerpF(16f, 20f, p)
                        val l3x = lerpF(7f, 6f, p); val l3y = lerpF(20f, 20f, p)
                        path.rewind()
                        path.moveTo(l0x, l0y); path.lineTo(l1x, l1y)
                        path.lineTo(l2x, l2y); path.lineTo(l3x, l3y); path.close()
                        drawPath(path, tint)

                        // Right half: Play tip triangle/quad <-> Pause right bar
                        val r0x = lerpF(13.5f, 14f, p); val r0y = lerpF(8f, 4f, p)
                        val r1x = lerpF(20f, 18f, p); val r1y = lerpF(12f, 4f, p)
                        val r2x = lerpF(20f, 18f, p); val r2y = lerpF(12f, 20f, p)
                        val r3x = lerpF(13.5f, 14f, p); val r3y = lerpF(16f, 20f, p)
                        path.rewind()
                        path.moveTo(r0x, r0y); path.lineTo(r1x, r1y)
                        path.lineTo(r2x, r2y); path.lineTo(r3x, r3y); path.close()
                        drawPath(path, tint)
                    }
                }
            }
    )
}

/** State holder for BitChord-inspired skip conveyor glyph (no tap backlog). */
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
            val duration = if (continuing) 380 else 520
            motion.cycles.animateTo(
                targetValue = motion.target,
                animationSpec = tween(duration, easing = Easing { t -> t + t * t * (1f - t) }),
                sequentialAnimation = continuing
            )
        }
    }
    return motion
}

@Composable
fun AxioSkipButton(
    previous: Boolean,
    tint: Color,
    iconSize: Dp,
    buttonSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val motion = rememberAxioSkipMotion()
    val halo = remember { Animatable(0f) }
    var haloTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(haloTick) {
        if (haloTick == 0) return@LaunchedEffect
        halo.snapTo(0f)
        halo.animateTo(0.11f, tween(55))
        delay(95)
        halo.animateTo(0f, tween(180, easing = AxioMotion.EaseOut))
    }

    val dir = if (previous) -1f else 1f
    val tri = remember(previous) {
        Path().apply {
            if (previous) {
                moveTo(19f, 5f); lineTo(9f, 12f); lineTo(19f, 19f); close()
            } else {
                moveTo(5f, 5f); lineTo(15f, 12f); lineTo(5f, 19f); close()
            }
        }
    }
    val bar = remember(previous) {
        Path().apply {
            if (previous) {
                moveTo(4f, 5f); lineTo(6.5f, 5f); lineTo(6.5f, 19f); lineTo(4f, 19f); close()
            } else {
                moveTo(17.5f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(17.5f, 19f); close()
            }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(buttonSize)
            .drawBehind {
                val a = halo.value
                if (a > 0.001f) drawCircle(color = Color.White.copy(alpha = a), radius = size.minDimension * 0.48f)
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
                .drawWithContent {
                    val p = motion.cycles.value % 1f
                    scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
                        if (p <= 0.001f || p >= 0.96f) {
                            drawPath(tri, tint)
                            drawPath(bar, tint)
                        } else {
                            // Front bar compresses slightly then rebounds
                            val barPhase = (p / 0.36f).coerceIn(0f, 1f)
                            val barScale = 1f - 0.28f * smoothStep(barPhase) * (1f - smoothStep(((p - 0.28f) / 0.5f).coerceIn(0f, 1f)))
                            val barShift = dir * 1.4f * (1f - abs(p * 2f - 1f))
                            translate(left = barShift) {
                                scale(barScale, pivot = Offset(if (previous) 5.25f else 18.75f, 12f)) {
                                    drawPath(bar, tint)
                                }
                            }
                            // Outgoing triangle glides forward and contracts
                            val outT = smoothStep((p / 0.42f).coerceIn(0f, 1f))
                            val outPivot = Offset(if (previous) 14f else 10f, 12f)
                            if (outT < 0.99f) {
                                translate(left = dir * 4.5f * outT) {
                                    scale(1f - outT * 0.72f, pivot = outPivot) {
                                        drawPath(tri, tint, alpha = 1f - outT)
                                    }
                                }
                            }
                            // Incoming triangle sweeps in from behind
                            val inT = smoothStep(((p - 0.16f) / 0.76f).coerceIn(0f, 1f))
                            if (inT > 0.01f) {
                                translate(left = -dir * 6.5f * (1f - inT)) {
                                    scale(0.32f + 0.68f * inT, pivot = outPivot) {
                                        drawPath(tri, tint, alpha = inT)
                                    }
                                }
                            }
                        }
                    }
                }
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
            pop.snapTo(1.0f)
            pop.animateTo(0.84f, tween(90))
            pop.animateTo(1f, AxioMotion.SpringBouncy)
        }
    }

    val tint by animateColorAsState(
        targetValue = if (isLiked) AxioColors.Accent else Color.White,
        animationSpec = tween(220),
        label = "likeTint"
    )
    val bg by animateColorAsState(
        targetValue = if (isLiked) AxioColors.Accent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.14f),
        animationSpec = tween(220),
        label = "likeBg"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(36.dp)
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
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                }
        )
    }
}

private fun smoothStep(t: Float): Float = t * t * (3f - 2f * t)
private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t
