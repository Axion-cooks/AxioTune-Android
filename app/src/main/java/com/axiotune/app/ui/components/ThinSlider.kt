package com.axiotune.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * BitChord-style knobless ThinSlider — thickens smoothly while scrubbing,
 * with optional floating live timestamp preview pill above the drag position.
 */
@Composable
fun ThinSlider(
    value: Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    restHeight: Dp = 5.dp,
    activeHeight: Dp = 9.dp,
    activeColor: Color = Color.White.copy(alpha = 0.94f),
    trackColor: Color = Color.White.copy(alpha = 0.24f),
    previewLabel: ((Float) -> String)? = null
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    var widthPx by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(value) }
    val latestOnSeek by rememberUpdatedState(onSeek)
    val barHeight by animateDpAsState(
        targetValue = if (dragging) activeHeight else restHeight,
        animationSpec = tween(150),
        label = "sliderHeight"
    )
    val shown = (if (dragging) dragFraction else value).coerceIn(0f, 1f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(26.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1).toFloat() }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    latestOnSeek(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        dragFraction = (offset.x / widthPx).coerceIn(0f, 1f)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onDragEnd = {
                        dragging = false
                        latestOnSeek(dragFraction)
                    },
                    onDragCancel = { dragging = false },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                    }
                )
            }
    ) {
        if (previewLabel != null) {
            val bubbleW = with(density) { 54.dp.toPx() }
            val bubbleX = (shown * widthPx - bubbleW / 2f).coerceIn(0f, (widthPx - bubbleW).coerceAtLeast(0f))
            val bubbleY = with(density) { (-32).dp.roundToPx() }
            AnimatedVisibility(
                visible = dragging,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(140)),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset(bubbleX.roundToInt(), bubbleY) }
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xE614141A))
                        .border(0.6.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = previewLabel(shown),
                        color = Color(0xFFF6F2EA),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        maxLines = 1
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .clip(CircleShape)
                .background(trackColor)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = shown.coerceIn(0f, 1f)
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    }
                    .clip(CircleShape)
                    .background(activeColor)
            )
        }
    }
}
