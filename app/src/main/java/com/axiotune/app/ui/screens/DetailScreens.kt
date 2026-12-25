package com.axiotune.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axiotune.app.model.Track
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioImage
import com.axiotune.app.ui.components.FrostedGlassBox
import com.axiotune.app.ui.components.TrackRow
import com.axiotune.app.ui.components.rememberArtworkPalette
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
 * Editorial full-bleed Artist / Album / Playlist page:
 * - Artists: edge-to-edge full-bleed hero portrait fading cleanly into pure obsidian `#000`,
 *   oversized tight-tracked display title resting over the gradient scrim, sleek glass controls.
 * - Albums/Playlists: atmospheric blurred artwork wash behind a crisp large floating cover sleeve.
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
    val artPal = rememberArtworkPalette(heroArt)
    BackHandler(onBack = onBack)

    Box(modifier = Modifier.fillMaxSize().background(AxioColors.Bg)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 170.dp)
        ) {
            item(key = "hero") {
                if (isArtist) {
                    ArtistEditorialHero(
                        title = detail.title,
                        subtitle = detail.subtitle,
                        heroArt = heroArt,
                        tint = artPal.darkSurface,
                        trackCount = detail.tracks.size,
                        loading = detail.loading,
                        onBack = onBack,
                        onPlay = { onPlayAll(detail.tracks, false) },
                        onShuffle = { onPlayAll(detail.tracks, true) }
                    )
                } else {
                    AlbumPlaylistHero(
                        kind = detail.kind,
                        title = detail.title,
                        subtitle = detail.subtitle,
                        heroArt = heroArt,
                        tint = artPal.darkSurface,
                        trackCount = detail.tracks.size,
                        loading = detail.loading,
                        onBack = onBack,
                        onPlay = { onPlayAll(detail.tracks, false) },
                        onShuffle = { onPlayAll(detail.tracks, true) }
                    )
                }
            }

            if (!detail.loading && detail.tracks.isNotEmpty()) {
                item(key = "sec_hdr") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (isArtist) "Popular Songs" else "Tracks",
                            color = AxioColors.TextPrimary,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${detail.tracks.size}",
                            color = AxioColors.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }

            when {
                detail.loading -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 56.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AxioColors.Accent, strokeWidth = 2.5.dp)
                    }
                }
                detail.tracks.isEmpty() -> item(key = "empty") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 56.dp), contentAlignment = Alignment.Center) {
                        Text("No songs found here yet.", color = AxioColors.TextSecondary, fontSize = 14.sp)
                    }
                }
                else -> itemsIndexed(detail.tracks, key = { i, t -> "det_${i}_${t.id}" }) { idx, track ->
                    TrackRow(
                        track = track,
                        isOffline = track.id in downloadedIds,
                        artworkKey = "det_${track.id}",
                        rank = if (isArtist || detail.kind == "ALBUM") idx + 1 else null,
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

        // Fixed floating Liquid Glass Back button pinned neatly under status bar
        FrostedGlassBox(
            shape = CircleShape,
            blurRadius = 14f,
            overlayColor = Color(0x8814141B),
            tintAlphaWhenBlurred = 0.48f,
            lensHeightDp = 12.dp,
            lensAmountDp = 16.dp,
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = 16.dp, top = 10.dp)
                .size(40.dp)
                .springClickable(pressedScale = 0.88f, onClick = onBack)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(AxioIcons.Back, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun ArtistEditorialHero(
    title: String,
    subtitle: String,
    heroArt: String,
    tint: Color,
    trackCount: Int,
    loading: Boolean,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(410.dp)
            .staggerEnter(0)
    ) {
        if (heroArt.isNotBlank()) {
            AxioImage(
                url = heroArt,
                contentDescription = title,
                showFallbackIcon = false,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(Modifier.fillMaxSize().background(tint))
        }
        // Top subtle vignette for back button legibility
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.56f), Color.Transparent)
                    )
                )
        )
        // Editorial lower dominant-tinted obsidian fade
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.42f to tint.copy(alpha = 0.16f),
                        0.74f to tint.copy(alpha = 0.72f),
                        1.0f to AxioColors.Bg
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
                    .border(0.6.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "ARTIST",
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                color = Color.White,
                fontSize = 38.sp,
                lineHeight = 42.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-1.1).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val meta = when {
                trackCount > 0 -> "$trackCount popular tracks"
                subtitle.isNotBlank() -> subtitle
                loading -> "Loading catalog…"
                else -> ""
            }
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(meta, color = Color.White.copy(alpha = 0.72f), fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(16.dp))
            HeroActionButtons(enabled = trackCount > 0, onPlay = onPlay, onShuffle = onShuffle)
        }
    }
}

@Composable
private fun AlbumPlaylistHero(
    kind: String,
    title: String,
    subtitle: String,
    heroArt: String,
    tint: Color,
    trackCount: Int,
    loading: Boolean,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth().staggerEnter(0)) {
        if (heroArt.isNotBlank()) {
            AxioImage(
                url = heroArt,
                contentDescription = null,
                alpha = 0.24f,
                showFallbackIcon = false,
                modifier = Modifier.fillMaxWidth().height(420.dp)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp)
                .background(
                    Brush.verticalGradient(
                        0.0f to tint.copy(alpha = 0.56f),
                        0.58f to tint.copy(alpha = 0.72f),
                        1.0f to AxioColors.Bg
                    )
                )
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 60.dp, start = 20.dp, end = 20.dp, bottom = 18.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(216.dp)
                    .shadow(24.dp, RoundedCornerShape(18.dp), ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(RoundedCornerShape(18.dp))
                    .background(AxioColors.SurfaceHigh)
            ) {
                AxioImage(
                    url = heroArt,
                    contentDescription = title,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = if (kind == "ALBUM") "ALBUM" else "PLAYLIST",
                color = AxioColors.Accent,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = title,
                color = Color.White,
                fontSize = 26.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val meta = when {
                subtitle.isNotBlank() && trackCount > 0 -> "$subtitle • $trackCount songs"
                trackCount > 0 -> "$trackCount songs"
                subtitle.isNotBlank() -> subtitle
                loading -> "Loading…"
                else -> ""
            }
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(meta, color = Color.White.copy(alpha = 0.68f), fontSize = 13.5.sp)
            }
            Spacer(Modifier.height(18.dp))
            HeroActionButtons(enabled = trackCount > 0, onPlay = onPlay, onShuffle = onShuffle)
        }
    }
}

@Composable
private fun HeroActionButtons(
    enabled: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .clip(CircleShape)
                .background(AxioColors.Accent)
                .springClickable(enabled = enabled, pressedScale = 0.94f, onClick = onPlay)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(AxioIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Text("Play", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
        FrostedGlassBox(
            shape = CircleShape,
            blurRadius = 16f,
            overlayColor = Color(0x881A1A22),
            tintAlphaWhenBlurred = 0.50f,
            lensHeightDp = 12.dp,
            lensAmountDp = 18.dp,
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .springClickable(enabled = enabled, pressedScale = 0.94f, onClick = onShuffle)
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
}
