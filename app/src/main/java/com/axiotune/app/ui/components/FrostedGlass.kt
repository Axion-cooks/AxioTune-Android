package com.axiotune.app.ui.components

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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shared handle to the sibling background [GraphicsLayer] recorded by [BackdropBlurHost].
 * Strictly sibling-only (glass surfaces must never sit inside the recorded host) to guarantee
 * zero recursion and zero ViewTreeObserver/OnPreDrawListener crashes.
 */
@Stable
class BackdropBlurState(
    val layer: GraphicsLayer
) {
    var originInRoot by mutableStateOf(Offset.Zero)
    var hasFrame by mutableStateOf(false)
}

val LocalBackdropBlur = compositionLocalOf<BackdropBlurState?> { null }

/**
 * Records [content] into a hardware [GraphicsLayer] so sibling [FrostedGlassBox] overlays
 * can sample and GPU-blur the live pixels directly behind them (Android 12+ RenderEffect).
 */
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
                    state.hasFrame = state.layer.size.width > 0 && state.layer.size.height > 0
                    drawLayer(state.layer)
                } else {
                    drawContent()
                }
            },
        content = content
    )
}

/**
 * Convenience provider wrapping a screen root when overlays live in a sibling slot.
 */
@Composable
fun ProvideBackdropBlur(
    state: BackdropBlurState,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalBackdropBlur provides state, content = content)
}

@RequiresApi(Build.VERSION_CODES.S)
private object Api31BlurEffect {
    fun create(radiusPx: Float): androidx.compose.ui.graphics.RenderEffect {
        val safe = radiusPx.coerceIn(1f, 80f)
        return RenderEffect.createBlurEffect(safe, safe, Shader.TileMode.MIRROR).asComposeRenderEffect()
    }
}

/**
 * Real hardware-accelerated frosted glass surface:
 * - Android 12+ (API 31+): Samples the live pixels behind this box from [LocalBackdropBlur]
 *   and runs native GPU [RenderEffect.createBlurEffect], layered under a translucent glass tint
 *   and top-lit specular hairline border.
 * - Android 7–11 (API 24–30): Graceful translucent glass tint + specular sheen fallback.
 */
@Composable
fun FrostedGlassBox(
    shape: Shape,
    modifier: Modifier = Modifier,
    blurRadius: Float = 28f,
    overlayColor: Color = Color(0x8A18181E),
    tintAlphaWhenBlurred: Float = 0.44f,
    borderWidth: Dp = 0.6.dp,
    borderTopAlpha: Float = 0.28f,
    borderBottomAlpha: Float = 0.08f,
    backdropState: BackdropBlurState? = LocalBackdropBlur.current,
    content: @Composable BoxScope.() -> Unit
) {
    val canRealBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && backdropState != null
    var myOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    val blurEffect = remember(blurRadius, canRealBlur) {
        if (canRealBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Api31BlurEffect.create(blurRadius)
        } else null
    }
    val effectiveTint = remember(overlayColor, tintAlphaWhenBlurred, canRealBlur) {
        if (canRealBlur) overlayColor.copy(alpha = tintAlphaWhenBlurred.coerceIn(0.18f, 0.72f))
        else overlayColor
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
        if (canRealBlur && blurEffect != null && backdropState != null) {
            // Real blurred live pixels from sibling backdrop (clipped to glass shape, zero recursion)
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        clip = true
                        renderEffect = blurEffect
                    }
            ) {
                if (backdropState.hasFrame) {
                    val dx = backdropState.originInRoot.x - myOriginInRoot.x
                    val dy = backdropState.originInRoot.y - myOriginInRoot.y
                    translate(left = dx, top = dy) {
                        drawLayer(backdropState.layer)
                    }
                }
            }
        }
        // Subtle frosted tint + luminous top specular frost gradient
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(effectiveTint)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (canRealBlur) 0.14f else 0.10f),
                            Color.White.copy(alpha = 0.03f),
                            Color.Black.copy(alpha = if (canRealBlur) 0.12f else 0.18f)
                        )
                    )
                )
        )
        // Top-lit specular glass hairline rim
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(
                    width = borderWidth,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = borderTopAlpha),
                            Color.White.copy(alpha = borderBottomAlpha)
                        )
                    ),
                    shape = shape
                )
        )
        content()
    }
}
