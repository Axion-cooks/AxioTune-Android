package com.axiotune.app.ui.screens

import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.axiotune.app.model.Track
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.FrostedGlassBox
import com.axiotune.app.ui.components.TrackRow
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.components.staggerEnter
import com.axiotune.app.ui.theme.AxioColors

data class DetailPageState(
    val kind: String, // "ARTIST" | "PLAYLIST" | "ALBUM"
    val title: String,
    val subtitle: String = "",
    val coverUrl: String = "",
    val tracks: List<Track> = emptyList(),
    val loading: Boolean = true
)

/**
 * Full-bleed animated Artist / Playlist / Album detail page with hero artwork,
 * Play / Shuffle pills, track count, and staggered track rows.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CollectionDetailScreen(
    detail: DetailPageState,
    downloadedIds: Set<String>,
    onBack: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onPlayAll: (List<Track>, Boolean) -> Unit,
    onMore: (Track) -> Unit
) {
    val isArtist = detail.kind == "ARTIST"
    val heroArt = detail.coverUrl.ifBlank { detail.tracks.firstOrNull()?.coverUrl.orEmpty() }

    Box(modifier = Modifier.fillMaxSize().background(AxioColors.Bg)) {
        // Soft blurred backdrop tint from hero artwork
        if (heroArt.isNotBlank()) {
            AsyncImage(
                model = heroArt,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.28f,
                modifier = Modifier.fillMaxWidth().height(360.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.35f),
                                AxioColors.Bg.copy(alpha = 0.85f),
                                AxioColors.Bg
                            )
                        )
                    )
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 166.dp)
        ) {
            item(key = "hero") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .staggerEnter(0)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FrostedGlassBox(
                            shape = CircleShape,
                            blurRadius = 20f,
                            overlayColor = Color(0x881A1A22),
                            tintAlphaWhenBlurred = 0.56f,
                            modifier = Modifier
                                .size(38.dp)
                                .springClickable(pressedScale = 0.88f, onClick = onBack)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Icon(AxioIcons.Back, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = when (detail.kind) {
                                "ARTIST" -> "ARTIST"
                                "ALBUM" -> "ALBUM"
                                else -> "PLAYLIST"
                            },
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                        Spacer(Modifier.weight(1f))
                        Spacer(Modifier.size(38.dp))
                    }

                    Spacer(Modifier.height(18.dp))

                    Box(
                        modifier = Modifier
                            .size(if (isArtist) 172.dp else 196.dp)
                            .clip(if (isArtist) CircleShape else RoundedCornerShape(18.dp))
                            .background(AxioColors.SurfaceHigh)
                    ) {
                        if (heroArt.isNotBlank()) {
                            AsyncImage(
                                model = heroArt,
                                contentDescription = detail.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Text(
                        text = detail.title,
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaText = when {
                        detail.subtitle.isNotBlank() && detail.tracks.isNotEmpty() -> "${detail.subtitle} • ${detail.tracks.size} songs"
                        detail.tracks.isNotEmpty() -> "${detail.tracks.size} songs"
                        detail.subtitle.isNotBlank() -> detail.subtitle
                        detail.loading -> "Loading…"
                        else -> ""
                    }
                    if (metaText.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = metaText,
                            color = AxioColors.TextSecondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(AxioColors.Accent)
                                .springClickable(enabled = detail.tracks.isNotEmpty(), pressedScale = 0.94f) {
                                    onPlayAll(detail.tracks, false)
                                }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(AxioIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Text("Play", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        FrostedGlassBox(
                            shape = RoundedCornerShape(14.dp),
                            blurRadius = 22f,
                            overlayColor = Color(0x9924242C),
                            tintAlphaWhenBlurred = 0.62f,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .springClickable(enabled = detail.tracks.isNotEmpty(), pressedScale = 0.94f) {
                                    onPlayAll(detail.tracks, true)
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.align(Alignment.Center)
                            ) {
                                Icon(AxioIcons.Shuffle, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Text("Shuffle", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                }
            }

            when {
                detail.loading -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AxioColors.Accent, strokeWidth = 2.5.dp)
                    }
                }
                detail.tracks.isEmpty() -> item(key = "empty") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                        Text("No songs found here yet.", color = AxioColors.TextSecondary, fontSize = 14.sp)
                    }
                }
                else -> itemsIndexed(detail.tracks, key = { i, t -> "det_${i}_${t.id}" }) { idx, track ->
                    TrackRow(
                        track = track,
                        isOffline = track.id in downloadedIds,
                        artworkKey = "det_${track.id}",
                        rank = if (detail.kind == "ALBUM") idx + 1 else null,
                        onClick = { onPlayTrack(track, detail.tracks) },
                        onMore = { onMore(track) },
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .animateItem(fadeInSpec = tween(220))
                            .staggerEnter(idx, key = "det_${track.id}")
                    )
                }
            }
        }
    }
}
