package com.axiotune.app.ui.components

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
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
 * Uses the same downscale-factor optimization principle as Dimezis/BlurView (`scaleFactor = 4f`):
 * we blur a scaled-down GPU copy with a saturation ColorMatrix boost so it renders true creamy
 * Apple-style frosted glass at a fraction of full-resolution blur cost.
 *
 * Note: GLSurfaceView (e.g. KawarpShaderBackdrop) cannot be captured by GraphicsLayer OR BlurView;
 * pass [fallbackBackdrop] (pre-blurred artwork ImageBitmap) for glass placed over GL surfaces.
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
    /**
     * Chained GPU RenderEffect: saturation boost (counteracts blur wash-out just like iOS
     * UIVisualEffectView) + Gaussian blur with MIRROR edges (prevents dark border bleed).
     */
    fun create(radiusPx: Float, saturation: Float = 1.65f): androidx.compose.ui.graphics.RenderEffect {
        val safeRadius = radiusPx.coerceIn(2f, 120f)
        val blur = RenderEffect.createBlurEffect(safeRadius, safeRadius, Shader.TileMode.MIRROR)
        val cm = ColorMatrix().apply { setSaturation(saturation.coerceIn(1f, 2.2f)) }
        val sat = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm))
        return RenderEffect.createChainEffect(blur, sat).asComposeRenderEffect()
    }
}

/**
 * Optimized hardware-accelerated frosted glass surface:
 * - Android 12+ (API 31+): Live sibling backdrop blurred with dp-scaled radius (downscale-factor
 *   math matching BlurView) + 1.65x saturation boost + milky frost tint + specular rim.
 * - Over OpenGL surfaces (`GLSurfaceView`), uses [LocalBackdropImage] (pre-blurred artwork texture)
 *   so glass pills/menus are ALWAYS genuinely frosted and never turn transparent.
 * - Android 7–11 (API 24–30): Uses [LocalBackdropImage] if available or rich frosted scrim.
 */
@Composable
fun FrostedGlassBox(
    shape: Shape,
    modifier: Modifier = Modifier,
    blurRadius: Float = 24f, // Interpreted as dp-equivalent blur strength when live-blurring
    overlayColor: Color = Color(0x9918181E),
    tintAlphaWhenBlurred: Float = 0.56f,
    saturationBoost: Float = 1.65f,
    borderWidth: Dp = 0.8.dp,
    borderTopAlpha: Float = 0.34f,
    borderBottomAlpha: Float = 0.10f,
    backdropState: BackdropBlurState? = LocalBackdropBlur.current,
    fallbackImage: ImageBitmap? = LocalBackdropImage.current,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val useLiveBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && backdropState != null && fallbackImage == null
    val hasImageFrost = fallbackImage != null
    var myOriginInRoot by remember { mutableStateOf(Offset.Zero) }

    // Downscale factor = 0.35f -> ~8x fewer blur pixels on GPU while widening the effective frost radius!
    val downscale = 0.35f
    val blurEffect = remember(blurRadius, saturationBoost, useLiveBlur, hasImageFrost, density.density) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (useLiveBlur || hasImageFrost)) {
            val rawPx = blurRadius * density.density * downscale
            Api31FrostEffect.create(radiusPx = rawPx.coerceIn(10f, 44f), saturation = saturationBoost)
        } else null
    }
    val effectiveTint = remember(overlayColor, tintAlphaWhenBlurred, useLiveBlur, hasImageFrost) {
        if (useLiveBlur || hasImageFrost) {
            overlayColor.copy(alpha = tintAlphaWhenBlurred.coerceIn(0.28f, 0.78f))
        } else overlayColor
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    myOriginInRoot = coords.positionInRoot()
                }
            }
            .clip(shape)
    ) {
        when {
            hasImageFrost && fallbackImage != null -> {
                // Real blurred cover-art frosting (works cleanly over GLSurfaceView & on API 24+)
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
                    val scale = maxOf(size.width / fallbackImage.width, size.height / fallbackImage.height) * 1.4f
                    val dw = (fallbackImage.width * scale).roundToInt().coerceAtLeast(1)
                    val dh = (fallbackImage.height * scale).roundToInt().coerceAtLeast(1)
                    drawImage(
                        image = fallbackImage,
                        dstOffset = IntOffset(
                            ((size.width - dw) / 2f).roundToInt(),
                            ((size.height - dh) / 2f).roundToInt()
                        ),
                        dstSize = IntSize(dw, dh),
                        alpha = 0.92f,
                        filterQuality = FilterQuality.High
                    )
                }
            }
            useLiveBlur && backdropState != null && blurEffect != null -> {
                // True BlurView-style downscaled live GPU blur (1/downscale = ~8-16x fewer pixels blurred!)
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
                    if (backdropState.hasRecorded) {
                        val dx = backdropState.originInRoot.x - myOriginInRoot.x
                        val dy = backdropState.originInRoot.y - myOriginInRoot.y
                        scale(scaleX = downscale, scaleY = downscale, pivot = Offset.Zero) {
                            translate(left = dx, top = dy) {
                                drawLayer(backdropState.layer)
                            }
                        }
                    }
                }
            }
        }

        // Translucent smoked/acrylic frost plate (gives genuine frosted depth instead of clear glass)
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(effectiveTint)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.16f),
                            Color.White.copy(alpha = 0.04f),
                            Color.Black.copy(alpha = 0.14f)
                        )
                    )
                )
        )

        // Subtle inner edge bevel + top-lit specular glass hairline rim
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(
                    width = borderWidth,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = borderTopAlpha),
                            Color.White.copy(alpha = 0.06f),
                            Color.White.copy(alpha = borderBottomAlpha)
                        )
                    ),
                    shape = shape
                )
        )

        content()
    }
}
