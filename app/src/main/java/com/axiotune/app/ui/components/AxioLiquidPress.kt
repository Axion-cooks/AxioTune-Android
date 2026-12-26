package com.axiotune.app.ui.components

import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Directly ported from ArtefactApp/Artefact `ui/glass/Press.kt`:
 * - AGSL `PressGlow` RuntimeShader specular highlight tracking finger
 * - Squash-and-stretch wobble spring (`liquidPressTransform`)
 * - `DampedDragAnimation` for the dragging liquid-glass nav pill lens.
 */
suspend fun PointerInputScope.inspectDragGestures(
    onDragStart: (down: PointerInputChange) -> Unit = {},
    onDragEnd: (change: PointerInputChange) -> Unit = {},
    onDragCancel: () -> Unit = {},
    onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit
) {
    awaitEachGesture {
        val initialDown = awaitFirstDown(false, PointerEventPass.Initial)
        val down = awaitFirstDown(false)
        onDragStart(down)
        onDrag(initialDown, Offset.Zero)
        val up = drag(initialDown.id) { onDrag(it, it.positionChange()) }
        if (up == null) onDragCancel() else onDragEnd(up)
    }
}

private suspend inline fun AwaitPointerEventScope.drag(
    pointerId: PointerId,
    onDrag: (PointerInputChange) -> Unit
): PointerInputChange? {
    if (currentEvent.changes.fastFirstOrNull { it.id == pointerId }?.pressed != true) return null
    var pointer = pointerId
    while (true) {
        val change = awaitDragOrUp(pointer) ?: return null
        if (change.isConsumed) return null
        if (change.changedToUpIgnoreConsumed()) return change
        onDrag(change)
        pointer = change.id
    }
}

private suspend inline fun AwaitPointerEventScope.awaitDragOrUp(pointerId: PointerId): PointerInputChange? {
    var pointer = pointerId
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.fastFirstOrNull { it.id == pointer } ?: return null
        if (change.changedToUpIgnoreConsumed()) {
            val other = event.changes.fastFirstOrNull { it.pressed } ?: return change
            pointer = other.id
        } else if (change.previousPosition != change.position) {
            return change
        }
    }
}

private const val WobbleKick = 34f
private const val PressKick = 10f
private const val MinPressMillis = 90L

class InteractiveHighlight(
    val animationScope: CoroutineScope,
    val motion: () -> MotionConfig,
    val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset }
) {
    private val pressInSpec get() = spring(motion().damping(0.66f), motion().stiffness(620f), 0.001f)
    private val pressOutSpec get() = spring(motion().damping(0.5f), motion().stiffness(380f), 0.001f)
    private val positionSpec get() = spring(motion().damping(0.52f), motion().stiffness(360f), Offset.VisibilityThreshold)
    private val wobbleSpec get() = spring(motion().damping(0.42f), motion().stiffness(420f), 0.001f)
    private val glowInSpec get() = spring(1f, motion().stiffness(900f), 0.001f)
    private val glowOutSpec get() = spring(1f, motion().stiffness(380f), 0.001f)

    private val pressAnim = Animatable(0f, 0.001f)
    private val positionAnim = Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)
    private val wobbleAnim = Animatable(0f, 0.001f)
    private val glowAnim = Animatable(0f, 0.001f)

    private var startPosition = Offset.Zero
    private var positionJob: Job? = null
    private var releaseJob: Job? = null
    private var downAt = 0L

    val pressProgress: Float get() = pressAnim.value
    val offset: Offset get() = positionAnim.value - startPosition
    val wobble: Float get() = wobbleAnim.value

    private val shader: Shader? by lazy(LazyThreadSafetyMode.NONE) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) PressGlow.create() else null
    }

    val modifier: Modifier = Modifier.drawWithContent {
        val progress = glowAnim.value.fastCoerceIn(0f, 1f)
        if (progress > 0f) {
            val s = shader
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && s != null) {
                drawRect(Color.White.copy(0.08f * progress), blendMode = BlendMode.Plus)
                val p = position(size, positionAnim.value)
                PressGlow.update(
                    s, size, Color.White.copy(0.15f * progress).toArgb(), size.minDimension * 1.5f,
                    Offset(p.x.fastCoerceIn(0f, size.width), p.y.fastCoerceIn(0f, size.height))
                )
                drawRect(ShaderBrush(s), blendMode = BlendMode.Plus)
            } else {
                drawRect(Color.White.copy(0.20f * progress), blendMode = BlendMode.Plus)
            }
        }
        drawContent()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object PressGlow {
        // Allocate per InteractiveHighlight so concurrent glass presses never clobber shared uniforms.
        fun create(): Shader = RuntimeShader(
            """
uniform float2 size;
layout(color) uniform half4 color;
uniform float radius;
uniform float2 position;

half4 main(float2 coord) {
    float dist = distance(coord, position);
    float intensity = 1.0 - smoothstep(radius * 0.5, max(radius, 0.001), dist);
    return color * intensity;
}"""
        )

        fun update(shader: Shader, size: Size, color: Int, radius: Float, position: Offset) {
            (shader as RuntimeShader).apply {
                setFloatUniform("size", size.width, size.height)
                setColorUniform("color", color)
                setFloatUniform("radius", radius)
                setFloatUniform("position", position.x, position.y)
            }
        }
    }

    private fun release() {
        positionJob?.cancel()
        releaseJob?.cancel()
        releaseJob = animationScope.launch {
            val held = SystemClock.uptimeMillis() - downAt
            if (held < MinPressMillis) delay(MinPressMillis - held)
            val kick = WobbleKick * motion().wobble.fastCoerceIn(0f, 3f) * pressAnim.value.fastCoerceIn(0f, 1.1f)
            launch { wobbleAnim.animateTo(0f, wobbleSpec, initialVelocity = kick) }
            launch { pressAnim.animateTo(0f, pressOutSpec) }
            launch { glowAnim.animateTo(0f, glowOutSpec) }
            launch { positionAnim.animateTo(startPosition, positionSpec) }
        }
    }

    val gestureModifier: Modifier = Modifier.pointerInput(animationScope) {
        inspectDragGestures(
            onDragStart = { down ->
                startPosition = down.position
                downAt = SystemClock.uptimeMillis()
                positionJob?.cancel()
                releaseJob?.cancel()
                animationScope.launch {
                    launch { pressAnim.animateTo(1f, pressInSpec) }
                    launch { glowAnim.animateTo(1f, glowInSpec) }
                    launch { positionAnim.snapTo(startPosition) }
                    launch { wobbleAnim.animateTo(0f, wobbleSpec, initialVelocity = -PressKick) }
                }
            },
            onDragEnd = { release() },
            onDragCancel = { release() }
        ) { change, _ ->
            positionJob?.cancel()
            positionJob = animationScope.launch { positionAnim.snapTo(change.position) }
        }
    }
}

fun GraphicsLayerScope.liquidPressTransform(h: InteractiveHighlight, motion: MotionConfig) {
    val width = size.width
    val height = size.height
    if (!(width > 0f && height > 0f) || motion.reduceMotion) return
    val progress = h.pressProgress
    val scale = lerp(1f, 1f + 4f.dp.toPx() * motion.press.fastCoerceIn(0f, 2.5f) / height, progress)
    val maxOffset = size.minDimension
    val stretch = motion.stretch.fastCoerceIn(0f, 2.5f)
    val k = 0.05f * stretch
    val offset = h.offset
    translationX = maxOffset * tanh(k * offset.x / maxOffset)
    translationY = maxOffset * tanh(k * offset.y / maxOffset)
    val maxDragScale = 4f.dp.toPx() * stretch / height
    val angle = atan2(offset.y, offset.x)
    val w = h.wobble
    val wobbleX = w * (2.5f.dp.toPx() / width).fastCoerceAtMost(0.045f)
    val wobbleY = w * (2.5f.dp.toPx() / height).fastCoerceAtMost(0.045f)
    scaleX = scale + maxDragScale * abs(cos(angle) * offset.x / size.maxDimension) * (width / height).fastCoerceAtMost(1f) + wobbleX
    scaleY = scale + maxDragScale * abs(sin(angle) * offset.y / size.maxDimension) * (height / width).fastCoerceAtMost(1f) - wobbleY
}

class DampedDragAnimation(
    private val animationScope: CoroutineScope,
    private val motion: () -> MotionConfig,
    initialValue: Float,
    val valueRange: ClosedRange<Float>,
    private val visibilityThreshold: Float,
    private val initialScale: Float,
    private val pressedScale: Float,
    val onDragStarted: DampedDragAnimation.(position: Offset) -> Unit,
    val onDragStopped: DampedDragAnimation.() -> Unit,
    val onDrag: DampedDragAnimation.(size: IntSize, dragAmount: Offset) -> Unit
) {
    private val valueSpec = spring(1f, 1000f, visibilityThreshold)
    private val velocitySpec get() = spring(motion().damping(0.5f), motion().stiffness(300f), visibilityThreshold * 10f)
    private val pressSpec = spring(1f, 1000f, 0.001f)
    private val scaleXSpec get() = spring(motion().damping(0.6f), motion().stiffness(250f), 0.001f)
    private val scaleYSpec get() = spring(motion().damping(0.7f), motion().stiffness(250f), 0.001f)

    private val valueAnim = Animatable(initialValue, visibilityThreshold)
    private val velocityAnim = Animatable(0f, 5f)
    private val pressAnim = Animatable(0f, 0.001f)
    private val scaleXAnim = Animatable(initialScale, 0.001f)
    private val scaleYAnim = Animatable(initialScale, 0.001f)
    private val mutex = MutatorMutex()
    private val tracker = VelocityTracker()

    val value: Float get() = valueAnim.value
    val targetValue: Float get() = valueAnim.targetValue
    val pressProgress: Float get() = pressAnim.value
    val scaleX: Float get() = scaleXAnim.value
    val scaleY: Float get() = scaleYAnim.value
    val velocity: Float get() = velocityAnim.value

    val modifier: Modifier = Modifier.pointerInput(Unit) {
        inspectDragGestures(
            onDragStart = { down -> onDragStarted(down.position); press() },
            onDragEnd = { onDragStopped(); release() },
            onDragCancel = { onDragStopped(); release() }
        ) { _, dragAmount -> onDrag(size, dragAmount) }
    }

    fun press() {
        tracker.resetTracking()
        animationScope.launch {
            launch { pressAnim.animateTo(1f, pressSpec) }
            launch { scaleXAnim.animateTo(pressedScale, scaleXSpec) }
            launch { scaleYAnim.animateTo(pressedScale, scaleYSpec) }
        }
    }

    fun release() {
        animationScope.launch {
            awaitFrame()
            if (value != targetValue) {
                val threshold = (valueRange.endInclusive - valueRange.start) * 0.025f
                snapshotFlow { valueAnim.value }.filter { abs(it - valueAnim.targetValue) < threshold }.first()
            }
            launch { pressAnim.animateTo(0f, pressSpec) }
            launch { scaleXAnim.animateTo(initialScale, scaleXSpec) }
            launch { scaleYAnim.animateTo(initialScale, scaleYSpec) }
        }
    }

    fun updateValue(value: Float) {
        val target = value.coerceIn(valueRange)
        animationScope.launch { valueAnim.animateTo(target, valueSpec) { updateVelocity() } }
    }

    fun animateToValue(value: Float) {
        animationScope.launch {
            mutex.mutate {
                press()
                val target = value.coerceIn(valueRange)
                launch { valueAnim.animateTo(target, valueSpec) }
                if (velocity != 0f) launch { velocityAnim.animateTo(0f, velocitySpec) }
                release()
            }
        }
    }

    private fun updateVelocity() {
        tracker.addPosition(System.currentTimeMillis(), Offset(value, 0f))
        val v = tracker.calculateVelocity().x / (valueRange.endInclusive - valueRange.start)
        animationScope.launch { velocityAnim.animateTo(v, velocitySpec) }
    }
}
