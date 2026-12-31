package com.axiotune.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axiotune.app.model.Track
import com.axiotune.app.ui.theme.AxioColors
import com.axiotune.app.ui.theme.AxioRadii

@Composable
fun TrackRow(
    track: Track,
    onClick: () -> Unit,
    onMore: (() -> Unit)? = null,
    isOffline: Boolean = track.isOffline,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    showDivider: Boolean = false,
    artworkKey: String? = null,
    rank: Int? = null,
    trailingText: String? = null,
    downloadProgress: Float? = null,
    onRemove: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val artShape = RoundedCornerShape(AxioRadii.Small)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .springClickable(pressedScale = 0.985f, onClick = onClick)
        ) {
            if (rank != null) {
                Text(
                    text = "$rank",
                    color = if (isCurrent) AxioColors.Accent else AxioColors.TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    modifier = Modifier.width(26.dp)
                )
            }
            Box(modifier = Modifier.size(46.dp)) {
                AxioImage(
                    url = track.coverUrl,
                    contentDescription = track.title,
                    shape = artShape,
                    modifier = Modifier.fillMaxSize()
                )
                if (isCurrent) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(artShape)
                            .background(Color.Black.copy(alpha = 0.56f))
                    ) {
                        MiniNowPlayingBars(isPlaying = isPlaying)
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = if (isCurrent) AxioColors.Accent else AxioColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (isOffline) {
                        Icon(
                            imageVector = AxioIcons.OfflineCheck,
                            contentDescription = "Downloaded offline",
                            tint = AxioColors.Success.copy(alpha = 0.88f),
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Text(
                        text = track.artist,
                        color = AxioColors.TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (downloadProgress != null) {
                CircularProgressIndicator(
                    progress = { downloadProgress.coerceIn(0.05f, 1f) },
                    color = AxioColors.Accent,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    strokeWidth = 2.dp,
                    modifier = Modifier.padding(end = 8.dp).size(18.dp)
                )
            } else if (!trailingText.isNullOrBlank()) {
                Text(
                    text = trailingText,
                    color = AxioColors.TextSecondary,
                    fontSize = 13.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
            if (onRemove != null) {
                IconButton(onClick = onRemove, modifier = Modifier.size(34.dp)) {
                    Text("×", color = AxioColors.TextSecondary, fontSize = 19.sp)
                }
            }
            if (onMore != null) {
                IconButton(onClick = onMore) {
                    Icon(
                        imageVector = AxioIcons.More,
                        contentDescription = "More",
                        tint = AxioColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        if (showDivider) {
            HorizontalDivider(
                color = AxioColors.Hairline,
                thickness = 0.5.dp,
                modifier = Modifier.padding(start = if (rank != null) 84.dp else 58.dp)
            )
        }
    }
}

@Composable
private fun MiniNowPlayingBars(isPlaying: Boolean) {
    val reduce = LocalMotionConfig.current.reduceMotion
    val animate = isPlaying && !reduce
    val inf = rememberInfiniteTransition(label = "npBars")
    val b1 = if (animate) {
        inf.animateFloat(0.28f, 1.0f, infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b1").value
    } else 0.55f
    val b2 = if (animate) {
        inf.animateFloat(1.0f, 0.30f, infiniteRepeatable(tween(340, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b2").value
    } else 0.85f
    val b3 = if (animate) {
        inf.animateFloat(0.40f, 0.92f, infiniteRepeatable(tween(480, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b3").value
    } else 0.42f

    Row(
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.height(15.dp)
    ) {
        listOf(b1, b2, b3).forEach { h ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(15.dp)
                    .graphicsLayer {
                        scaleY = h.coerceIn(0.15f, 1f)
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                    }
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(AxioColors.Accent)
            )
        }
    }
}

@Composable
fun TrackSquareCard(
    track: Track,
    onClick: () -> Unit,
    artworkKey: String? = null,
    fillWidth: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .let { if (fillWidth) it.fillMaxWidth() else it.width(140.dp) }
            .springClickable(pressedScale = 0.95f, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        AxioImage(
            url = track.coverUrl,
            contentDescription = track.title,
            shape = RoundedCornerShape(AxioRadii.Medium),
            modifier = if (fillWidth) Modifier.fillMaxWidth().height(140.dp) else Modifier.size(140.dp)
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = track.title,
            color = AxioColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artist,
            color = AxioColors.TextSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
