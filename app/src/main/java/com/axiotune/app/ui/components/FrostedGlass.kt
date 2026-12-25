package com.axiotune.app.ui.components

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.axiotune.app.model.AppSettings
import com.axiotune.app.model.GlassPreset
import com.axiotune.app.model.MotionPreset
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * ArtefactApp/Artefact-inspired Glass & Motion style holders driven directly by [AppSettings].
 * Multiplies each component's designed frost, tint, saturation, highlight, and spring physics.
 */
@Immutable
data class GlassConfig(
    val preset: GlassPreset = GlassPreset.DEFAULT,
    val blur: Float = 1.0f,
    val tint: Float = 1.0f,
    val saturation: Float = 1.55f,
    val highlight: Float = 1.0f
) {
    val isSimple: Boolean get() = preset == GlassPreset.SIMPLE || blur <= 0.02f
}

@Immutable
data class MotionConfig(
    val preset: MotionPreset = MotionPreset.BALANCED,
    val bounce: Float = 1.0f,
    val reduceMotion: Boolean = false
) {
    fun damping(base: Float): Float {
        if (reduceMotion) return 1f
        val d = base * preset.dampingScale / bounce.coerceIn(0.4f, 1.8f)
        return d.coerceIn(0.28f, 1.0f)
    }

    fun stiffness(base: Float): Float =
        (base * preset.stiffnessScale).coerceIn(80f, 1600f)

    fun durationMs(base: Int): Int =
        if (reduceMotion) 0 else (base * preset.durationScale).roundToInt().coerceIn(80, 1200)
}

fun AppSettings.toGlassConfig(): GlassConfig = GlassConfig(
    preset = glassPreset,
    blur = glassBlur,
    tint = glassTint,
    saturation = glassSaturation,
    highlight = glassHighlight
)

fun AppSettings.toMotionConfig(): MotionConfig = MotionConfig(
    preset = motionPreset,
    bounce = motionBounce,
    reduceMotion = reduceMotion
)

@Stable
class BackdropBlurState(
    val layer: GraphicsLayer
) {
    var originInRoot by mutableStateOf(Offset.Zero)
    var hasRecorded: Boolean = false
}

val LocalBackdropBlur = compositionLocalOf<BackdropBlurState?> { null }
val LocalBackdropImage = compositionLocalOf<ImageBitmap?> { null }
val LocalGlassConfig = compositionLocalOf { GlassConfig() }
val LocalMotionConfig = compositionLocalOf { MotionConfig() }

@Composable
fun rememberBackdropBlurState(): BackdropBlurState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { BackdropBlurState(layer) }
}

@Composable
fun BackdropBlurSource(
    state: BackdropBlurState,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val glass = LocalGlassConfig.current
    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    state.originInRoot = coords.positionInRoot()
                }
            }
            .drawWithContent {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !glass.isSimple) {
                    state.layer.record {
                        this@drawWithContent.drawContent()
                    }
                    state.hasRecorded = state.layer.size.width > 0 && state.layer.size.height > 0
                    drawLayer(state.layer)
                } else {
                    drawContent()
                }
            },
        content = content
    )
}

@Composable
fun ProvideBackdropBlur(
    state: BackdropBlurState?,
    fallbackImage: ImageBitmap? = null,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalBackdropBlur provides state,
        LocalBackdropImage provides fallbackImage,
        content = content
    )
}

@RequiresApi(Build.VERSION_CODES.S)
private object Api31FrostEffect {
    fun create(radiusPx: Float, saturation: Float = 1.55f): androidx.compose.ui.graphics.RenderEffect {
        val safeRadius = radiusPx.coerceIn(1f, 120f)
        val blur = RenderEffect.createBlurEffect(safeRadius, safeRadius, Shader.TileMode.MIRROR)
        val cm = ColorMatrix().apply { setSaturation(saturation.coerceIn(0.6f, 2.4f)) }
        val sat = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm))
        return RenderEffect.createChainEffect(blur, sat).asComposeRenderEffect()
    }
}

/**
 * Artefact-inspired Liquid Glass surface respecting user's live [LocalGlassConfig] & [LocalMotionConfig]:
 * - **Simple/Lite preset:** Zero GPU blur, crisp translucent panel for low-end phones.
 * - **Default / Frosted / Crystal:** Downscaled (`0.35f`) GPU Gaussian blur + saturation ColorMatrix
 *   + press jiggle spring + finger-tracking radial specular highlight + optical dual-tone rim.
 */
@Composable
fun FrostedGlassBox(
    shape: Shape,
    modifier: Modifier = Modifier,
    blurRadius: Float = 24f,
    overlayColor: Color = Color(0xAA17171E),
    tintAlphaWhenBlurred: Float = 0.56f,
    saturationBoost: Float = 1.55f,
    borderWidth: Dp = 0.85.dp,
    borderTopAlpha: Float = 0.36f,
    borderBottomAlpha: Float = 0.12f,
    interactiveJiggle: Boolean = true,
    backdropState: BackdropBlurState? = LocalBackdropBlur.current,
    fallbackImage: ImageBitmap? = LocalBackdropImage.current,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val glass = LocalGlassConfig.current
    val motion = LocalMotionConfig.current

    val effectiveBlurDp = (blurRadius * glass.blur).coerceIn(0f, 64f)
    val effectiveSat = ((saturationBoost + glass.saturation) * 0.5f).coerceIn(0.8f, 2.2f)
    val effectiveTintAlpha = (tintAlphaWhenBlurred * glass.tint).coerceIn(0.24f, 0.92f)
    val hiScale = glass.highlight.coerceIn(0f, 2f)

    val allowBlur = !glass.isSimple && effectiveBlurDp >= 2f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val useLiveBlur = allowBlur && backdropState != null && fallbackImage == null
    val hasImageFrost = fallbackImage != null && !glass.isSimple

    var myOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var isPressed by remember { mutableStateOf(false) }
    var touchPos by remember { mutableStateOf(Offset.Unspecified) }

    val jiggle = interactiveJiggle && !motion.reduceMotion
    val jiggleScaleX by animateFloatAsState(
        targetValue = if (jiggle && isPressed) 1.028f else 1f,
        animationSpec = spring(dampingRatio = motion.damping(0.50f), stiffness = motion.stiffness(380f)),
        label = "lgScaleX"
    )
    val jiggleScaleY by animateFloatAsState(
        targetValue = if (jiggle && isPressed) 0.962f else 1f,
        animationSpec = spring(dampingRatio = motion.damping(0.50f), stiffness = motion.stiffness(380f)),
        label = "lgScaleY"
    )
    val highlightAlpha by animateFloatAsState(
        targetValue = if (jiggle && isPressed) hiScale else 0f,
        animationSpec = if (isPressed) tween(85) else spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "lgHighlight"
    )

    val downscale = 0.35f
    val blurEffect = remember(effectiveBlurDp, effectiveSat, allowBlur, useLiveBlur, hasImageFrost, density.density) {
        if (allowBlur && (useLiveBlur || hasImageFrost)) {
            val rawPx = effectiveBlurDp * density.density * downscale
            Api31FrostEffect.create(radiusPx = rawPx.coerceIn(4f, 48f), saturation = effectiveSat)
        } else null
    }
    val effectiveTint = remember(overlayColor, effectiveTintAlpha, glass.isSimple) {
        if (glass.isSimple) overlayColor.copy(alpha = (effectiveTintAlpha + 0.22f).coerceIn(0.68f, 0.94f))
        else overlayColor.copy(alpha = effectiveTintAlpha)
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                if (jiggle) {
                    scaleX = jiggleScaleX
                    scaleY = jiggleScaleY
                }
            }
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    myOriginInRoot = coords.positionInRoot()
                }
            }
            .pointerInput(jiggle) {
                if (!jiggle) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val active = event.changes.firstOrNull { it.pressed }
                        if (active != null) {
                            isPressed = true
                            touchPos = active.position
                        } else {
                            isPressed = false
                        }
                    }
                }
            }
            .clip(shape)
    ) {
        if (hasImageFrost) {
            val img = fallbackImage
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .let { mod ->
                        if (blurEffect != null) {
                            mod.graphicsLayer {
                                clip = true
                                renderEffect = blurEffect
                            }
                        } else mod
                    }
            ) {
                val scale = maxOf(size.width / img.width, size.height / img.height) * 1.4f
                val dw = (img.width * scale).roundToInt().coerceAtLeast(1)
                val dh = (img.height * scale).roundToInt().coerceAtLeast(1)
                drawImage(
                    image = img,
                    dstOffset = IntOffset(
                        ((size.width - dw) / 2f).roundToInt(),
                        ((size.height - dh) / 2f).roundToInt()
                    ),
                    dstSize = IntSize(dw, dh),
                    alpha = 0.88f,
                    filterQuality = FilterQuality.High
                )
            }
        } else if (useLiveBlur && blurEffect != null) {
            val bState = backdropState
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .layout { measurable, constraints ->
                        val fullW = constraints.maxWidth.coerceAtLeast(1)
                        val fullH = constraints.maxHeight.coerceAtLeast(1)
                        val smallW = ceil(fullW * downscale).toInt().coerceAtLeast(1)
                        val smallH = ceil(fullH * downscale).toInt().coerceAtLeast(1)
                        val placeable = measurable.measure(Constraints.fixed(smallW, smallH))
                        layout(fullW, fullH) { placeable.place(0, 0) }
                    }
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = 1f / downscale
                        scaleY = 1f / downscale
                        clip = true
                        renderEffect = blurEffect
                    }
            ) {
                if (bState.hasRecorded) {
                    val dx = bState.originInRoot.x - myOriginInRoot.x
                    val dy = bState.originInRoot.y - myOriginInRoot.y
                    scale(scaleX = downscale, scaleY = downscale, pivot = Offset.Zero) {
                        translate(left = dx, top = dy) {
                            drawLayer(bState.layer)
                        }
                    }
                }
            }
        }

        // Smoked acrylic frost plate
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(effectiveTint)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.14f * hiScale),
                            Color.White.copy(alpha = 0.02f),
                            Color.Black.copy(alpha = 0.16f)
                        )
                    )
                )
        )

        // Finger-tracking specular light sheen
        if (highlightAlpha > 0.01f && touchPos != Offset.Unspecified) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val r = maxOf(size.width, size.height) * 0.65f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = (0.24f * highlightAlpha).coerceAtMost(0.45f)),
                            Color(0xFFD6E8FF).copy(alpha = (0.08f * highlightAlpha).coerceAtMost(0.18f)),
                            Color.Transparent
                        ),
                        center = touchPos,
                        radius = r.coerceAtLeast(1f)
                    ),
                    radius = r.coerceAtLeast(1f),
                    center = touchPos
                )
            }
        }

        // Optical rim light (scaled by Highlight slider)
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(
                    width = borderWidth,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color(0xFFEAF3FF).copy(alpha = (borderTopAlpha * hiScale).coerceAtMost(0.65f)),
                            Color.White.copy(alpha = (0.06f * hiScale).coerceAtMost(0.18f)),
                            Color(0xFFFFF3EC).copy(alpha = (borderBottomAlpha * hiScale).coerceAtMost(0.28f))
                        )
                    ),
                    shape = shape
                )
        )

        content()
    }
}
