package com.axiotune.app.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.axiotune.app.model.AppSettings
import com.axiotune.app.model.GlassPreset
import com.axiotune.app.model.MotionPreset
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import kotlin.math.roundToInt

/**
 * Exact GlassConfig & MotionConfig ported from ArtefactApp/Artefact (`Style.kt` & `Motion.kt`),
 * backed directly by the real `com.kyant.backdrop` AGSL lens refraction library.
 */
@Immutable
data class GlassConfig(
    val preset: GlassPreset = GlassPreset.CRYSTAL,
    val blur: Float = GlassPreset.CRYSTAL.blur,
    val refractionHeight: Float = GlassPreset.CRYSTAL.refractionHeight,
    val refractionAmount: Float = GlassPreset.CRYSTAL.refractionAmount,
    val depthEffect: Boolean = GlassPreset.CRYSTAL.depthEffect,
    val chromaticAberration: Boolean = GlassPreset.CRYSTAL.chromaticAberration,
    val saturation: Float = GlassPreset.CRYSTAL.saturation,
    val brightness: Float = GlassPreset.CRYSTAL.brightness,
    val tint: Float = GlassPreset.CRYSTAL.tint,
    val highlight: Float = GlassPreset.CRYSTAL.highlight
) {
    val isSimple: Boolean get() = preset == GlassPreset.SIMPLE || (blur <= 0.01f && refractionAmount <= 0.01f)
}

@Immutable
data class MotionConfig(
    val preset: MotionPreset = MotionPreset.SNAPPY,
    val bounce: Float = MotionPreset.SNAPPY.bounce,
    val speed: Float = MotionPreset.SNAPPY.speed,
    val press: Float = MotionPreset.SNAPPY.press,
    val wobble: Float = MotionPreset.SNAPPY.wobble,
    val stretch: Float = MotionPreset.SNAPPY.stretch,
    val bloom: Float = MotionPreset.SNAPPY.bloom,
    val reduceMotion: Boolean = false
) {
    /** Exact Artefact `MotionSettings.damping()` formula. */
    fun damping(designed: Float): Float =
        if (reduceMotion) 1f else (designed * (1f + (0.5f - bounce) * 1.2f)).coerceIn(0.12f, 0.98f)

    /** Exact Artefact `MotionSettings.stiffness()` formula. */
    fun stiffness(designed: Float): Float =
        designed * speed.coerceIn(0.4f, 2.5f)

    fun durationMs(base: Int): Int =
        if (reduceMotion) 0 else (base / speed.coerceIn(0.5f, 2f)).roundToInt().coerceIn(80, 1200)
}

fun AppSettings.toGlassConfig(): GlassConfig = GlassConfig(
    preset = glassPreset,
    blur = glassBlur,
    refractionHeight = glassRefractionHeight,
    refractionAmount = glassRefractionAmount,
    depthEffect = glassDepthEffect,
    chromaticAberration = glassChromaticAberration,
    saturation = glassSaturation,
    brightness = glassBrightness,
    tint = glassTint,
    highlight = glassHighlight
)

fun AppSettings.toMotionConfig(): MotionConfig = MotionConfig(
    preset = motionPreset,
    bounce = motionBounce,
    speed = motionSpeed,
    press = motionPress,
    wobble = motionWobble,
    stretch = motionStretch,
    bloom = motionBloom,
    reduceMotion = reduceMotion
)

/** Exact Artefact `glassEffects()` effect stack running on real `com.kyant.backdrop`. */
fun BackdropEffectScope.axioGlassEffects(
    style: GlassConfig,
    blurPx: Float,
    refractionHeightPx: Float,
    refractionAmountPx: Float,
    depthEffect: Boolean = false
) {
    if (style.saturation == 1.5f && style.brightness == 0f) vibrancy()
    else colorControls(brightness = style.brightness, saturation = style.saturation)
    blur(blurPx * style.blur)
    lens(
        refractionHeightPx * style.refractionHeight,
        refractionAmountPx * style.refractionAmount,
        depthEffect = depthEffect || style.depthEffect,
        chromaticAberration = style.chromaticAberration
    )
}

/** Exact Artefact `glassTint()`. */
fun Color.axioGlassTint(style: GlassConfig): Color {
    val frost = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) 1f + 0.45f * style.blur.coerceIn(0f, 3f) else 1f
    val k = style.tint * frost
    return if (k == 1f) this else copy(alpha = (alpha * k).coerceIn(0f, 1f))
}

/** Exact Artefact `glassHighlight()`. */
fun axioGlassHighlight(style: GlassConfig, base: Highlight = Highlight.Default): Highlight? =
    if (style.highlight <= 0f) null else base.copy(alpha = style.highlight.coerceIn(0f, 1f))

@Stable
class BackdropBlurState(
    val layerBackdrop: LayerBackdrop
)

val LocalBackdrop = staticCompositionLocalOf<Backdrop> { emptyBackdrop() }
val LocalBackdropBlur = compositionLocalOf<BackdropBlurState?> { null }
val LocalBackdropImage = compositionLocalOf<ImageBitmap?> { null }
val LocalGlassConfig = compositionLocalOf { GlassConfig() }
val LocalMotionConfig = compositionLocalOf { MotionConfig() }

@Composable
fun rememberBackdropBlurState(): BackdropBlurState {
    val lb = rememberLayerBackdrop()
    return remember(lb) { BackdropBlurState(lb) }
}

@Composable
fun BackdropBlurSource(
    state: BackdropBlurState,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.layerBackdrop(state.layerBackdrop),
        content = content
    )
}

@Composable
fun ProvideBackdropBlur(
    state: BackdropBlurState?,
    fallbackImage: ImageBitmap? = null,
    content: @Composable () -> Unit
) {
    val activeBackdrop: Backdrop = if (fallbackImage != null) {
        rememberCanvasBackdrop {
            val scale = maxOf(size.width / fallbackImage.width, size.height / fallbackImage.height) * 1.15f
            val dw = (fallbackImage.width * scale).roundToInt().coerceAtLeast(1)
            val dh = (fallbackImage.height * scale).roundToInt().coerceAtLeast(1)
            drawImage(
                image = fallbackImage,
                dstOffset = IntOffset(
                    ((size.width - dw) / 2f).roundToInt(),
                    ((size.height - dh) / 2f).roundToInt()
                ),
                dstSize = IntSize(dw, dh),
                filterQuality = FilterQuality.High
            )
        }
    } else {
        state?.layerBackdrop ?: emptyBackdrop()
    }
    CompositionLocalProvider(
        LocalBackdrop provides activeBackdrop,
        LocalBackdropBlur provides state,
        LocalBackdropImage provides fallbackImage,
        content = content
    )
}

/**
 * REAL Artefact Liquid Glass surface powered by `com.kyant.backdrop`:
 * - On Android 13+ (API 33): full AGSL `RuntimeShader` rounded-rect refraction, optional depth & chromatic aberration,
 *   real vibrancy/colorControls, RenderEffect Gaussian blur, Highlight shader rim, and `PressGlow` shader!
 * - On Android 12 (API 31-32): real RenderEffect Gaussian blur + vibrancy + Highlight + jelly wobble spring!
 * - On Android 7-11 (API 24-30): clean translucent glass fallback with tint scaled by preset frost.
 */
@Composable
fun FrostedGlassBox(
    shape: Shape,
    modifier: Modifier = Modifier,
    blurRadius: Float = 16f,
    overlayColor: Color = Color(0xAA17171E),
    tintAlphaWhenBlurred: Float = 0.42f,
    saturationBoost: Float = 1.5f,
    borderWidth: Dp = 0.85.dp,
    borderTopAlpha: Float = 0.36f,
    borderBottomAlpha: Float = 0.12f,
    lensHeightDp: Dp = 14.dp,
    lensAmountDp: Dp = 20.dp,
    interactiveJiggle: Boolean = true,
    backdropState: BackdropBlurState? = LocalBackdropBlur.current,
    fallbackImage: ImageBitmap? = LocalBackdropImage.current,
    content: @Composable BoxScope.() -> Unit
) {
    val glass = LocalGlassConfig.current
    val motion = LocalMotionConfig.current
    val backdrop = if (fallbackImage != null) {
        rememberCanvasBackdrop {
            val scale = maxOf(size.width / fallbackImage.width, size.height / fallbackImage.height) * 1.15f
            val dw = (fallbackImage.width * scale).roundToInt().coerceAtLeast(1)
            val dh = (fallbackImage.height * scale).roundToInt().coerceAtLeast(1)
            drawImage(
                image = fallbackImage,
                dstOffset = IntOffset(
                    ((size.width - dw) / 2f).roundToInt(),
                    ((size.height - dh) / 2f).roundToInt()
                ),
                dstSize = IntSize(dw, dh),
                filterQuality = FilterQuality.High
            )
        }
    } else {
        backdropState?.layerBackdrop ?: LocalBackdrop.current
    }

    val washColor = remember(overlayColor, tintAlphaWhenBlurred) {
        overlayColor.copy(alpha = tintAlphaWhenBlurred)
    }

    if (glass.isSimple) {
        Box(
            modifier = modifier
                .clip(shape)
                .background(overlayColor.copy(alpha = (tintAlphaWhenBlurred + 0.34f).coerceIn(0.68f, 0.94f)))
                .border(
                    width = borderWidth,
                    color = Color.White.copy(alpha = 0.14f),
                    shape = shape
                ),
            content = content
        )
        return
    }

    val scope = rememberCoroutineScope()
    val jiggle = interactiveJiggle && !motion.reduceMotion
    val pressHighlight = remember(scope, motion) {
        InteractiveHighlight(scope, motion = { motion })
    }

    // Clamp designed blur so Artefact's multipliers (e.g. Frosted 2.4x, Crystal 0.3x) feel exact
    val designedBlurDp = (blurRadius * 0.55f).coerceIn(4f, 18f)

    Box(
        modifier = modifier
            .then(if (jiggle) pressHighlight.gestureModifier else Modifier)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                shadow = null,
                effects = {
                    axioGlassEffects(
                        style = glass,
                        blurPx = designedBlurDp.dp.toPx(),
                        refractionHeightPx = lensHeightDp.toPx(),
                        refractionAmountPx = lensAmountDp.toPx()
                    )
                },
                highlight = { axioGlassHighlight(glass) },
                layerBlock = if (jiggle) {
                    { liquidPressTransform(pressHighlight, motion) }
                } else null,
                onDrawSurface = {
                    drawRect(washColor.axioGlassTint(glass))
                    drawRect(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = (0.09f * glass.highlight).coerceAtMost(0.22f)),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.12f)
                            )
                        )
                    )
                }
            )
            .then(if (jiggle) pressHighlight.modifier else Modifier)
            .clip(shape),
        content = content
    )
}
