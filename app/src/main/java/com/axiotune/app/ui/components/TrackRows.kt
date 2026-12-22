package com.axiotune.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.axiotune.app.model.Track
import com.axiotune.app.ui.theme.AxioColors

@Composable
fun TrackRow(
    track: Track,
    onClick: () -> Unit,
    onMore: (() -> Unit)? = null,
    isOffline: Boolean = track.isOffline,
    showDivider: Boolean = true,
    artworkKey: String? = null,
    rank: Int? = null,
    trailingText: String? = null,
    modifier: Modifier = Modifier
) {
    val flight = LocalArtworkFlight.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .springClickable(pressedScale = 0.985f) {
                    if (artworkKey != null && flight != null) {
                        flight.rememberOrigin(artworkKey, track.coverUrl)
                    }
                    onClick()
                }
        ) {
            if (rank != null) {
                Text(
                    text = "$rank",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(28.dp)
                )
            }
            val artMod = Modifier
                .size(48.dp)
                .let {
                    if (artworkKey != null) it.artworkFlightSlot(artworkKey, 6f, track.coverUrl) else it
                }
                .clip(RoundedCornerShape(6.dp))
                .background(AxioColors.SurfaceHigh)
            AsyncImage(
                model = track.coverUrl,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = artMod
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isOffline) {
                        Text(
                            text = "OFFLINE • ",
                            color = AxioColors.Accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = track.artist,
                        color = AxioColors.TextSecondary,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (!trailingText.isNullOrBlank()) {
                Text(
                    text = trailingText,
                    color = AxioColors.TextSecondary,
                    fontSize = 13.5.sp,
                    modifier = Modifier.padding(end = 4.dp)
                )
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
                modifier = Modifier.padding(start = if (rank != null) 88.dp else 60.dp)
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
    val flight = LocalArtworkFlight.current
    Column(
        modifier = modifier
            .let { if (fillWidth) it.fillMaxWidth() else it.width(164.dp) }
            .springClickable(pressedScale = 0.95f) {
                if (artworkKey != null && flight != null) {
                    flight.rememberOrigin(artworkKey, track.coverUrl)
                }
                onClick()
            },
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        val boxMod = Modifier
            .let { if (fillWidth) it.fillMaxWidth().height(164.dp) else it.size(164.dp) }
            .let {
                if (artworkKey != null) it.artworkFlightSlot(artworkKey, 10f, track.coverUrl) else it
            }
            .clip(RoundedCornerShape(10.dp))
            .background(AxioColors.SurfaceHigh)
        Box(modifier = boxMod) {
            AsyncImage(
                model = track.coverUrl,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = track.title,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artist,
            color = AxioColors.TextSecondary,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
