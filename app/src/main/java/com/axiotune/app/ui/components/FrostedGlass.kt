package com.axiotune.app.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import eightbitlab.com.blurview.BlurView
import eightbitlab.com.blurview.RenderEffectBlur
import eightbitlab.com.blurview.RenderScriptBlur

/**
 * Reusable Dimezis/BlurView frosted glass surface for Jetpack Compose:
 * - Uses native GPU `RenderEffectBlur` on Android 12+ (API 31+) and `RenderScriptBlur` on API 24-30
 * - Safely skips self-recursive ComposeView draw when no separate non-ancestor blur target exists
 * - Pairs real blur with subtle translucent tint + top-lit specular glass hairline border.
 */
@Composable
fun FrostedGlassBox(
    shape: Shape,
    modifier: Modifier = Modifier,
    blurRadius: Float = 22f,
    overlayColor: Color = Color(0x9E1C1C1F),
    borderWidth: Dp = 0.6.dp,
    borderTopAlpha: Float = 0.24f,
    borderBottomAlpha: Float = 0.08f,
    content: @Composable BoxScope.() -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val activity = context.findActivity()
    val windowBg = activity?.window?.decorView?.background
    // Only bind BlurView to a sibling/non-ancestor ViewGroup to avoid re-entrant ComposeView draw.
    val blurTarget: ViewGroup? = activity?.window?.decorView
        ?.findViewById<ViewGroup>(android.R.id.content)
        ?.takeIf { root ->
            var p = hostView.parent
            while (p != null) {
                if (p === root) return@takeIf false
                p = p.parent
            }
            true
        }

    Box(
        modifier = modifier
            .clip(shape)
            .background(overlayColor)
    ) {
        if (blurTarget != null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    BlurView(ctx).apply {
                        runCatching {
                            @Suppress("DEPRECATION")
                            val algo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                RenderEffectBlur()
                            } else {
                                RenderScriptBlur(ctx)
                            }
                            setupWith(blurTarget, algo)
                                .setFrameClearDrawable(windowBg)
                                .setBlurRadius(blurRadius.coerceIn(1f, 25f))
                            setOverlayColor(overlayColor.toArgb())
                        }
                    }
                }
            )
        } else {
            // Crisp translucent frosted-glass sheen (safe zero-recursion fallback inside single ComposeView)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.11f),
                                overlayColor,
                                Color.Black.copy(alpha = 0.22f)
                            )
                        )
                    )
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
