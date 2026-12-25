package com.axiotune.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.axiotune.app.model.ArtistItem
import com.axiotune.app.model.LocalPlaylist
import com.axiotune.app.model.MoodTile
import com.axiotune.app.model.MusicMix
import com.axiotune.app.model.SeeAllKind
import com.axiotune.app.model.SeeAllRequest
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.TrackRow
import com.axiotune.app.ui.components.TrackSquareCard
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.components.staggerEnter
import com.axiotune.app.ui.theme.AxioColors
import com.axiotune.app.ui.theme.formatBytes
import com.axiotune.app.ui.theme.formatTime

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    state: PlayerUiState,
    moods: List<MoodTile>,
    onPlay: (Track) -> Unit,
    onPlayMix: (MusicMix) -> Unit,
    onOpenArtist: (ArtistItem) -> Unit = {},
    onMore: (Track) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onSeeAll: (SeeAllRequest) -> Unit,
    onMoodClick: (MoodTile) -> Unit,
    onRefresh: () -> Unit,
    onCheckUpdates: () -> Unit = {}
) {
    val fallbackArtists = remember(state.quickPicks) {
        state.quickPicks.map { ArtistItem(it.artist, it.coverUrl) }.distinctBy { it.name.lowercase() }.take(8)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 18.dp, bottom = 166.dp, start = 20.dp, end = 20.dp)
    ) {
        // Exact Clean Home header: "Home" + 36dp profile circle (avatar + green dot when signed in)
        item(key = "hdr") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().staggerEnter(0)
            ) {
                Text(
                    text = "Home",
                    color = Color.White,
                    fontSize = 24.sp,
                    lineHeight = 29.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    modifier = Modifier.weight(1f)
                )
                if (state.availableUpdate != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF34C759).copy(alpha = 0.22f))
                            .border(0.6.dp, Color(0xFF34C759).copy(alpha = 0.65f), CircleShape)
                            .springClickable(pressedScale = 0.90f, onClick = onCheckUpdates)
                            .padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = "Update v${state.availableUpdate.versionName}",
                            color = Color(0xFF5CE07E),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1C1C1E))
                        .springClickable(pressedScale = 0.88f, onClick = onRefresh)
                ) {
                    Icon(AxioIcons.Refresh, contentDescription = "Refresh feed", tint = Color.White.copy(alpha = 0.86f), modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.size(36.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF2C2C2E))
                            .springClickable(pressedScale = 0.88f, onClick = onOpenSettings)
                    ) {
                        if (state.isLoggedIn && state.accountProfile.avatarUrl.isNotBlank()) {
                            AsyncImage(
                                model = state.accountProfile.avatarUrl,
                                contentDescription = "Account",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(AxioIcons.User, contentDescription = "Account and settings", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                    if (state.isLoggedIn) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .align(Alignment.BottomEnd)
                                .clip(CircleShape)
                                .background(Color(0xFF34C759))
                                .border(1.5.dp, AxioColors.Bg, CircleShape)
                        )
                    }
                }
            }
            // Exact search pill below Home title
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .staggerEnter(0)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1C1C1E))
                    .springClickable(pressedScale = 0.985f, onClick = onOpenSearch)
                    .padding(horizontal = 12.dp)
            ) {
                Icon(AxioIcons.Search, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Songs, artists, albums", color = AxioColors.TextSecondary, fontSize = 14.5.sp)
            }
        }

        if (state.quickPicks.isEmpty()) {
            item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(vertical = 64.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(color = AxioColors.Accent, strokeWidth = 2.5.dp)
                        Text(
                            "Loading your picks…",
                            color = AxioColors.TextSecondary,
                            fontSize = 14.sp,
                            modifier = Modifier.clickable(onClick = onRefresh)
                        )
                    }
                }
            }
        } else {
            // 0. Picked for You (ON TOP — HTML prototype `.shelf.picks` 4:5 portrait cards!)
            val picked = state.pickedForNow.ifEmpty { state.quickPicks.drop(2) }
            if (picked.isNotEmpty()) {
                item(key = "pf_top") {
                    Column(modifier = Modifier.staggerEnter(0)) {
                        SectionHeader("Picked for You", topPad = 22) {
                            onSeeAll(SeeAllRequest("Picked for You", SeeAllKind.PICKED_FOR_NOW))
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(end = 12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            itemsIndexed(picked.take(16), key = { _, t -> "pf_${t.id}" }) { _, track ->
                                Column(
                                    modifier = Modifier
                                        .width(214.dp)
                                        .springClickable(pressedScale = 0.96f) { onPlay(track) }
                                ) {
                                    AsyncImage(
                                        model = track.coverUrl,
                                        contentDescription = track.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .width(214.dp)
                                            .height(266.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(AxioColors.SurfaceHigh)
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(track.title, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(track.artist, color = AxioColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }

            // 1. Play Again / Recently Played (from YouTube Music account history + device history)
            if (state.history.isNotEmpty()) {
                item(key = "play_again") {
                    Column(modifier = Modifier.staggerEnter(1)) {
                        SectionHeader("Recently Played", topPad = 26) {
                            onSeeAll(SeeAllRequest("Play Again", SeeAllKind.PLAY_AGAIN))
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(end = 12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            itemsIndexed(state.history.take(20), key = { i, t -> "pa_${i}_${t.id}" }) { _, track ->
                                TrackSquareCard(
                                    track = track,
                                    artworkKey = "home_pa_${track.id}",
                                    onClick = { onPlay(track) }
                                )
                            }
                        }
                    }
                }
            }

            // 2. Song Mixes (ACTUAL playable songs stacked in horizontal 4-row columns — NOT artist mix cards!)
            item(key = "song_mixes") {
                Column(modifier = Modifier.staggerEnter(2)) {
                    SectionHeader("Song Mixes", topPad = 26) {
                        onSeeAll(SeeAllRequest("Song Mixes", SeeAllKind.QUICK_PICKS))
                    }
                    val songPool = remember(state.quickPicks, state.pickedForNow, state.topHits) {
                        (state.quickPicks + state.pickedForNow.drop(4) + state.topHits)
                            .distinctBy { it.id }
                            .take(20)
                    }
                    val songColumns = remember(songPool) { songPool.chunked(4) }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(end = 12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(songColumns, key = { colIdx, _ -> "smcol_$colIdx" }) { _, columnSongs ->
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.width(292.dp)
                            ) {
                                columnSongs.forEach { track ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(54.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF121216))
                                            .springClickable(pressedScale = 0.97f) { onPlay(track) }
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                    ) {
                                        AsyncImage(
                                            model = track.coverUrl,
                                            contentDescription = track.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(46.dp)
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(AxioColors.SurfaceHigh)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = track.title,
                                                color = Color.White,
                                                fontSize = 13.sp,
                                                lineHeight = 16.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = track.artist,
                                                color = AxioColors.TextSecondary,
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .clickable { onMore(track) }
                                        ) {
                                            Icon(
                                                AxioIcons.More,
                                                contentDescription = "More",
                                                tint = Color.White.copy(alpha = 0.65f),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2b. Mix For You (curated personalized mixes)
            if (state.mixes.isNotEmpty()) {
                item(key = "mix_sec") {
                    Column(modifier = Modifier.staggerEnter(2)) {
                        SectionHeader("Mix for You", topPad = 34) {
                            onSeeAll(SeeAllRequest("Mix for You", SeeAllKind.MIXES))
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(end = 12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            itemsIndexed(state.mixes, key = { _, m -> m.id }) { _, mix ->
                                Column(
                                    modifier = Modifier
                                        .width(136.dp)
                                        .springClickable(pressedScale = 0.95f) { onPlayMix(mix) }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(136.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(Color(mix.gradientTop), Color(mix.gradientBottom))
                                                )
                                            )
                                    ) {
                                        if (mix.coverUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = mix.coverUrl,
                                                contentDescription = mix.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                                                    )
                                                )
                                        )
                                        Column(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(10.dp)
                                        ) {
                                            Text(mix.title, color = Color.White, fontSize = 12.sp, lineHeight = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            Text(mix.subtitle, color = Color.White.copy(alpha = 0.74f), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Followed & Favorite Artists (140dp circular avatars + See all)
            val artistList = state.artists.ifEmpty { fallbackArtists }
            if (artistList.isNotEmpty()) {
                item(key = "art") {
                    Column(modifier = Modifier.staggerEnter(2)) {
                        SectionHeader("Followed & Favorite Artists", topPad = 34) {
                            onSeeAll(SeeAllRequest("Followed & Favorite Artists", SeeAllKind.ARTISTS))
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(artistList.take(8), key = { i, a -> "ar_${i}_${a.name}" }) { _, ar ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(104.dp)
                                        .springClickable(pressedScale = 0.94f) {
                                            onOpenArtist(ar)
                                        }
                                ) {
                                    AsyncImage(
                                        model = ar.avatarUrl,
                                        contentDescription = ar.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(104.dp).clip(CircleShape).background(AxioColors.SurfaceHigh)
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(ar.name, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                }
            }

            // 4. Mood Radio (2x2 tiles, 68dp height, 12dp radius + See all)
            item(key = "moods") {
                Column(modifier = Modifier.staggerEnter(3)) {
                    SectionHeader("Mood Radio", topPad = 34) {
                        onSeeAll(SeeAllRequest("Mood Radio", SeeAllKind.MOODS))
                    }
                    val moodRows = moods.take(4).chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        moodRows.forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                pair.forEach { mood ->
                                    val c = Color(mood.colorHex)
                                    Box(
                                        contentAlignment = Alignment.BottomStart,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(56.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                Brush.radialGradient(
                                                    colors = listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
                                                    center = Offset(380f, 30f),
                                                    radius = 120f
                                                )
                                            )
                                            .background(c.copy(alpha = 0.90f))
                                            .springClickable(pressedScale = 0.95f) { onMoodClick(mood) }
                                            .padding(start = 12.dp, bottom = 9.dp, end = 12.dp)
                                    ) {
                                        Text(mood.name, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // 5. New releases (horizontal 136dp cards + See all)
            val releases = state.newReleases.ifEmpty { state.quickPicks.reversed() }
            item(key = "new_rel") {
                Column(modifier = Modifier.staggerEnter(5)) {
                    SectionHeader("New releases", topPad = 34) {
                        onSeeAll(SeeAllRequest("New releases", SeeAllKind.NEW_RELEASES))
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(releases.take(16), key = { _, t -> "nr_${t.id}" }) { _, track ->
                            TrackSquareCard(
                                track = track,
                                artworkKey = "home_nr_${track.id}",
                                onClick = { onPlay(track) }
                            )
                        }
                    }
                }
            }

            // 8. Late Night & Chill (horizontal 164dp cards)
            if (state.lateNightTracks.isNotEmpty()) {
                item(key = "late_night") {
                    Column(modifier = Modifier.staggerEnter(6)) {
                        SectionHeader("Late Night & Chill", topPad = 34) {
                            onSeeAll(SeeAllRequest("Late Night & Chill", SeeAllKind.LATE_NIGHT))
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(state.lateNightTracks.take(16), key = { _, t -> "ln_${t.id}" }) { _, track ->
                                TrackSquareCard(
                                    track = track,
                                    artworkKey = "home_ln_${track.id}",
                                    onClick = { onPlay(track) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, topPad: Int = 26, onSeeAll: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(top = topPad.dp, bottom = 10.dp)
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 16.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.25).sp,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "See all",
            color = AxioColors.Accent,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.springClickable(pressedScale = 0.90f, onClick = onSeeAll).padding(start = 10.dp, top = 4.dp, bottom = 4.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExploreScreen(
    state: PlayerUiState,
    moods: List<MoodTile>,
    onMoodClick: (MoodTile) -> Unit,
    onPlay: (Track) -> Unit,
    onMore: (Track) -> Unit
) {
    val genres = listOf(
        "Pop" to 0xFFB5452F, "Hip-Hop" to 0xFF2E4A6B,
        "Electronic" to 0xFF5B6B4E, "Rock" to 0xFF6A3D6B,
        "Jazz" to 0xFF1F4A4A, "Indie" to 0xFF9C2F43,
        "Classical" to 0xFFB5452F, "Ambient" to 0xFF2E4A6B
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 18.dp, bottom = 166.dp, start = 20.dp, end = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "exp_hdr") {
            Text("Explore", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, modifier = Modifier.staggerEnter(0))
        }
        item(key = "g_hd") {
            Text("Browse by genre", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp).staggerEnter(1))
        }
        item(key = "g_grid") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.staggerEnter(1)) {
                genres.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        pair.forEach { (name, hex) ->
                            val c = Color(hex)
                            Box(
                                contentAlignment = Alignment.BottomStart,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(84.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c)
                                    .springClickable(pressedScale = 0.95f) {
                                        onMoodClick(moods.firstOrNull { it.name.equals(name, true) } ?: MoodTile(name, "$name top hits", hex))
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Text(name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
        item(key = "t_hd") {
            Text("Trending", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 2.dp))
        }
        itemsIndexed(state.exploreTracks, key = { _, t -> "e_${t.id}" }) { idx, track ->
            TrackRow(
                track = track,
                isOffline = state.downloads.any { it.track.id == track.id },
                artworkKey = "explore_${track.id}",
                onClick = { onPlay(track) },
                onMore = { onMore(track) },
                modifier = Modifier.animateItem().staggerEnter(idx, key = "e_${track.id}")
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    state: PlayerUiState,
    onPlay: (Track) -> Unit,
    onOpenPlaylist: (LocalPlaylist) -> Unit = {},
    onOpenArtist: (ArtistItem) -> Unit = {},
    onMore: (Track) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onImportHint: () -> Unit,
    onSyncLibrary: () -> Unit = {},
    onOpenLogin: () -> Unit = {}
) {
    var activeFilter by remember { mutableStateOf("All") }
    var newPlaylistOpen by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("") }
    BackHandler(enabled = activeFilter != "All" && !newPlaylistOpen) { activeFilter = "All" }
    val totalBytes = remember(state.downloads) { state.downloads.sumOf { it.sizeBytes } }
    val filters = listOf("All", "Playlists", "Liked Songs", "Downloads", "Artists")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 18.dp, start = 20.dp, end = 20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().staggerEnter(0)) {
            Text("Library", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, modifier = Modifier.weight(1f))
            if (state.isLoggedIn) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1C1C1E))
                        .springClickable(enabled = !state.librarySyncing, pressedScale = 0.90f, onClick = onSyncLibrary)
                        .padding(horizontal = 12.dp)
                ) {
                    if (state.librarySyncing) {
                        CircularProgressIndicator(color = AxioColors.Accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(AxioIcons.Refresh, contentDescription = "Sync library", tint = Color.White, modifier = Modifier.size(14.dp))
                            Text("Sync", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(34.dp)
                        .clip(CircleShape)
                        .background(AxioColors.Accent)
                        .springClickable(pressedScale = 0.90f, onClick = onOpenLogin)
                        .padding(horizontal = 14.dp)
                ) {
                    Text("Sign in", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.staggerEnter(1)) {
            itemsIndexed(filters, key = { _, f -> f }) { _, lbl ->
                val active = activeFilter == lbl
                val bg by animateColorAsState(if (active) Color.White else Color(0xFF1C1C1E), tween(190), label = "libPillBg")
                val fg by animateColorAsState(if (active) Color.Black else Color.White, tween(190), label = "libPillFg")
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(17.dp))
                        .background(bg)
                        .springClickable(pressedScale = 0.92f) { activeFilter = lbl }
                        .padding(horizontal = 15.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(lbl, color = fg, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        AnimatedContent(
            targetState = activeFilter,
            transitionSpec = { fadeIn(tween(200, easing = AxioMotion.EaseOut)).togetherWith(fadeOut(tween(130))) },
            label = "libContent",
            modifier = Modifier.weight(1f)
        ) { filter ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 166.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (filter == "All" || filter == "Playlists") {
                    item(key = "qc_row") {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                            LibraryQuickCard(AxioIcons.HeartOutline, "Liked Songs", { activeFilter = "Liked Songs" }, Modifier.weight(1f))
                            LibraryQuickCard(AxioIcons.Plus, "New Playlist", { newPlaylistOpen = true }, Modifier.weight(1f))
                            LibraryQuickCard(AxioIcons.Download, "Import Playlist", onImportHint, Modifier.weight(1f))
                        }
                    }
                }
                when (filter) {
                    "Downloads" -> {
                        if (state.downloads.isNotEmpty()) {
                            item { Text("Stored offline • ${formatBytes(totalBytes)}", color = AxioColors.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp)) }
                            itemsIndexed(state.downloads, key = { _, r -> "d_${r.track.id}" }) { idx, rec ->
                                TrackRow(rec.track, isOffline = true, artworkKey = "lib_d_${rec.track.id}", onClick = { onPlay(rec.track) }, onMore = { onMore(rec.track) }, modifier = Modifier.animateItem().staggerEnter(idx, key = rec.track.id))
                            }
                        } else item { EmptyHint("No offline downloads yet", "Tap ••• on any song to save it offline.") }
                    }
                    "Liked Songs" -> {
                        if (state.likes.isEmpty()) item { EmptyHint("No liked songs", "Tap the heart inside the player to save favorites.") }
                        else itemsIndexed(state.likes, key = { _, t -> "l_${t.id}" }) { idx, t ->
                            TrackRow(t, isOffline = state.downloads.any { it.track.id == t.id }, artworkKey = "lib_l_${t.id}", onClick = { onPlay(t) }, onMore = { onMore(t) }, modifier = Modifier.animateItem().staggerEnter(idx, key = t.id))
                        }
                    }
                    "Artists" -> {
                        val list = state.artists.ifEmpty {
                            (state.likes + state.history).map { ArtistItem(it.artist, it.coverUrl) }.distinctBy { it.name.lowercase() }
                        }
                        if (list.isEmpty()) item { EmptyHint("No artists yet", "Play a few songs to build your library.") }
                        else itemsIndexed(list, key = { i, a -> "la_${i}_${a.name}" }) { _, ar ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().height(64.dp).springClickable(pressedScale = 0.98f) {
                                    onOpenArtist(ar)
                                }
                            ) {
                                AsyncImage(ar.avatarUrl, ar.name, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(CircleShape).background(AxioColors.SurfaceHigh))
                                Spacer(Modifier.width(12.dp))
                                Text(ar.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    else -> {
                        item(key = "pl_hd") {
                            Text("Playlists", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
                        }
                        item(key = "liked_pl") {
                            PlaylistRow("Liked Songs", "${state.likes.size} songs", Color(0xFF9C2F43)) { activeFilter = "Liked Songs" }
                        }
                        item(key = "dl_pl") {
                            PlaylistRow("Offline Downloads", "${state.downloads.size} songs • ${formatBytes(totalBytes)}", Color(0xFF1F4A4A)) { activeFilter = "Downloads" }
                        }
                        itemsIndexed(state.playlists, key = { _, p -> p.id }) { _, pl ->
                            val sub = when {
                                pl.subtitle.isNotBlank() -> pl.subtitle
                                pl.isRemote -> "YouTube Music Playlist"
                                else -> "${pl.trackIds.size} songs"
                            }
                            PlaylistRow(pl.name, sub, Color(0xFF2E4A6B), coverUrl = pl.coverUrl) { onOpenPlaylist(pl) }
                        }
                    }
                }
            }
        }
    }

    if (newPlaylistOpen) {
        AlertDialog(
            onDismissRequest = { newPlaylistOpen = false; playlistName = "" },
            containerColor = AxioColors.SurfaceHigh,
            title = { Text("New Playlist", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = playlistName,
                    onValueChange = { playlistName = it },
                    placeholder = { Text("Playlist name", color = AxioColors.TextSecondary) },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onCreatePlaylist(playlistName)
                    playlistName = ""
                    newPlaylistOpen = false
                }) { Text("Create", color = AxioColors.Accent, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { newPlaylistOpen = false; playlistName = "" }) {
                    Text("Cancel", color = AxioColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun LibraryQuickCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .height(108.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF1C1C1E))
            .springClickable(pressedScale = 0.94f, onClick = onClick)
            .padding(12.dp)
    ) {
        Icon(icon, contentDescription = label, tint = AxioColors.Accent, modifier = Modifier.size(26.dp))
        Text(label, color = Color.White, fontSize = 14.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun PlaylistRow(title: String, subtitle: String, color: Color, coverUrl: String = "", onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().height(68.dp).springClickable(pressedScale = 0.985f, onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(8.dp)).background(color)
        ) {
            if (coverUrl.isNotBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(AxioIcons.Library, contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = AxioColors.TextSecondary, fontSize = 13.5.sp)
        }
        Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(18.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(
    state: PlayerUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    onPlay: (Track) -> Unit,
    onMore: (Track) -> Unit
) {
    BackHandler(enabled = query.isNotEmpty()) { onQueryChange("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 18.dp, start = 20.dp, end = 20.dp)
    ) {
        Text("Search", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, modifier = Modifier.staggerEnter(0))
        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .staggerEnter(1)
                .height(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF1C1C1E))
                .padding(horizontal = 12.dp)
        ) {
            Icon(AxioIcons.Search, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Songs, artists, albums", color = AxioColors.TextSecondary, fontSize = 16.sp)
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                    cursorBrush = SolidColor(AxioColors.Accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(28.dp)) {
                    Text("×", color = AxioColors.TextSecondary, fontSize = 20.sp)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        AnimatedContent(
            targetState = Triple(state.isSearching, query.isBlank(), state.searchResults.size),
            transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(130))) },
            label = "searchState",
            modifier = Modifier.weight(1f)
        ) { (loading, isEmptyQuery, _) ->
            when {
                loading -> Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AxioColors.Accent, strokeWidth = 2.5.dp)
                }
                isEmptyQuery -> {
                    LazyColumn(contentPadding = PaddingValues(bottom = 166.dp), modifier = Modifier.fillMaxSize()) {
                        if (state.history.isNotEmpty()) {
                            item { Text("Recent", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp)) }
                            itemsIndexed(state.history.take(8), key = { _, t -> "sr_${t.id}" }) { idx, tr ->
                                TrackRow(tr, isOffline = state.downloads.any { it.track.id == tr.id }, artworkKey = "srec_${tr.id}", onClick = { onPlay(tr) }, onMore = { onMore(tr) }, modifier = Modifier.animateItem().staggerEnter(idx, key = tr.id))
                            }
                        } else {
                            item { EmptyHint("Search AxioTune", "Find songs, artists, and albums directly from YouTube Music.") }
                        }
                    }
                }
                state.searchResults.isEmpty() -> {
                    Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                        Text("No results", color = AxioColors.TextSecondary, fontSize = 15.sp)
                    }
                }
                else -> {
                    LazyColumn(contentPadding = PaddingValues(bottom = 166.dp), modifier = Modifier.fillMaxSize()) {
                        item { Text("Songs", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp)) }
                        itemsIndexed(state.searchResults, key = { _, t -> "s_${t.id}" }) { idx, track ->
                            TrackRow(
                                track = track,
                                isOffline = state.downloads.any { it.track.id == track.id },
                                artworkKey = "search_${track.id}",
                                trailingText = if (track.durationMs > 0L) formatTime(track.durationMs) else null,
                                onClick = { onPlay(track) },
                                onMore = { onMore(track) },
                                modifier = Modifier.animateItem().staggerEnter(idx, key = "s_${track.id}")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyHint(title: String, subtitle: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(vertical = 56.dp).staggerEnter(0)
    ) {
        Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, color = AxioColors.TextSecondary, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}
