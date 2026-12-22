package com.axiotune.app.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axiotune.app.model.MoodTile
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    state: PlayerUiState,
    onPlay: (Track) -> Unit,
    onMore: (Track) -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 18.dp, bottom = 156.dp, start = 20.dp, end = 20.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        item(key = "hdr") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().staggerEnter(0)
            ) {
                Text(
                    text = "Home",
                    color = Color.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(AxioColors.SurfaceHigh)
                        .springClickable(pressedScale = 0.88f, onClick = onOpenSettings)
                ) {
                    Icon(AxioIcons.User, contentDescription = "Profile & Settings", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }

        if (state.quickPicks.isEmpty()) {
            item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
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
            item(key = "qp_section") {
                Column(modifier = Modifier.staggerEnter(1)) {
                    Text("Quick Picks", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp)
                    Spacer(Modifier.height(12.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(end = 12.dp)
                    ) {
                        itemsIndexed(state.quickPicks, key = { _, t -> t.id }) { idx, track ->
                            TrackSquareCard(
                                track = track,
                                artworkKey = "home_qp_${track.id}",
                                onClick = { onPlay(track) },
                                modifier = Modifier.animateItem().staggerEnter(idx, key = track.id)
                            )
                        }
                    }
                }
            }
        }

        val picked = state.pickedForNow.ifEmpty { state.quickPicks.drop(6) }
        if (picked.isNotEmpty()) {
            item(key = "picked_hdr") {
                Text(
                    "Picked for Now",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    modifier = Modifier.staggerEnter(2)
                )
            }
            itemsIndexed(picked.take(10), key = { _, t -> "p_${t.id}" }) { idx, track ->
                val isOff = state.downloads.any { it.track.id == track.id }
                TrackRow(
                    track = track,
                    isOffline = isOff,
                    artworkKey = "home_pick_${track.id}",
                    onClick = { onPlay(track) },
                    onMore = { onMore(track) },
                    modifier = Modifier.animateItem().staggerEnter(idx + 1, key = "p_${track.id}")
                )
            }
        }

        if (state.history.isNotEmpty()) {
            item(key = "hist_section") {
                Column(modifier = Modifier.staggerEnter(3)) {
                    Text("Recently Played", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp)
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(state.history.take(12), key = { _, t -> "h_${t.id}" }) { idx, track ->
                            TrackSquareCard(
                                track = track,
                                artworkKey = "home_hist_${track.id}",
                                onClick = { onPlay(track) },
                                modifier = Modifier.animateItem().staggerEnter(idx, key = "h_${track.id}")
                            )
                        }
                    }
                }
            }
        }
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
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 18.dp, bottom = 156.dp, start = 20.dp, end = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(key = "exp_hdr") {
            Text(
                "Explore",
                color = Color.White,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                modifier = Modifier.staggerEnter(0)
            )
        }
        item(key = "moods") {
            Column(modifier = Modifier.staggerEnter(1)) {
                Text("Moods & Genres", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                val rows = moods.chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEachIndexed { rIdx, pair ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth().staggerEnter(rIdx + 1)
                        ) {
                            pair.forEach { mood ->
                                val c = Color(mood.colorHex)
                                Box(
                                    contentAlignment = Alignment.BottomStart,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(74.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Brush.linearGradient(listOf(c.copy(alpha = 0.95f), c.copy(alpha = 0.55f))))
                                        .springClickable(pressedScale = 0.94f) { onMoodClick(mood) }
                                        .padding(horizontal = 14.dp, vertical = 12.dp)
                                ) {
                                    Text(mood.name, color = Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        item(key = "trend_hdr") {
            Text("Trending", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.staggerEnter(2))
        }
        itemsIndexed(state.exploreTracks, key = { _, t -> "e_${t.id}" }) { idx, track ->
            val isOff = state.downloads.any { it.track.id == track.id }
            TrackRow(
                track = track,
                isOffline = isOff,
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
    onMore: (Track) -> Unit,
    onDeleteDownload: (String) -> Unit
) {
    var tab by remember { mutableStateOf(0) } // 0=Downloads, 1=Liked, 2=Recent
    val totalBytes = remember(state.downloads) { state.downloads.sumOf { it.sizeBytes } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 18.dp, start = 20.dp, end = 20.dp)
    ) {
        Text(
            "Library",
            color = Color.White,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            modifier = Modifier.staggerEnter(0)
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.staggerEnter(1)) {
            listOf("Downloads (${state.downloads.size})", "Liked (${state.likes.size})", "Recent").forEachIndexed { i, lbl ->
                val active = tab == i
                val bg by animateColorAsState(if (active) Color.White else AxioColors.SurfaceHigh, tween(200), label = "pillBg")
                val fg by animateColorAsState(if (active) Color.Black else Color.White, tween(200), label = "pillFg")
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(bg)
                        .springClickable(pressedScale = 0.92f) { tab = i }
                        .padding(horizontal = 15.dp, vertical = 8.dp)
                ) {
                    Text(lbl, color = fg, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (fadeIn(tween(220, easing = AxioMotion.EaseOut)) +
                    slideInHorizontally(tween(240, easing = AxioMotion.EaseOut)) { dir * it / 8 })
                    .togetherWith(
                        fadeOut(tween(140)) +
                            slideOutHorizontally(tween(200, easing = AxioMotion.EaseIn)) { -dir * it / 8 }
                    )
            },
            label = "libraryTab",
            modifier = Modifier.weight(1f)
        ) { activeTab ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 156.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                when (activeTab) {
                    0 -> {
                        if (state.downloads.isNotEmpty()) {
                            item(key = "dl_meta") {
                                Text(
                                    "Stored offline • ${formatBytes(totalBytes)}",
                                    color = AxioColors.TextSecondary,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(bottom = 6.dp)
                                )
                            }
                            itemsIndexed(state.downloads, key = { _, r -> "d_${r.track.id}" }) { idx, rec ->
                                TrackRow(
                                    track = rec.track,
                                    isOffline = true,
                                    artworkKey = "lib_d_${rec.track.id}",
                                    onClick = { onPlay(rec.track) },
                                    onMore = { onDeleteDownload(rec.track.id) },
                                    modifier = Modifier.animateItem().staggerEnter(idx, key = "d_${rec.track.id}")
                                )
                            }
                        } else {
                            item { EmptyHint("No offline downloads yet", "Tap ••• on any song to save it offline.") }
                        }
                    }
                    1 -> {
                        if (state.likes.isEmpty()) {
                            item { EmptyHint("No liked songs", "Tap the heart inside the player to save favorites.") }
                        } else {
                            itemsIndexed(state.likes, key = { _, t -> "l_${t.id}" }) { idx, track ->
                                TrackRow(
                                    track = track,
                                    isOffline = state.downloads.any { it.track.id == track.id },
                                    artworkKey = "lib_l_${track.id}",
                                    onClick = { onPlay(track) },
                                    onMore = { onMore(track) },
                                    modifier = Modifier.animateItem().staggerEnter(idx, key = "l_${track.id}")
                                )
                            }
                        }
                    }
                    else -> {
                        if (state.history.isEmpty()) {
                            item { EmptyHint("Nothing played yet", "Songs you play will show up here.") }
                        } else {
                            itemsIndexed(state.history, key = { _, t -> "r_${t.id}" }) { idx, track ->
                                TrackRow(
                                    track = track,
                                    isOffline = state.downloads.any { it.track.id == track.id },
                                    artworkKey = "lib_r_${track.id}",
                                    onClick = { onPlay(track) },
                                    onMore = { onMore(track) },
                                    modifier = Modifier.animateItem().staggerEnter(idx, key = "r_${track.id}")
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(
    state: PlayerUiState,
    onQueryChange: (String) -> Unit,
    onPlay: (Track) -> Unit,
    onMore: (Track) -> Unit
) {
    var query by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 18.dp, start = 20.dp, end = 20.dp)
    ) {
        Text(
            "Search",
            color = Color.White,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            modifier = Modifier.staggerEnter(0)
        )
        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .staggerEnter(1)
                .height(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(AxioColors.SurfaceHigh)
                .padding(horizontal = 12.dp)
        ) {
            Icon(AxioIcons.Search, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text("Songs, artists, albums…", color = AxioColors.TextSecondary, fontSize = 16.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        onQueryChange(it)
                    },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                    cursorBrush = SolidColor(AxioColors.Accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { query = ""; onQueryChange("") }, modifier = Modifier.size(28.dp)) {
                    Text("×", color = AxioColors.TextSecondary, fontSize = 20.sp)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        AnimatedContent(
            targetState = state.isSearching,
            transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(140))) },
            label = "searchState",
            modifier = Modifier.weight(1f)
        ) { loading ->
            if (loading) {
                Box(Modifier.fillMaxWidth().padding(top = 36.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AxioColors.Accent, strokeWidth = 2.5.dp)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 156.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(state.searchResults, key = { _, t -> "s_${t.id}" }) { idx, track ->
                        TrackRow(
                            track = track,
                            isOffline = state.downloads.any { it.track.id == track.id },
                            artworkKey = "search_${track.id}",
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

@Composable
private fun EmptyHint(title: String, subtitle: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(vertical = 56.dp).staggerEnter(0)
    ) {
        Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, color = AxioColors.TextSecondary, fontSize = 14.sp)
    }
}
