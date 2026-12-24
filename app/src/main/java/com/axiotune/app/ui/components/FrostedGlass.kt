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
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Shared handle to the sibling background [GraphicsLayer] recorded by [BackdropBlurSource].
 * Applies BlurView-style downsampling (`0.35f`) + saturation ColorMatrix boost (`1.7x`).
 *
 * Note: GLSurfaceView (KawarpShaderBackdrop) cannot be captured by GraphicsLayer or BlurView;
 * pass [fallbackImage] (pre-blurred artwork bitmap) for glass placed over GL surfaces.
 */
@Stable
class BackdropBlurState(
    val layer: GraphicsLayer
) {
    var originInRoot by mutableStateOf(Offset.Zero)
    var hasRecorded: Boolean = false
}

val LocalBackdropBlur = compositionLocalOf<BackdropBlurState?> { null }
val LocalBackdropImage = compositionLocalOf<ImageBitmap?> { null }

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
    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    state.originInRoot = coords.positionInRoot()
                }
            }
            .drawWithContent {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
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
    fun create(radiusPx: Float, saturation: Float = 1.65f): androidx.compose.ui.graphics.RenderEffect {
        val safeRadius = radiusPx.coerceIn(2f, 120f)
        val blur = RenderEffect.createBlurEffect(safeRadius, safeRadius, Shader.TileMode.MIRROR)
        val cm = ColorMatrix().apply { setSaturation(saturation.coerceIn(1f, 2.2f)) }
        val sat = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm))
        return RenderEffect.createChainEffect(blur, sat).asComposeRenderEffect()
    }
}

/**
 * Optimized Liquid Glass surface inspired by `Kyant0/AndroidLiquidGlass` (`io.github.kyant0:backdrop`):
 * - Real downscaled GPU Gaussian blur (`scaleFactor = 0.35f`, ~8x fewer pixels blurred) + saturation boost
 * - Pre-blurred cover artwork frosting over `GLSurfaceView` (zero transparent holes)
 * - **Liquid Glass Jiggle** (`interactiveJiggle`): underdamped squash-and-stretch spring on touch/release
 * - **Interactive Touch Specular Highlight**: radial lens light follows finger without stealing clicks
 * - Optical dual-tone specular hairline rim + crisp smoked acrylic plate for readable text.
 */
@Composable
fun FrostedGlassBox(
    shape: Shape,
    modifier: Modifier = Modifier,
    blurRadius: Float = 26f,
    overlayColor: Color = Color(0xAA17171E),
    tintAlphaWhenBlurred: Float = 0.58f,
    saturationBoost: Float = 1.72f,
    borderWidth: Dp = 0.85.dp,
    borderTopAlpha: Float = 0.38f,
    borderBottomAlpha: Float = 0.12f,
    interactiveJiggle: Boolean = true,
    backdropState: BackdropBlurState? = LocalBackdropBlur.current,
    fallbackImage: ImageBitmap? = LocalBackdropImage.current,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val useLiveBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && backdropState != null && fallbackImage == null
    val hasImageFrost = fallbackImage != null
    var myOriginInRoot by remember { mutableStateOf(Offset.Zero) }

    // Interactive liquid glass state (pointer pass Initial never consumes child clicks!)
    var isPressed by remember { mutableStateOf(false) }
    var touchPos by remember { mutableStateOf(Offset.Unspecified) }

    val jiggleScaleX by animateFloatAsState(
        targetValue = if (interactiveJiggle && isPressed) 1.028f else 1f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 360f),
        label = "lgScaleX"
    )
    val jiggleScaleY by animateFloatAsState(
        targetValue = if (interactiveJiggle && isPressed) 0.962f else 1f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 360f),
        label = "lgScaleY"
    )
    val highlightAlpha by animateFloatAsState(
        targetValue = if (interactiveJiggle && isPressed) 1f else 0f,
        animationSpec = if (isPressed) tween(90) else spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "lgHighlight"
    )

    val downscale = 0.35f
    val blurEffect = remember(blurRadius, saturationBoost, useLiveBlur, hasImageFrost, density.density) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (useLiveBlur || hasImageFrost)) {
            val rawPx = blurRadius * density.density * downscale
            Api31FrostEffect.create(radiusPx = rawPx.coerceIn(10f, 44f), saturation = saturationBoost)
        } else null
    }
    val effectiveTint = remember(overlayColor, tintAlphaWhenBlurred, useLiveBlur, hasImageFrost) {
        if (useLiveBlur || hasImageFrost) {
            overlayColor.copy(alpha = tintAlphaWhenBlurred.coerceIn(0.32f, 0.92f))
        } else overlayColor
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                if (interactiveJiggle) {
                    scaleX = jiggleScaleX
                    scaleY = jiggleScaleY
                }
            }
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    myOriginInRoot = coords.positionInRoot()
                }
            }
            .pointerInput(interactiveJiggle) {
                if (!interactiveJiggle) return@pointerInput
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
            val img = fallbackImage!!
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
            val bState = backdropState!!
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .layout { measurable, constraints ->
                        val fullW = constraints.maxWidth.coerceAtLeast(1)
                        val fullH = constraints.maxHeight.coerceAtLeast(1)
                        val smallW = ceil(fullW * downscale).toInt().coerceAtLeast(1)
                        val smallH = ceil(fullH * downscale).toInt().coerceAtLeast(1)
                        val placeable = measurable.measure(Constraints.fixed(smallW, smallH))
                        layout(fullW, fullH) {
                            placeable.place(0, 0)
                        }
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

        // Smoked acrylic frost plate (keeps text high-contrast & genuinely frosted)
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(effectiveTint)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.16f),
                            Color.White.copy(alpha = 0.03f),
                            Color.Black.copy(alpha = 0.16f)
                        )
                    )
                )
        )

        // Interactive Liquid Glass touch specular sheen (`InteractiveHighlight`)
        if (highlightAlpha > 0.01f && touchPos != Offset.Unspecified) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val r = maxOf(size.width, size.height) * 0.65f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.24f * highlightAlpha),
                            Color(0xFFD6E8FF).copy(alpha = 0.08f * highlightAlpha),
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

        // Dual-tone optical refraction rim (cool top highlight + soft bottom bounce)
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(
                    width = borderWidth,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color(0xFFEAF3FF).copy(alpha = borderTopAlpha),
                            Color.White.copy(alpha = 0.07f),
                            Color(0xFFFFF3EC).copy(alpha = borderBottomAlpha)
                        )
                    ),
                    shape = shape
                )
        )

        content()
    }
}
