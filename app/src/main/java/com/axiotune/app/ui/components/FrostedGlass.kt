package com.axiotune.app.ui.components

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.axiotune.app.model.AppSettings
import com.axiotune.app.model.GlassPreset
import com.axiotune.app.model.MotionPreset
import com.axiotune.app.ui.theme.AxioColors
import com.axiotune.app.ui.theme.AxioRadii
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
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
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
    val isFrostedStyle: Boolean get() = !isSimple && refractionAmount <= 0.05f && blur >= 0.9f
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

/** Optical glass effect stack on `com.kyant.backdrop`. Blur runs first so Blur.kt avoids +2x radius offscreen buffer padding. */
fun BackdropEffectScope.axioGlassEffects(
    style: GlassConfig,
    blurPx: Float,
    refractionHeightPx: Float,
    refractionAmountPx: Float,
    depthEffect: Boolean = false
) {
    blur(blurPx * style.blur)
    if (style.saturation == 1.5f && style.brightness == 0f) vibrancy()
    else colorControls(brightness = style.brightness, saturation = style.saturation)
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

/** Optical highlight rim tuned separately for diffuse Frosted vs specular Liquid glass. */
fun axioGlassHighlight(style: GlassConfig, base: Highlight? = null): Highlight? {
    if (style.highlight <= 0f) return null
    if (base != null) return base.copy(alpha = style.highlight.coerceIn(0f, 1f))
    return if (style.isFrostedStyle) {
        Highlight(
            width = 0.75.dp,
            blurRadius = 0.85.dp,
            alpha = (style.highlight * 0.72f).coerceIn(0f, 1f),
            style = HighlightStyle.Ambient(intensity = 0.34f)
        )
    } else {
        Highlight(
            width = (0.55f * style.highlight.coerceIn(0.6f, 1.35f)).dp,
            blurRadius = 0.25.dp,
            alpha = style.highlight.coerceIn(0f, 1f),
            style = HighlightStyle.Default(
                color = Color.White.copy(alpha = 0.56f),
                angle = 45f,
                falloff = 1.6f
            )
        )
    }
}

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
    minTintAlpha: Float = 0f,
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

    if (glass.isSimple || backdrop == emptyBackdrop()) {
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

    // Clamp designed blur so Frosted stays creamy (~14-22dp) without inflating offscreen buffers
    val designedBlurDp = (blurRadius * 0.55f).coerceIn(4f, 16f)

    Box(
        modifier = modifier
            .then(if (jiggle) pressHighlight.gestureModifier else Modifier)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                shadow = null,
                innerShadow = {
                    if (glass.isFrostedStyle || glass.refractionAmount <= 0.05f) null
                    else InnerShadow(
                        radius = 10.dp,
                        offset = DpOffset(0.dp, 4.dp),
                        color = Color.Black.copy(alpha = 0.14f),
                        alpha = (glass.refractionAmount.coerceIn(0f, 1.2f) * 0.82f).coerceIn(0f, 1f)
                    )
                },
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
                    val tintedWash = washColor.axioGlassTint(glass)
                    val finalWash = if (minTintAlpha > 0f && tintedWash.alpha < minTintAlpha) {
                        tintedWash.copy(alpha = minTintAlpha)
                    } else tintedWash
                    drawRect(finalWash)
                    if (glass.isFrostedStyle) {
                        val scatterAlpha = (0.045f + 0.03f * glass.blur.coerceIn(0f, 2f)).coerceAtMost(0.11f)
                        drawRect(Color.White.copy(alpha = scatterAlpha))
                        drawRect(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = (0.06f * glass.highlight).coerceAtMost(0.12f)),
                                    Color.Transparent
                                )
                            )
                        )
                    } else {
                        drawRect(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = (0.08f * glass.highlight).coerceAtMost(0.16f)),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = (0.06f * glass.tint.coerceIn(0f, 1.2f)))
                                )
                            )
                        )
                    }
                }
            )
            .then(if (jiggle) pressHighlight.modifier else Modifier),
        content = content
    )
}

/**
 * Shared dark frosted-glass dialog shell replacing stock Material AlertDialogs
 * so every modal prompt matches AxioTune's glass aesthetic and radius tokens.
 */
@Composable
fun AxioGlassDialog(
    title: String,
    onDismissRequest: () -> Unit,
    dismissable: Boolean = true,
    confirmLabel: String? = null,
    confirmEnabled: Boolean = true,
    confirmDestructive: Boolean = false,
    onConfirm: (() -> Unit)? = null,
    dismissLabel: String = "Cancel",
    extraActionLabel: String? = null,
    onExtraAction: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = { if (dismissable) onDismissRequest() },
        properties = DialogProperties(
            dismissOnBackPress = dismissable,
            dismissOnClickOutside = dismissable
        )
    ) {
        val shape = RoundedCornerShape(AxioRadii.Dialog)
        val reduce = LocalMotionConfig.current.reduceMotion
        val enterAnim = remember { Animatable(if (reduce) 1f else 0f) }
        LaunchedEffect(Unit) {
            if (!reduce) {
                enterAnim.animateTo(1f, tween(220, easing = AxioMotion.CollapseEase))
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val p = enterAnim.value
                    alpha = p
                    val sc = 0.92f + 0.08f * p
                    scaleX = sc
                    scaleY = sc
                    translationY = (1f - p) * 14.dp.toPx()
                }
                .shadow(28.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xF51A1A23), Color(0xF5111117))
                    )
                )
                .border(
                    width = 0.75.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.08f))
                    ),
                    shape = shape
                )
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = title,
                    color = AxioColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp
                )
                Spacer(Modifier.height(14.dp))
                content()
                if (confirmLabel != null || dismissable || extraActionLabel != null) {
                    Spacer(Modifier.height(18.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (extraActionLabel != null && onExtraAction != null) {
                            AxioDialogButton(
                                label = extraActionLabel,
                                primary = false,
                                onClick = onExtraAction,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (dismissable) {
                            AxioDialogButton(
                                label = dismissLabel,
                                primary = false,
                                onClick = onDismissRequest,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (confirmLabel != null && onConfirm != null) {
                            AxioDialogButton(
                                label = confirmLabel,
                                primary = true,
                                enabled = confirmEnabled,
                                destructive = confirmDestructive,
                                onClick = onConfirm,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AxioDialogButton(
    label: String,
    primary: Boolean,
    enabled: Boolean = true,
    destructive: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = when {
        !primary -> Color.White.copy(alpha = 0.10f)
        !enabled -> AxioColors.Accent.copy(alpha = 0.35f)
        destructive -> Color(0xFFD92B3A)
        else -> AxioColors.Accent
    }
    val fg = when {
        !enabled -> Color.White.copy(alpha = 0.55f)
        primary -> Color.White
        else -> Color.White.copy(alpha = 0.88f)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(AxioRadii.Medium))
            .background(bg)
            .then(
                if (!primary) Modifier.border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(AxioRadii.Medium))
                else Modifier
            )
            .springClickable(enabled = enabled, pressedScale = 0.96f, onClick = onClick)
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
