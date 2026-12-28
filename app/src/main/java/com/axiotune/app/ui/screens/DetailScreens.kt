package com.axiotune.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axiotune.app.model.ArtistItem
import com.axiotune.app.model.ArtistPageData
import com.axiotune.app.model.HomeShelfItem
import com.axiotune.app.model.Track
import com.axiotune.app.ui.components.AxioGlassDialog
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioImage
import com.axiotune.app.ui.components.TrackRow
import com.axiotune.app.ui.components.edgeSwipeBack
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
    val loading: Boolean = true,
    val artistData: ArtistPageData? = null,
    val allSongsExpanded: Boolean = false,
    val allSongsLoading: Boolean = false,
    val playlistId: String = "",
    val isLocalPlaylist: Boolean = false,
    val pageId: Long = 0L
)

/**
 * Full Editorial Artist / Album / Playlist screen:
 * - Artists: full-bleed banner, monthly audience & subscribers, Play/Shuffle/Radio/Follow bar,
 *   Top Songs (with inline "See all" playlist expansion), Albums, Singles & EPs, Videos,
 *   Playlists, Featured on, Related Artists ("Fans might also like"), and expandable About bio.
 * - Albums/Playlists: atmospheric artwork wash behind a large floating cover sleeve.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CollectionDetailScreen(
    detail: DetailPageState,
    downloadedIds: Set<String>,
    currentTrackId: String? = null,
    isPlaying: Boolean = false,
    isArtistFollowed: Boolean = false,
    onBack: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onPlayAll: (List<Track>, Boolean) -> Unit,
    onMore: (Track) -> Unit,
    onFollowArtist: (ArtistItem) -> Unit = {},
    onStartRadio: (Track) -> Unit = {},
    onLoadAllArtistSongs: () -> Unit = {},
    onShelfItemClick: (HomeShelfItem) -> Unit = {},
    onOpenArtist: (ArtistItem) -> Unit = {},
    onDownloadAll: (List<Track>) -> Unit = {},
    onRenamePlaylist: (String, String) -> Unit = { _, _ -> },
    onDeletePlaylist: (String) -> Unit = {},
    onRemovePlaylistTrack: (String, String) -> Unit = { _, _ -> }
) {
    val isArtist = detail.kind == "ARTIST"
    val art = detail.artistData
    val heroArt = (if (isArtist) art?.bannerUrl.orEmpty() else "")
        .ifBlank { detail.coverUrl }
        .ifBlank { detail.tracks.firstOrNull()?.coverUrl.orEmpty() }
    val artPal = rememberArtworkPalette(heroArt)
    val listState = rememberLazyListState()
    var bioExpanded by remember(detail.title, isArtist) { mutableStateOf(false) }
    var renameOpen by remember { mutableStateOf(false) }
    var renameText by remember(detail.title) { mutableStateOf(detail.title) }
    var deleteConfirmOpen by remember { mutableStateOf(false) }

    val topBarAlpha by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else ((listState.firstVisibleItemScrollOffset - 180f) / 220f).coerceIn(0f, 1f)
        }
    }

    BackHandler(onBack = onBack)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AxioColors.Bg)
            .edgeSwipeBack(enabled = !renameOpen && !deleteConfirmOpen, onBack = onBack)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 172.dp)
        ) {
            item(key = "hero") {
                if (isArtist) {
                    ArtistEditorialHero(
                        title = art?.name?.ifBlank { detail.title } ?: detail.title,
                        monthlyAudience = art?.monthlyAudience.orEmpty(),
                        subscribers = art?.subscribers.orEmpty(),
                        heroArt = heroArt,
                        tint = artPal.darkSurface,
                        trackCount = detail.tracks.size,
                        loading = detail.loading,
                        isFollowed = isArtistFollowed,
                        scrollOffsetProvider = {
                            if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 700f
                        },
                        onPlay = { onPlayAll(detail.tracks, false) },
                        onShuffle = { onPlayAll(detail.tracks, true) },
                        onRadio = { detail.tracks.firstOrNull()?.let(onStartRadio) },
                        onFollow = {
                            val name = art?.name?.ifBlank { detail.title } ?: detail.title
                            onFollowArtist(
                                ArtistItem(
                                    name = name,
                                    avatarUrl = heroArt,
                                    browseId = art?.browseId.orEmpty()
                                )
                            )
                        }
                    )
                } else {
                    AlbumPlaylistHero(
                        kind = detail.kind,
                        title = detail.title,
                        subtitle = detail.subtitle,
                        heroArt = heroArt,
                        tint = artPal.darkSurface,
                        trackCount = detail.tracks.size,
                        downloadedCount = detail.tracks.count { it.id in downloadedIds },
                        loading = detail.loading,
                        canManagePlaylist = detail.kind == "PLAYLIST" && detail.playlistId.isNotBlank() && detail.isLocalPlaylist,
                        scrollOffsetProvider = {
                            if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 700f
                        },
                        onDownloadAll = { onDownloadAll(detail.tracks) },
                        onRename = { renameText = detail.title; renameOpen = true },
                        onDelete = { deleteConfirmOpen = true },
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
                            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp)
                    ) {
                        Text(
                            text = if (isArtist) "Top songs" else "Tracks",
                            color = AxioColors.TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.35).sp,
                            modifier = Modifier.weight(1f)
                        )
                        val canExpand = isArtist && !detail.allSongsExpanded && !art?.allSongsBrowseId.isNullOrBlank()
                        if (detail.allSongsLoading) {
                            CircularProgressIndicator(color = AxioColors.Accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else if (canExpand) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .springClickable(pressedScale = 0.92f, onClick = onLoadAllArtistSongs)
                                    .padding(horizontal = 4.dp, vertical = 4.dp)
                            ) {
                                Text("See all", color = AxioColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        } else {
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
            }

            when {
                detail.loading -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 56.dp), contentAlignment = Alignment.Center) {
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
                        isCurrent = track.id == currentTrackId,
                        isPlaying = isPlaying,
                        artworkKey = "det_${track.id}",
                        rank = if (isArtist || detail.kind == "ALBUM") idx + 1 else null,
                        onClick = { onPlayTrack(track, detail.tracks) },
                        onMore = { onMore(track) },
                        onRemove = if (detail.isLocalPlaylist && detail.playlistId.isNotBlank()) {
                            { onRemovePlaylistTrack(detail.playlistId, track.id) }
                        } else null,
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .animateItem(fadeInSpec = tween(220))
                            .staggerEnter(idx.coerceAtMost(8), key = "det_${track.id}")
                    )
                }
            }

            // Full Artist discography, videos, playlists & related artists
            if (isArtist && !detail.loading && art != null) {
                if (art.albums.isNotEmpty()) {
                    item(key = "art_albums") {
                        ArtistShelfHeader("Albums")
                        ArtistSquareCarousel(art.albums, onShelfItemClick)
                    }
                }
                if (art.singles.isNotEmpty()) {
                    item(key = "art_singles") {
                        ArtistShelfHeader("Singles & EPs")
                        ArtistSquareCarousel(art.singles, onShelfItemClick)
                    }
                }
                if (art.videos.isNotEmpty()) {
                    item(key = "art_videos") {
                        ArtistShelfHeader("Videos")
                        ArtistVideoCarousel(art.videos, onShelfItemClick)
                    }
                }
                if (art.playlists.isNotEmpty()) {
                    item(key = "art_playlists") {
                        ArtistShelfHeader("Playlists")
                        ArtistSquareCarousel(art.playlists, onShelfItemClick)
                    }
                }
                if (art.featuredOn.isNotEmpty()) {
                    item(key = "art_featured") {
                        ArtistShelfHeader("Featured on")
                        ArtistSquareCarousel(art.featuredOn, onShelfItemClick)
                    }
                }
                if (art.relatedArtists.isNotEmpty()) {
                    item(key = "art_related") {
                        ArtistShelfHeader("Fans might also like")
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp)
                        ) {
                            itemsIndexed(art.relatedArtists, key = { i, a -> "rel_${i}_${a.name}" }) { _, rel ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(114.dp)
                                        .springClickable(pressedScale = 0.94f) { onOpenArtist(rel) }
                                ) {
                                    AxioImage(
                                        url = rel.avatarUrl,
                                        contentDescription = rel.name,
                                        shape = CircleShape,
                                        modifier = Modifier.size(114.dp)
                                    )
                                    Spacer(Modifier.height(7.dp))
                                    Text(
                                        text = rel.name,
                                        color = AxioColors.TextPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
                if (art.description.isNotBlank()) {
                    item(key = "art_about") {
                        ArtistShelfHeader("About")
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(AxioColors.Surface)
                                .border(0.6.dp, AxioColors.Hairline, RoundedCornerShape(16.dp))
                                .clickable { bioExpanded = !bioExpanded }
                                .padding(16.dp)
                        ) {
                            if (art.monthlyAudience.isNotBlank() || art.subscribers.isNotBlank()) {
                                val stats = listOf(art.monthlyAudience, art.subscribers).filter { it.isNotBlank() }.joinToString(" • ")
                                Text(
                                    text = stats,
                                    color = AxioColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                            }
                            Text(
                                text = art.description,
                                color = AxioColors.TextSecondary,
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                maxLines = if (bioExpanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (bioExpanded) "Show less" else "Read more",
                                color = AxioColors.Accent,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Collapsing translucent top bar fading in smoothly when scrolled past the hero banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(AxioColors.Bg.copy(alpha = topBarAlpha * 0.90f))
                .statusBarsPadding()
                .height(58.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .align(Alignment.BottomCenter)
                    .graphicsLayer { alpha = topBarAlpha }
                    .background(AxioColors.HairlineStrong)
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0xA614141B))
                    .border(
                        width = 0.7.dp,
                        brush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.08f))),
                        shape = CircleShape
                    )
                    .springClickable(pressedScale = 0.88f, onClick = onBack)
            ) {
                Icon(AxioIcons.Back, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Text(
                text = art?.name?.ifBlank { detail.title } ?: detail.title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 72.dp)
                    .graphicsLayer {
                        alpha = topBarAlpha
                        translationY = (1f - topBarAlpha) * 12f
                    }
            )
        }
        if (renameOpen) {
            AxioGlassDialog(
                title = "Rename playlist",
                onDismissRequest = { renameOpen = false },
                confirmLabel = "Save",
                confirmEnabled = renameText.trim().isNotEmpty(),
                onConfirm = {
                    val trimmed = renameText.trim()
                    if (trimmed.isNotEmpty()) onRenamePlaylist(detail.playlistId, trimmed)
                    renameOpen = false
                }
            ) {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    placeholder = { Text("Playlist name", color = AxioColors.TextSecondary) },
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AxioColors.Accent,
                        unfocusedBorderColor = AxioColors.HairlineStrong,
                        focusedTextColor = AxioColors.TextPrimary,
                        unfocusedTextColor = AxioColors.TextPrimary,
                        cursorColor = AxioColors.Accent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (deleteConfirmOpen) {
            AxioGlassDialog(
                title = "Delete playlist?",
                onDismissRequest = { deleteConfirmOpen = false },
                confirmLabel = "Delete",
                confirmDestructive = true,
                onConfirm = {
                    deleteConfirmOpen = false
                    onDeletePlaylist(detail.playlistId)
                }
            ) {
                Text(
                    text = "Remove \"${detail.title}\" from your library?",
                    color = AxioColors.TextSecondary,
                    fontSize = 14.5.sp
                )
            }
        }
    }
}

@Composable
private fun ArtistShelfHeader(title: String) {
    Text(
        text = title,
        color = AxioColors.TextPrimary,
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.35).sp,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 12.dp)
    )
}

@Composable
private fun ArtistSquareCarousel(items: List<HomeShelfItem>, onClick: (HomeShelfItem) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 20.dp)
    ) {
        itemsIndexed(items, key = { i, it -> "asq_${i}_${it.id}" }) { _, item ->
            Column(
                modifier = Modifier
                    .width(148.dp)
                    .springClickable(pressedScale = 0.95f) { onClick(item) }
            ) {
                AxioImage(
                    url = item.coverUrl,
                    contentDescription = item.title,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(148.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.title,
                    color = AxioColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        color = AxioColors.TextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistVideoCarousel(items: List<HomeShelfItem>, onClick: (HomeShelfItem) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 20.dp)
    ) {
        itemsIndexed(items, key = { i, it -> "avid_${i}_${it.id}" }) { _, item ->
            Column(
                modifier = Modifier
                    .width(214.dp)
                    .springClickable(pressedScale = 0.96f) { onClick(item) }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AxioColors.SurfaceHigh)
                ) {
                    AxioImage(
                        url = item.coverUrl,
                        contentDescription = item.title,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.64f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                    ) {
                        Icon(AxioIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.title,
                    color = AxioColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        color = AxioColors.TextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistEditorialHero(
    title: String,
    monthlyAudience: String,
    subscribers: String,
    heroArt: String,
    tint: Color,
    trackCount: Int,
    loading: Boolean,
    isFollowed: Boolean,
    scrollOffsetProvider: () -> Float = { 0f },
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onRadio: () -> Unit,
    onFollow: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(424.dp)
            .staggerEnter(0)
    ) {
        if (heroArt.isNotBlank()) {
            AxioImage(
                url = heroArt,
                contentDescription = title,
                showFallbackIcon = false,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val sOff = scrollOffsetProvider().coerceAtLeast(0f)
                        translationY = sOff * 0.34f
                        val sc = 1f + (sOff / 1400f).coerceIn(0f, 0.14f)
                        scaleX = sc
                        scaleY = sc
                        alpha = (1f - sOff / 920f).coerceIn(0.32f, 1f)
                    }
            )
        } else {
            Box(Modifier.fillMaxSize().background(tint))
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.56f), Color.Transparent)))
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.40f to tint.copy(alpha = 0.16f),
                        0.72f to tint.copy(alpha = 0.74f),
                        1.0f to AxioColors.Bg
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                val followBg by animateColorAsState(
                    if (isFollowed) Color.White.copy(alpha = 0.94f) else Color.White.copy(alpha = 0.12f),
                    tween(200),
                    label = "folBg"
                )
                val followFg by animateColorAsState(
                    if (isFollowed) Color.Black else Color.White,
                    tween(200),
                    label = "folFg"
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(followBg)
                        .border(0.6.dp, if (isFollowed) Color.Transparent else Color.White.copy(alpha = 0.28f), CircleShape)
                        .springClickable(pressedScale = 0.90f, onClick = onFollow)
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isFollowed) "Following" else "Follow",
                        color = followFg,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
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
                monthlyAudience.isNotBlank() && subscribers.isNotBlank() -> "$monthlyAudience • $subscribers"
                monthlyAudience.isNotBlank() -> monthlyAudience
                subscribers.isNotBlank() -> subscribers
                trackCount > 0 -> "$trackCount popular tracks"
                loading -> "Loading artist profile…"
                else -> ""
            }
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(meta, color = Color.White.copy(alpha = 0.78f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(16.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                        .springClickable(enabled = trackCount > 0, pressedScale = 0.94f, onClick = onPlay)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(AxioIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text("Play", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(CircleShape)
                        .background(Color(0x991A1A22))
                        .border(
                            width = 0.7.dp,
                            brush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.08f))),
                            shape = CircleShape
                        )
                        .springClickable(enabled = trackCount > 0, pressedScale = 0.94f, onClick = onShuffle)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(AxioIcons.Shuffle, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text("Shuffle", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color(0x991A1A22))
                        .border(
                            width = 0.7.dp,
                            brush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.08f))),
                            shape = CircleShape
                        )
                        .springClickable(enabled = trackCount > 0, pressedScale = 0.90f, onClick = onRadio)
                ) {
                    Icon(AxioIcons.Queue, contentDescription = "Start radio", tint = Color.White, modifier = Modifier.size(19.dp))
                }
            }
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
    downloadedCount: Int = 0,
    loading: Boolean,
    canManagePlaylist: Boolean = false,
    scrollOffsetProvider: () -> Float = { 0f },
    onDownloadAll: () -> Unit = {},
    onRename: () -> Unit = {},
    onDelete: () -> Unit = {},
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
                    .graphicsLayer {
                        val sOff = scrollOffsetProvider().coerceAtLeast(0f)
                        translationY = sOff * 0.24f
                        val sc = (1f - sOff / 1600f).coerceIn(0.84f, 1f)
                        scaleX = sc
                        scaleY = sc
                        alpha = (1f - sOff / 760f).coerceIn(0.35f, 1f)
                    }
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
                        .springClickable(enabled = trackCount > 0, pressedScale = 0.94f, onClick = onPlay)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(AxioIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text("Play", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(CircleShape)
                        .background(Color(0x991A1A22))
                        .border(
                            width = 0.7.dp,
                            brush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.08f))),
                            shape = CircleShape
                        )
                        .springClickable(enabled = trackCount > 0, pressedScale = 0.94f, onClick = onShuffle)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(AxioIcons.Shuffle, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text("Shuffle", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (trackCount > 0 || canManagePlaylist) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (trackCount > 0) {
                        val allSaved = downloadedCount >= trackCount
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (allSaved) AxioColors.Success.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.09f))
                                .border(
                                    0.6.dp,
                                    if (allSaved) AxioColors.Success.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.16f),
                                    CircleShape
                                )
                                .springClickable(enabled = !allSaved, pressedScale = 0.92f, onClick = onDownloadAll)
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    if (allSaved) AxioIcons.OfflineCheck else AxioIcons.Download,
                                    contentDescription = null,
                                    tint = if (allSaved) Color(0xFF5CE07E) else Color.White.copy(alpha = 0.92f),
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = when {
                                        allSaved -> "Saved offline"
                                        downloadedCount > 0 -> "Download (${trackCount - downloadedCount} left)"
                                        else -> "Download All"
                                    },
                                    color = if (allSaved) Color(0xFF5CE07E) else Color.White.copy(alpha = 0.92f),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                    if (canManagePlaylist) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.09f))
                                .border(0.6.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                                .springClickable(pressedScale = 0.92f, onClick = onRename)
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text("Rename", color = Color.White.copy(alpha = 0.9f), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(AxioColors.Accent.copy(alpha = 0.14f))
                                .border(0.6.dp, AxioColors.Accent.copy(alpha = 0.35f), CircleShape)
                                .springClickable(pressedScale = 0.92f, onClick = onDelete)
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text("Delete", color = Color(0xFFFF6B7D), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}
