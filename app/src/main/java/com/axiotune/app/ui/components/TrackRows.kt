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
    modifier: Modifier = Modifier
) {
    val flight = LocalArtworkFlight.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .springClickable(pressedScale = 0.985f) {
                    if (artworkKey != null && flight != null) {
                        flight.rememberOrigin(artworkKey, track.coverUrl)
                    }
                    onClick()
                }
                .padding(vertical = 8.dp)
        ) {
            val artMod = Modifier
                .size(50.dp)
                .let {
                    if (artworkKey != null) it.artworkFlightSlot(artworkKey, 8f, track.coverUrl) else it
                }
                .clip(RoundedCornerShape(8.dp))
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
                    fontSize = 15.5.sp,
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
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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
            HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(start = 62.dp))
        }
    }
}

@Composable
fun TrackSquareCard(
    track: Track,
    onClick: () -> Unit,
    artworkKey: String? = null,
    modifier: Modifier = Modifier
) {
    val flight = LocalArtworkFlight.current
    Column(
        modifier = modifier
            .width(162.dp)
            .springClickable(pressedScale = 0.945f) {
                if (artworkKey != null && flight != null) {
                    flight.rememberOrigin(artworkKey, track.coverUrl)
                }
                onClick()
            },
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val boxMod = Modifier
            .size(162.dp)
            .let {
                if (artworkKey != null) it.artworkFlightSlot(artworkKey, 12f, track.coverUrl) else it
            }
            .clip(RoundedCornerShape(12.dp))
            .background(AxioColors.SurfaceHigh)
        Box(modifier = boxMod) {
            AsyncImage(
                model = track.coverUrl,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = track.title,
            color = Color.White,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artist,
            color = AxioColors.TextSecondary,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
