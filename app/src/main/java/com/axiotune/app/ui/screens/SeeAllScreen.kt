package com.axiotune.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axiotune.app.model.ArtistItem
import com.axiotune.app.model.HomeItemKind
import com.axiotune.app.model.HomeShelfItem
import com.axiotune.app.model.MoodTile
import com.axiotune.app.model.MusicMix
import com.axiotune.app.model.SeeAllKind
import com.axiotune.app.model.SeeAllRequest
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioImage
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.TrackRow
import com.axiotune.app.ui.components.TrackSquareCard
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.components.staggerEnter
import com.axiotune.app.ui.theme.AxioColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Exact Clean Home "#sp" See All sub-page:
 * - Slides in smoothly from right with edge-swipe back gesture
 * - Collapsing translucent top header fading in past 44px scroll
 * - Play / Shuffle action buttons on card & track lists
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SeeAllOverlay(
    request: SeeAllRequest?,
    state: PlayerUiState,
    moods: List<MoodTile>,
    onBack: () -> Unit,
    onPlay: (Track) -> Unit,
    onPlayMix: (MusicMix) -> Unit = {},
    onShelfItemClick: (HomeShelfItem) -> Unit = {},
    onOpenArtist: (ArtistItem) -> Unit = {},
    onMore: (Track) -> Unit,
    onMoodClick: (MoodTile) -> Unit
) {
    val scope = rememberCoroutineScope()
    val dragX = remember { Animatable(0f) }

    LaunchedEffect(request == null) {
        if (request == null) dragX.snapTo(0f)
    }

    AnimatedVisibility(
        visible = request != null,
        enter = slideInHorizontally(tween(360, easing = AxioMotion.CollapseEase)) { it } + fadeIn(tween(220, easing = AxioMotion.EaseOut)),
        exit = slideOutHorizontally(tween(290, easing = AxioMotion.CollapseEase)) { it } + fadeOut(tween(200, easing = AxioMotion.EaseIn))
    ) {
        val req = request ?: return@AnimatedVisibility
        BackHandler(onBack = onBack)
        val listState = rememberLazyListState()
        val headerAlpha by remember {
            derivedStateOf {
                if (listState.firstVisibleItemIndex > 0) 1f
                else (listState.firstVisibleItemScrollOffset / 90f).coerceIn(0f, 1f)
            }
        }
        val tracksForAction = when (req.kind) {
            SeeAllKind.PLAY_AGAIN -> state.history
            SeeAllKind.QUICK_PICKS -> state.quickPicks
            SeeAllKind.PICKED_FOR_NOW -> state.pickedForNow
            SeeAllKind.TOP_HITS -> state.topHits
            SeeAllKind.NEW_RELEASES -> state.newReleases
            SeeAllKind.LATE_NIGHT -> state.lateNightTracks
            SeeAllKind.MIXES -> state.mixes.firstOrNull()?.tracks.orEmpty()
            else -> state.quickPicks
        }
        val replaySongs = remember(state.history, state.likes) {
            (state.history + state.likes).distinctBy { it.id }
        }
        val replayTotalMinutes = remember(replaySongs) {
            replaySongs.sumOf { if (it.durationMs > 0L) (it.durationMs / 60_000L) else 3L }
        }
        val replayTopArtists = remember(replaySongs) {
            replaySongs
                .groupBy { it.artist.substringBefore(",").trim() }
                .filterKeys { it.isNotBlank() && !it.equals("Unknown", true) }
                .entries
                .sortedByDescending { it.value.size }
                .take(6)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(dragX.value.roundToInt(), 0) }
                .background(AxioColors.Bg)
                .pointerInput(req) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (dragX.value > 220f) {
                                onBack()
                            } else {
                                scope.launch { dragX.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 420f)) }
                            }
                        },
                        onDragCancel = { scope.launch { dragX.animateTo(0f, AxioMotion.SpringGentle) } },
                        onHorizontalDrag = { _, delta ->
                            if (dragX.value > 0f || delta > 6f) {
                                scope.launch { dragX.snapTo((dragX.value + delta).coerceAtLeast(0f)) }
                            }
                        }
                    )
                }
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 64.dp, bottom = 160.dp, start = 20.dp, end = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize().statusBarsPadding()
            ) {
                item(key = "sa_title") {
                    Text(
                        text = req.title,
                        color = Color.White,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        modifier = Modifier.staggerEnter(0)
                    )
                }

                if (req.kind in listOf(SeeAllKind.PLAY_AGAIN, SeeAllKind.QUICK_PICKS, SeeAllKind.PICKED_FOR_NOW, SeeAllKind.TOP_HITS, SeeAllKind.NEW_RELEASES, SeeAllKind.LATE_NIGHT)) {
                    item(key = "sa_actions") {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).staggerEnter(1)
                        ) {
                            SeeAllActionBtn(
                                icon = AxioIcons.Play,
                                label = "Play",
                                onClick = { tracksForAction.firstOrNull()?.let(onPlay) },
                                modifier = Modifier.weight(1f)
                            )
                            SeeAllActionBtn(
                                icon = AxioIcons.Shuffle,
                                label = "Shuffle",
                                onClick = {
                                    val shuffled = tracksForAction.shuffled()
                                    shuffled.firstOrNull()?.let(onPlay)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                when (req.kind) {
                    SeeAllKind.PLAY_AGAIN, SeeAllKind.QUICK_PICKS, SeeAllKind.NEW_RELEASES, SeeAllKind.LATE_NIGHT -> {
                        val list = when (req.kind) {
                            SeeAllKind.PLAY_AGAIN -> state.history
                            SeeAllKind.NEW_RELEASES -> state.newReleases.ifEmpty { state.quickPicks }
                            SeeAllKind.LATE_NIGHT -> state.lateNightTracks.ifEmpty { state.quickPicks }
                            else -> state.quickPicks
                        }
                        itemsIndexed(list.chunked(2), key = { idx, _ -> "grid_$idx" }) { rIdx, pair ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.fillMaxWidth().staggerEnter(rIdx + 1)
                            ) {
                                pair.forEach { tr ->
                                    TrackSquareCard(
                                        track = tr,
                                        artworkKey = "sa_${req.kind}_${tr.id}",
                                        onClick = { onPlay(tr) },
                                        modifier = Modifier.weight(1f),
                                        fillWidth = true
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    SeeAllKind.PICKED_FOR_NOW, SeeAllKind.TOP_HITS -> {
                        val list = if (req.kind == SeeAllKind.TOP_HITS) state.topHits.ifEmpty { state.quickPicks } else state.pickedForNow.ifEmpty { state.quickPicks }
                        itemsIndexed(list, key = { _, t -> "sr_${t.id}" }) { idx, tr ->
                            TrackRow(
                                track = tr,
                                isOffline = state.downloads.any { it.track.id == tr.id },
                                isCurrent = tr.id == state.currentTrack?.id,
                                isPlaying = state.isPlaying,
                                artworkKey = "sa_${req.kind}_${tr.id}",
                                rank = if (req.kind == SeeAllKind.TOP_HITS) idx + 1 else null,
                                onClick = { onPlay(tr) },
                                onMore = { onMore(tr) },
                                modifier = Modifier.animateItem().staggerEnter(idx, key = tr.id)
                            )
                        }
                    }
                    SeeAllKind.MIXES -> {
                        itemsIndexed(state.mixes, key = { _, m -> "mx_${m.id}" }) { idx, mix ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .staggerEnter(idx + 1, key = mix.id)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF141418))
                                    .springClickable(pressedScale = 0.97f) { onPlayMix(mix); onBack() }
                                    .padding(10.dp)
                            ) {
                                AxioImage(
                                    url = mix.coverUrl,
                                    contentDescription = mix.title,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(60.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mix.title, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(mix.subtitle, color = AxioColors.TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(AxioIcons.Play, contentDescription = "Play mix", tint = AxioColors.Accent, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                    SeeAllKind.ARTISTS -> {
                        itemsIndexed(state.artists.chunked(3), key = { i, _ -> "ar_$i" }) { rIdx, group ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).staggerEnter(rIdx + 1)
                            ) {
                                group.forEach { ar ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.weight(1f).springClickable(pressedScale = 0.94f) {
                                            onOpenArtist(ar)
                                        }
                                    ) {
                                        AxioImage(
                                            url = ar.avatarUrl,
                                            contentDescription = ar.name,
                                            shape = CircleShape,
                                            modifier = Modifier.size(102.dp)
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        Text(ar.name, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                                    }
                                }
                                repeat(3 - group.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                    SeeAllKind.MOODS -> {
                        itemsIndexed(moods.chunked(2), key = { i, _ -> "md_$i" }) { rIdx, pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().staggerEnter(rIdx + 1)) {
                                pair.forEach { mood ->
                                    val c = Color(mood.colorHex)
                                    Box(
                                        contentAlignment = Alignment.BottomStart,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(92.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Brush.radialGradient(listOf(c.copy(alpha = 0.95f), c.copy(alpha = 0.65f))))
                                            .springClickable(pressedScale = 0.95f) { onMoodClick(mood); onBack() }
                                            .padding(horizontal = 14.dp, vertical = 12.dp)
                                    ) {
                                        Text(mood.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    SeeAllKind.SHELF -> {
                        val shelf = state.homeShelves.firstOrNull { it.id == req.shelfId }
                        val items = shelf?.items.orEmpty()
                        itemsIndexed(items.chunked(2), key = { i, _ -> "sh_${req.shelfId}_$i" }) { rIdx, pair ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.fillMaxWidth().staggerEnter(rIdx + 1)
                            ) {
                                pair.forEach { item ->
                                    val isArtist = item.kind == HomeItemKind.ARTIST
                                    Column(
                                        horizontalAlignment = if (isArtist) Alignment.CenterHorizontally else Alignment.Start,
                                        modifier = Modifier.weight(1f).springClickable(pressedScale = 0.95f) {
                                            onShelfItemClick(item)
                                            if (item.kind == HomeItemKind.SONG) onBack()
                                        }
                                    ) {
                                        AxioImage(
                                            url = item.coverUrl,
                                            contentDescription = item.title,
                                            shape = if (isArtist) CircleShape else RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(156.dp)
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(item.title, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(item.subtitle, color = AxioColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    SeeAllKind.REPLAY -> {
                        val totalMinutes = replayTotalMinutes
                        val topArtists = replayTopArtists

                        item(key = "rep_hero") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Brush.linearGradient(listOf(Color(0xFF3E1C28), Color(0xFF14121C), AxioColors.Surface)))
                                    .border(0.7.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                                    .padding(20.dp)
                            ) {
                                Column {
                                    Text("YOUR REPLAY", color = AxioColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                                    Spacer(Modifier.height(6.dp))
                                    Text("Replay 2026", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
                                    Spacer(Modifier.height(14.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                        Column {
                                            Text("${state.history.size}", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFeatureSettings = "tnum"))
                                            Text("Songs played", color = AxioColors.TextSecondary, fontSize = 12.sp)
                                        }
                                        Column {
                                            Text("${state.likes.size}", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFeatureSettings = "tnum"))
                                            Text("Liked", color = AxioColors.TextSecondary, fontSize = 12.sp)
                                        }
                                        Column {
                                            Text("~${(totalMinutes / 60.0).let { if (it < 10) "%.1f".format(it) else "${it.toInt()}" }}h", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFeatureSettings = "tnum"))
                                            Text("Library time", color = AxioColors.TextSecondary, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }

                        if (topArtists.isNotEmpty()) {
                            item(key = "rep_ar_hd") {
                                Text("Top artists", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
                            }
                            itemsIndexed(topArtists, key = { i, e -> "repa_${i}_${e.key}" }) { idx, entry ->
                                val rep = entry.value.first()
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(60.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .springClickable(pressedScale = 0.985f) {
                                            onOpenArtist(ArtistItem(entry.key, rep.coverUrl))
                                        }
                                        .padding(horizontal = 4.dp)
                                ) {
                                    Text("${idx + 1}", color = AxioColors.TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, style = TextStyle(fontFeatureSettings = "tnum"), modifier = Modifier.width(24.dp))
                                    AxioImage(url = rep.coverUrl, contentDescription = entry.key, shape = CircleShape, modifier = Modifier.size(44.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(entry.key, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${entry.value.size} song${if (entry.value.size == 1) "" else "s"} in rotation", color = AxioColors.TextSecondary, fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                                    }
                                    Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                        }

                        if (replaySongs.isNotEmpty()) {
                            item(key = "rep_sg_hd") {
                                Text("Top songs", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
                            }
                            itemsIndexed(replaySongs.take(15), key = { _, t -> "reps_${t.id}" }) { idx, tr ->
                                TrackRow(
                                    track = tr,
                                    rank = idx + 1,
                                    isOffline = state.downloads.any { it.track.id == tr.id },
                                    isCurrent = tr.id == state.currentTrack?.id,
                                    isPlaying = state.isPlaying,
                                    downloadProgress = state.downloadProgress[tr.id],
                                    onClick = { onPlay(tr) },
                                    onMore = { onMore(tr) }
                                )
                            }
                        } else {
                            item(key = "rep_empty") {
                                Text(
                                    "Play a few songs and your real Replay stats will appear here.",
                                    color = AxioColors.TextSecondary,
                                    fontSize = 14.sp,
                                    modifier = Modifier.padding(top = 20.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Collapsing frosted top bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color(0xD9121214).copy(alpha = headerAlpha * 0.9f))
                    .statusBarsPadding()
                    .height(50.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .align(Alignment.BottomCenter)
                        .graphicsLayer { alpha = headerAlpha }
                        .background(Color(0xFF38383A))
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 6.dp)
                        .springClickable(pressedScale = 0.9f, onClick = onBack)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Icon(AxioIcons.Back, contentDescription = "Back", tint = AxioColors.Accent, modifier = Modifier.size(20.dp))
                    Text("Back", color = AxioColors.Accent, fontSize = 17.sp)
                }
                Text(
                    text = req.title,
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 88.dp)
                        .graphicsLayer {
                            alpha = headerAlpha
                            translationY = (1f - headerAlpha) * 14f
                        }
                )
            }
        }
    }
}

@Composable
private fun SeeAllActionBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(AxioColors.SurfaceHigh)
            .border(0.5.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
            .springClickable(pressedScale = 0.96f, onClick = onClick)
    ) {
        Icon(icon, contentDescription = label, tint = AxioColors.Accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = AxioColors.Accent, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
    }
}
