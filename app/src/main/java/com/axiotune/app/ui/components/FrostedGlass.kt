package com.axiotune.app.ui.components

import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import eightbitlab.com.blurview.BlurView
import eightbitlab.com.blurview.RenderEffectBlur
import eightbitlab.com.blurview.RenderScriptBlur

/**
 * Provides the sibling content [ViewGroup] that [FrostedGlassBox] blurs in real time
 * using Dimezis/BlurView without self-recursion.
 */
val LocalBlurTarget = compositionLocalOf<ViewGroup?> { null }

/**
 * Real GPU-accelerated Dimezis/BlurView frosted glass surface for Jetpack Compose:
 * - Uses Android 12+ `RenderEffectBlur` or `RenderScriptBlur` (API 24-30) against [LocalBlurTarget]
 * - Pairs real live blur with a subtle translucent tint and top-lit specular glass hairline rim.
 */
@Composable
fun FrostedGlassBox(
    shape: Shape,
    modifier: Modifier = Modifier,
    blurRadius: Float = 24f,
    overlayColor: Color = Color(0x661C1C22),
    borderWidth: Dp = 0.6.dp,
    borderTopAlpha: Float = 0.28f,
    borderBottomAlpha: Float = 0.09f,
    content: @Composable BoxScope.() -> Unit
) {
    val blurTarget = LocalBlurTarget.current

    Box(modifier = modifier.clip(shape)) {
        if (blurTarget != null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    BlurView(ctx).apply {
                        @Suppress("DEPRECATION")
                        val algo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            RenderEffectBlur()
                        } else {
                            RenderScriptBlur(ctx)
                        }
                        setupWith(blurTarget, algo)
                            .setFrameClearDrawable(ColorDrawable(android.graphics.Color.BLACK))
                            .setBlurRadius(blurRadius.coerceIn(1f, 25f))
                        setOverlayColor(overlayColor.toArgb())
                    }
                }
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(overlayColor)
            )
        }

        // Top-lit specular glass rim
        Box(
            modifier = Modifier
                .fillMaxSize()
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
