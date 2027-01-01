package com.axiotune.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axiotune.app.model.ArtistItem
import com.axiotune.app.model.HomeItemKind
import com.axiotune.app.model.HomeShelf
import com.axiotune.app.model.HomeShelfItem
import com.axiotune.app.model.HomeShelfLayout
import com.axiotune.app.model.LocalPlaylist
import com.axiotune.app.model.MoodTile
import com.axiotune.app.model.MusicMix
import com.axiotune.app.model.SeeAllKind
import com.axiotune.app.model.SeeAllRequest
import com.axiotune.app.model.SearchCategory
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioGlassDialog
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioImage
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.HomeSkeletonFeed
import com.axiotune.app.ui.components.TrackRow
import com.axiotune.app.ui.components.TrackSquareCard
import com.axiotune.app.ui.components.rememberArtworkPalette
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.components.staggerEnter
import com.axiotune.app.ui.theme.AxioColors
import com.axiotune.app.ui.theme.formatBytes
import com.axiotune.app.ui.theme.formatTime

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: PlayerUiState,
    moods: List<MoodTile>,
    onPlay: (Track) -> Unit,
    onPlayMix: (MusicMix) -> Unit,
    onShelfItemClick: (HomeShelfItem) -> Unit = {},
    onOpenArtist: (ArtistItem) -> Unit = {},
    onMore: (Track) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onSeeAll: (SeeAllRequest) -> Unit,
    onMoodClick: (MoodTile) -> Unit,
    onRefresh: () -> Unit,
    onCheckUpdates: () -> Unit = {}
) {
    val pullState = rememberPullToRefreshState()
    val spinAngle = if (state.isHomeRefreshing) {
        val spinTransition = rememberInfiniteTransition(label = "refreshSpin")
        val deg by spinTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            label = "refreshDeg"
        )
        deg
    } else 0f

    val ambientUrl = remember(state.currentTrack?.coverUrl, state.homeShelves, state.quickPicks) {
        state.currentTrack?.coverUrl?.takeIf { it.isNotBlank() }
            ?: state.homeShelves.firstOrNull()?.items?.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl
            ?: state.quickPicks.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl
            ?: ""
    }
    val ambientPalette = rememberArtworkPalette(ambientUrl)
    val ambientTint by animateColorAsState(
        targetValue = if (ambientUrl.isNotBlank()) ambientPalette.dominant.copy(alpha = 0.22f) else Color.Transparent,
        animationSpec = tween(700),
        label = "homeAmbientTint"
    )
    // Keep "Listen again" first, then YouTube Music's own Quick Picks / Mixes, then affinity-ranked "Picked for you", then remaining shelves in server order.
    val orderedShelves = remember(state.homeShelves) {
        val listenAgain = state.homeShelves.filter { it.title.contains("listen again", ignoreCase = true) }
        val topYtPicks = state.homeShelves.filter { sh ->
            sh !in listenAgain && (
                sh.title.contains("quick pick", ignoreCase = true) ||
                    sh.layout == HomeShelfLayout.MIX_POSTERS ||
                    sh.title.contains("mixed for you", ignoreCase = true) ||
                    sh.title.contains("mixes", ignoreCase = true)
                )
        }
        val picked = state.homeShelves.filter { sh ->
            sh !in listenAgain && sh !in topYtPicks &&
                (sh.id == "picked_for_you" || sh.title.equals("Picked for you", ignoreCase = true))
        }
        val rest = state.homeShelves.filter { it !in listenAgain && it !in topYtPicks && it !in picked }
        listenAgain + topYtPicks + picked + rest
    }

    PullToRefreshBox(
        isRefreshing = state.isHomeRefreshing,
        onRefresh = onRefresh,
        state = pullState,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullState,
                isRefreshing = state.isHomeRefreshing,
                containerColor = AxioColors.SurfaceHigh,
                color = AxioColors.Accent,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        },
        modifier = Modifier.fillMaxSize()
    ) {
        // Subtle top artwork-tinted wash dissolving cleanly into pure OLED #050507.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(290.dp)
                .background(
                    Brush.verticalGradient(
                        0.0f to ambientTint,
                        0.55f to ambientTint.copy(alpha = ambientTint.alpha * 0.35f),
                        1.0f to Color.Transparent
                    )
                )
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 18.dp, bottom = 166.dp)
        ) {
            // Exact Clean Home header: "Home" + spinning refresh + profile circle (avatar + green dot when signed in)
            item(key = "hdr") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).staggerEnter(0)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Home",
                            color = Color.White,
                            fontSize = 26.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp
                        )
                    }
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
                            .background(AxioColors.SurfaceHigh)
                            .border(0.6.dp, AxioColors.Hairline, CircleShape)
                            .springClickable(pressedScale = 0.88f, onClick = onRefresh)
                    ) {
                        Icon(
                            AxioIcons.Refresh,
                            contentDescription = "Refresh feed",
                            tint = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier
                                .size(17.dp)
                                .graphicsLayer { rotationZ = if (state.isHomeRefreshing) spinAngle else 0f }
                        )
                    }
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.size(36.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(AxioColors.SurfaceRaised)
                            .border(0.6.dp, AxioColors.Hairline, CircleShape)
                            .springClickable(pressedScale = 0.88f, onClick = onOpenSettings)
                    ) {
                        if (state.isLoggedIn && state.accountProfile.avatarUrl.isNotBlank()) {
                            AxioImage(
                                url = state.accountProfile.avatarUrl,
                                contentDescription = "Account",
                                shape = CircleShape,
                                modifier = Modifier.fillMaxSize(),
                                showFallbackIcon = false
                            )
                        } else {
                            Icon(AxioIcons.User, contentDescription = "Account and settings", tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                    }
                    if (state.isLoggedIn) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .align(Alignment.BottomEnd)
                                .clip(CircleShape)
                                .background(AxioColors.Success)
                                .border(1.5.dp, AxioColors.Bg, CircleShape)
                        )
                    }
                }
            }
        }

        if (state.homeShelves.isEmpty() && state.quickPicks.isEmpty()) {
            item(key = "loading") {
                HomeSkeletonFeed(modifier = Modifier.animateItem(fadeInSpec = tween(220), fadeOutSpec = tween(180)).clickable(onClick = onRefresh))
            }
        } else {
            itemsIndexed(orderedShelves, key = { _, sh -> sh.id }) { idx, shelf ->
                Column(modifier = Modifier.animateItem(fadeInSpec = tween(260), fadeOutSpec = tween(160)).staggerEnter(idx.coerceAtMost(5), key = shelf.id)) {
                    ShelfSectionHeader(
                        title = shelf.title,
                        strapline = shelf.strapline,
                        topPad = if (idx == 0) 24 else 32,
                        showChevron = shelf.items.size > 4
                    ) {
                        onSeeAll(SeeAllRequest(shelf.title, SeeAllKind.SHELF, shelfId = shelf.id))
                    }
                    when (shelf.layout) {
                        HomeShelfLayout.COMPACT_TWO_ROW -> CompactTwoRowShelf(shelf.items, onShelfItemClick, state.currentTrack?.id)
                        HomeShelfLayout.FOUR_ROW_LIST -> FourRowListShelf(shelf.items, onShelfItemClick, onMore, state.currentTrack?.id)
                        HomeShelfLayout.RELEASE_CARDS -> ReleaseCardsShelf(shelf.items, onShelfItemClick)
                        HomeShelfLayout.MIX_POSTERS -> MixPostersShelf(shelf.items, onShelfItemClick)
                        HomeShelfLayout.COMMUNITY_BANNERS -> CommunityBannersShelf(shelf.items, onShelfItemClick)
                        HomeShelfLayout.MIXED_SIMILAR -> MixedSimilarShelf(shelf.items, onShelfItemClick)
                        HomeShelfLayout.SQUARE_CARDS -> SquareCardsShelf(shelf.items, onShelfItemClick)
                    }
                }
            }

            // Fallback rows only while homeShelves hasn't loaded yet (e.g. cold offline launch from cachedHome)
            if (state.homeShelves.isEmpty() && state.quickPicks.isNotEmpty()) {
                item(key = "cached_qp") {
                    Column(modifier = Modifier.staggerEnter(1)) {
                        ShelfSectionHeader("Listen again", topPad = 26, showChevron = true) {
                            onSeeAll(SeeAllRequest("Listen again", SeeAllKind.QUICK_PICKS))
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp)
                        ) {
                            itemsIndexed(state.quickPicks.take(16), key = { _, t -> "cqp_${t.id}" }) { _, track ->
                                TrackSquareCard(track = track, artworkKey = "home_cqp_${track.id}", onClick = { onPlay(track) })
                            }
                        }
                    }
                }
            }

            // Mood Radio neatly anchored at bottom of Home
            item(key = "moods") {
                Column(modifier = Modifier.staggerEnter(4)) {
                    ShelfSectionHeader("Mood Radio", topPad = 32, showChevron = true) {
                        onSeeAll(SeeAllRequest("Mood Radio", SeeAllKind.MOODS))
                    }
                    val moodRows = moods.take(4).chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(horizontal = 20.dp)) {
                        moodRows.forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                pair.forEach { mood ->
                                    RichMoodTile(
                                        name = mood.name,
                                        colorHex = mood.colorHex,
                                        heightDp = 64,
                                        fontSizeSp = 14f,
                                        onClick = { onMoodClick(mood) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun ShelfSectionHeader(
    title: String,
    strapline: String = "",
    topPad: Int = 30,
    showChevron: Boolean = true,
    onSeeAll: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (showChevron) Modifier.springClickable(pressedScale = 0.985f, onClick = onSeeAll)
                else Modifier
            )
            .padding(start = 20.dp, end = 18.dp, top = topPad.dp, bottom = 10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (strapline.isNotBlank()) {
                Text(
                    text = strapline.uppercase(),
                    color = AxioColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = AxioColors.TextPrimary,
                    fontSize = 21.sp,
                    lineHeight = 25.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (showChevron) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = AxioIcons.ChevronRight,
                        contentDescription = "See all $title",
                        tint = AxioColors.TextSecondary.copy(alpha = 0.85f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

/** Style 1 — Dense 2-row mini-tile columns (`Listen again`). */
@Composable
private fun CompactTwoRowShelf(
    items: List<HomeShelfItem>,
    onClick: (HomeShelfItem) -> Unit,
    currentTrackId: String? = null
) {
    val cols = remember(items) { items.chunked(2) }
    val rowState = rememberLazyListState()
    val leadId = items.firstOrNull()?.id.orEmpty()
    LaunchedEffect(leadId) {
        if (leadId.isNotBlank() && rowState.firstVisibleItemIndex > 0) {
            rowState.animateScrollToItem(0)
        }
    }
    LazyRow(
        state = rowState,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 20.dp)
    ) {
        itemsIndexed(cols, key = { _, col -> "c2_${col.joinToString("_") { it.id }}" }) { _, col ->
            Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.width(140.dp)) {
                col.forEach { item ->
                    val shape = if (item.kind == HomeItemKind.ARTIST) CircleShape else RoundedCornerShape(10.dp)
                    val isCurrent = currentTrackId != null && item.videoId.ifBlank { item.id } == currentTrackId
                    Column(modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.95f) { onClick(item) }) {
                        AxioImage(
                            url = item.coverUrl,
                            contentDescription = item.title,
                            shape = shape,
                            modifier = Modifier.size(140.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = item.title,
                            color = if (isCurrent) AxioColors.Accent else AxioColors.TextPrimary,
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.subtitle.isNotBlank()) {
                            Text(
                                text = item.subtitle,
                                color = AxioColors.TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Style 2 — Compact 4-row song list columns (`Your daily discover`, `Quick picks`, `Song mixes`). */
@Composable
private fun FourRowListShelf(
    items: List<HomeShelfItem>,
    onClick: (HomeShelfItem) -> Unit,
    onMore: (Track) -> Unit,
    currentTrackId: String? = null
) {
    val cols = remember(items) { items.chunked(4) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 20.dp)) {
        itemsIndexed(cols, key = { i, _ -> "r4_$i" }) { _, col ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.width(292.dp)) {
                col.forEach { item ->
                    val isCurrent = currentTrackId != null && item.videoId.ifBlank { item.id } == currentTrackId
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AxioColors.Surface)
                            .border(0.5.dp, AxioColors.Hairline, RoundedCornerShape(12.dp))
                            .springClickable(pressedScale = 0.97f) { onClick(item) }
                            .padding(horizontal = 6.dp, vertical = 5.dp)
                    ) {
                        AxioImage(
                            url = item.coverUrl,
                            contentDescription = item.title,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.size(46.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                item.title,
                                color = if (isCurrent) AxioColors.Accent else AxioColors.TextPrimary,
                                fontSize = 13.5.sp,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(item.subtitle, color = AxioColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (item.kind == HomeItemKind.SONG) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(34.dp).clip(CircleShape).clickable { onMore(item.toTrack()) }
                            ) {
                                Icon(AxioIcons.More, contentDescription = "More", tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Style 3 — Editorial release cards (`New releases`). */
@Composable
private fun ReleaseCardsShelf(items: List<HomeShelfItem>, onClick: (HomeShelfItem) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 20.dp)) {
        itemsIndexed(items, key = { i, it -> "rel_${i}_${it.id}" }) { _, item ->
            Column(modifier = Modifier.width(152.dp).springClickable(pressedScale = 0.96f) { onClick(item) }) {
                AxioImage(
                    url = item.coverUrl,
                    contentDescription = item.title,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(152.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(item.title, color = AxioColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.subtitle, color = AxioColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Style 4 — Vertical poster cards (`Mixed for you`). */
@Composable
private fun MixPostersShelf(items: List<HomeShelfItem>, onClick: (HomeShelfItem) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 20.dp)) {
        itemsIndexed(items, key = { i, it -> "mxp_${i}_${it.id}" }) { _, item ->
            Box(
                modifier = Modifier
                    .width(150.dp)
                    .height(186.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(AxioColors.SurfaceHigh)
                    .border(0.5.dp, AxioColors.Hairline, RoundedCornerShape(16.dp))
                    .springClickable(pressedScale = 0.95f) { onClick(item) }
            ) {
                AxioImage(
                    url = item.coverUrl,
                    contentDescription = item.title,
                    showBorder = false,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.88f))
                    )
                )
                Column(modifier = Modifier.align(Alignment.BottomStart).padding(11.dp)) {
                    Text(item.title, color = Color.White, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (item.subtitle.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(item.subtitle, color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Style 5 — Horizontal wide playlist banners (`From the community`). */
@Composable
private fun CommunityBannersShelf(items: List<HomeShelfItem>, onClick: (HomeShelfItem) -> Unit) {
    val cols = remember(items) { items.chunked(2) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 20.dp)) {
        itemsIndexed(cols, key = { i, _ -> "cb_$i" }) { _, col ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.width(248.dp)) {
                col.forEach { item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(74.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AxioColors.Surface)
                            .border(0.5.dp, AxioColors.Hairline, RoundedCornerShape(12.dp))
                            .springClickable(pressedScale = 0.96f) { onClick(item) }
                            .padding(8.dp)
                    ) {
                        AxioImage(
                            url = item.coverUrl,
                            contentDescription = item.title,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.size(58.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, color = AxioColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(2.dp))
                            Text(item.subtitle, color = AxioColors.TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** Style 6 — Mixed circular artist avatars + square albums/playlists (`Similar to ...`). */
@Composable
private fun MixedSimilarShelf(items: List<HomeShelfItem>, onClick: (HomeShelfItem) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 20.dp)) {
        itemsIndexed(items, key = { i, it -> "sim_${i}_${it.id}" }) { _, item ->
            val isArtist = item.kind == HomeItemKind.ARTIST
            Column(
                horizontalAlignment = if (isArtist) Alignment.CenterHorizontally else Alignment.Start,
                modifier = Modifier.width(136.dp).springClickable(pressedScale = 0.95f) { onClick(item) }
            ) {
                AxioImage(
                    url = item.coverUrl,
                    contentDescription = item.title,
                    shape = if (isArtist) CircleShape else RoundedCornerShape(12.dp),
                    modifier = Modifier.size(136.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    item.title,
                    color = AxioColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (isArtist) TextAlign.Center else TextAlign.Start,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    item.subtitle,
                    color = AxioColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (isArtist) TextAlign.Center else TextAlign.Start,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** Style 7 — Crisp rounded-square cards (`Forgotten favorites`, seasonal shelves, etc.). */
@Composable
private fun SquareCardsShelf(items: List<HomeShelfItem>, onClick: (HomeShelfItem) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 20.dp)) {
        itemsIndexed(items, key = { i, it -> "sq_${i}_${it.id}" }) { _, item ->
            Column(modifier = Modifier.width(140.dp).springClickable(pressedScale = 0.96f) { onClick(item) }) {
                AxioImage(
                    url = item.coverUrl,
                    contentDescription = item.title,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(140.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(item.title, color = AxioColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.subtitle, color = AxioColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Layered duotone gradient tile with subtle top-right light bloom for Mood Radio & Explore genres. */
@Composable
private fun RichMoodTile(
    name: String,
    colorHex: Long,
    heightDp: Int,
    fontSizeSp: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val base = Color(colorHex)
    val deep = Color(
        red = (base.red * 0.42f).coerceIn(0f, 1f),
        green = (base.green * 0.36f).coerceIn(0f, 1f),
        blue = (base.blue * 0.56f).coerceIn(0f, 1f),
        alpha = 1f
    )
    val glow = Color(
        red = (base.red * 1.24f).coerceIn(0f, 1f),
        green = (base.green * 1.18f).coerceIn(0f, 1f),
        blue = (base.blue * 1.15f).coerceIn(0f, 1f),
        alpha = 1f
    )
    Box(
        modifier = modifier
            .height(heightDp.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(colors = listOf(glow, base, deep), start = Offset(0f, 0f), end = Offset(520f, 240f)))
            .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
            .springClickable(pressedScale = 0.95f, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.18f), Color.Transparent),
                        center = Offset(340f, -20f),
                        radius = 220f
                    )
                )
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 10.dp, end = 12.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f))
        )
        Text(
            text = name,
            color = Color.White,
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 13.dp, end = 13.dp, bottom = 11.dp)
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
    // Rare archival vinyl-sleeve mineral pigments (low saturation, deep warmth/coolness — zero neon slop).
    val genres = remember {
        listOf(
            Triple("Pop", 0xFF4A2326L, 0xFF241416L),          // Dusty Terracotta Rose
            Triple("Hip-Hop", 0xFF1D2C3AL, 0xFF0F161EL),      // Smoked Prussian Slate
            Triple("Electronic", 0xFF233A32L, 0xFF111D19L),   // Oxide Sage / Celadon
            Triple("Rock", 0xFF3E2430L, 0xFF1B1016L),         // Aged Aubergine / Fig
            Triple("Jazz", 0xFF17363AL, 0xFF0C1C1EL),         // Deep Verdigris / Petrol
            Triple("Indie", 0xFF4A3420L, 0xFF21170EL),        // Sunbaked Ochre / Clay
            Triple("Classical", 0xFF2D303AL, 0xFF16181FL),    // Obsidian Pewter
            Triple("Ambient", 0xFF1A2B36L, 0xFF0D151BL)       // Midnight Mineral Blue
        )
    }
    val coverPool = remember(state.exploreTracks, state.quickPicks, state.homeShelves) {
        buildList {
            state.exploreTracks.forEach { if (it.coverUrl.isNotBlank()) add(it.coverUrl) }
            state.quickPicks.forEach { if (it.coverUrl.isNotBlank()) add(it.coverUrl) }
            state.homeShelves.flatMap { it.items }.forEach { if (it.coverUrl.isNotBlank()) add(it.coverUrl) }
        }.distinct()
    }
    val featured = state.exploreTracks.firstOrNull() ?: state.quickPicks.firstOrNull()
    val featuredPal = rememberArtworkPalette(featured?.coverUrl.orEmpty())
    val trendingList = remember(state.exploreTracks, featured?.id) {
        if (state.exploreTracks.size > 1 && featured?.id == state.exploreTracks.firstOrNull()?.id) {
            state.exploreTracks.drop(1)
        } else state.exploreTracks
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 14.dp, bottom = 166.dp, start = 20.dp, end = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "exp_hdr") {
            Column(modifier = Modifier.staggerEnter(0)) {
                Text(
                    "Explore",
                    color = AxioColors.TextPrimary,
                    fontSize = 33.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.8).sp
                )
                Text(
                    "Curated moods, genres and rising tracks",
                    color = AxioColors.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        if (featured != null) {
            item(key = "exp_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(178.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(featuredPal.darkSurface, Color(0xFF101016))
                            )
                        )
                        .border(0.7.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
                        .springClickable(pressedScale = 0.975f) { onPlay(featured) }
                        .staggerEnter(0)
                ) {
                    if (featured.coverUrl.isNotBlank()) {
                        AxioImage(
                            url = featured.coverUrl,
                            contentDescription = null,
                            alpha = 0.34f,
                            showFallbackIcon = false,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    0.0f to Color(0xF00B0B10),
                                    0.58f to Color(0xB80E0E14),
                                    1.0f to Color.Transparent
                                )
                            )
                    )
                    if (featured.coverUrl.isNotBlank()) {
                        AxioImage(
                            url = featured.coverUrl,
                            contentDescription = featured.title,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 16.dp)
                                .size(124.dp)
                                .border(0.7.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxWidth(0.60f)
                            .padding(horizontal = 18.dp, vertical = 16.dp)
                            .height(146.dp)
                    ) {
                        Text(
                            "Featured now",
                            color = Color(0xFFE7DFD3).copy(alpha = 0.80f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Column {
                            Text(
                                featured.title,
                                color = Color(0xFFF6F2EA),
                                fontSize = 20.sp,
                                lineHeight = 23.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.4).sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                featured.artist,
                                color = Color(0xFFC8C2B8),
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0xFFF6F2EA))
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Icon(AxioIcons.Play, contentDescription = null, tint = Color(0xFF0D0D11), modifier = Modifier.size(13.dp))
                                Text("Play", color = Color(0xFF0D0D11), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        item(key = "g_hd") {
            Text(
                "Browse by genre",
                color = AxioColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                modifier = Modifier.padding(top = 12.dp, bottom = 2.dp).staggerEnter(1)
            )
        }
        item(key = "g_grid") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.staggerEnter(1)) {
                genres.chunked(2).forEachIndexed { rowIdx, pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        pair.forEachIndexed { colIdx, (name, topHex, botHex) ->
                            val artIdx = rowIdx * 2 + colIdx
                            val artUrl = coverPool.getOrNull((artIdx + 1) % coverPool.size.coerceAtLeast(1)).orEmpty()
                            EditorialGenreTile(
                                name = name,
                                topColor = Color(topHex),
                                bottomColor = Color(botHex),
                                previewUrl = artUrl,
                                onClick = {
                                    onMoodClick(moods.firstOrNull { it.name.equals(name, true) } ?: MoodTile(name, "$name top hits", topHex))
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
        item(key = "t_hd") {
            Text(
                "Trending",
                color = AxioColors.TextPrimary,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.35).sp,
                modifier = Modifier.padding(top = 18.dp, bottom = 2.dp)
            )
        }
        itemsIndexed(trendingList, key = { _, t -> "e_${t.id}" }) { idx, track ->
            TrackRow(
                track = track,
                isOffline = state.downloads.any { it.track.id == track.id },
                isCurrent = track.id == state.currentTrack?.id,
                isPlaying = state.isPlaying,
                rank = idx + 1,
                artworkKey = "explore_${track.id}",
                onClick = { onPlay(track) },
                onMore = { onMore(track) },
                modifier = Modifier.animateItem().staggerEnter(idx.coerceAtMost(8), key = "e_${track.id}")
            )
        }
    }
}

@Composable
private fun EditorialGenreTile(
    name: String,
    topColor: Color,
    bottomColor: Color,
    previewUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(90.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(topColor, bottomColor)))
            .border(0.6.dp, Color.White.copy(alpha = 0.11f), RoundedCornerShape(16.dp))
            .springClickable(pressedScale = 0.96f, onClick = onClick)
    ) {
        if (previewUrl.isNotBlank()) {
            AxioImage(
                url = previewUrl,
                contentDescription = null,
                shape = RoundedCornerShape(9.dp),
                showFallbackIcon = false,
                alpha = 0.88f,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = 2.dp)
                    .size(56.dp)
                    .graphicsLayer {
                        rotationZ = 14f
                        translationX = 10f
                        translationY = 10f
                    }
                    .border(0.6.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(9.dp))
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to bottomColor.copy(alpha = 0.35f),
                        0.65f to Color.Transparent
                    )
                )
        )
        Text(
            text = name,
            color = Color(0xFFF5F1EA),
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.25).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 14.dp, top = 13.dp, end = 54.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: PlayerUiState,
    onPlay: (Track) -> Unit,
    onOpenPlaylist: (LocalPlaylist) -> Unit = {},
    onOpenArtist: (ArtistItem) -> Unit = {},
    onMore: (Track) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onRetryDownload: (Track) -> Unit = {},
    onDismissFailedDownload: (String) -> Unit = {},
    onCreatePlaylist: (String) -> Unit,
    onImportPlaylistUrl: (String) -> Unit = {},
    onSyncLibrary: () -> Unit = {},
    onOpenLogin: () -> Unit = {}
) {
    var activeFilter by rememberSaveable { mutableStateOf("All") }
    var gridView by rememberSaveable { mutableStateOf(true) }
    var newPlaylistOpen by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("") }
    var importUrl by remember { mutableStateOf("") }
    BackHandler(enabled = activeFilter != "All" && !newPlaylistOpen) { activeFilter = "All" }

    val totalBytes = remember(state.downloads) { state.downloads.sumOf { it.sizeBytes } }
    val filters = listOf("All", "Playlists", "Liked", "Offline", "Artists")

    // Hide duplicate YouTube "Liked Music" stub when "Liked Songs" hero card is already shown.
    val visiblePlaylists = remember(state.playlists) {
        state.playlists
            .filterNot { it.id == "LM" || it.id == "VLLM" || it.id == "SE" || it.id == "VLSE" }
            .distinctBy { it.id }
    }
    val libraryArtists = remember(state.followedArtists, state.artists, state.likes, state.history) {
        (state.followedArtists + state.artists).distinctBy { it.name.lowercase() }.ifEmpty {
            (state.likes + state.history).map { ArtistItem(it.artist, it.coverUrl) }.distinctBy { it.name.lowercase() }
        }
    }
    val likedHeroCover = remember(state.likes) { state.likes.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl.orEmpty() }
    val trackCoverLookup = remember(state.likes, state.history, state.downloads, state.homeShelves, state.quickPicks) {
        buildMap<String, String> {
            state.homeShelves.flatMap { it.items }.forEach {
                if (it.videoId.isNotBlank() && it.coverUrl.isNotBlank()) put(it.videoId, it.coverUrl)
            }
            state.quickPicks.forEach { if (it.coverUrl.isNotBlank()) put(it.id, it.coverUrl) }
            state.history.forEach { if (it.coverUrl.isNotBlank()) put(it.id, it.coverUrl) }
            state.likes.forEach { if (it.coverUrl.isNotBlank()) put(it.id, it.coverUrl) }
            state.downloads.forEach { if (it.track.coverUrl.isNotBlank()) put(it.track.id, it.track.coverUrl) }
        }
    }
    val likedPalette = rememberArtworkPalette(likedHeroCover)
    val likedGlow by animateColorAsState(likedPalette.dominant, tween(450), label = "libLikedGlow")
    val pullState = rememberPullToRefreshState()
    val syncDeg = if (state.librarySyncing) {
        val syncSpin = rememberInfiniteTransition(label = "libSyncSpin")
        val deg by syncSpin.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            label = "libSyncDeg"
        )
        deg
    } else 0f

    val summaryLine = remember(visiblePlaylists.size, state.likes.size, state.downloads.size) {
        val parts = mutableListOf<String>()
        if (visiblePlaylists.isNotEmpty()) parts.add("${visiblePlaylists.size} playlist${if (visiblePlaylists.size == 1) "" else "s"}")
        parts.add("${state.likes.size} liked")
        if (state.downloads.isNotEmpty()) parts.add("${state.downloads.size} offline")
        parts.joinToString(" • ")
    }

    Box(modifier = Modifier.fillMaxSize().background(AxioColors.Bg)) {
        // Subtle ambient artwork wash behind the top header derived from Liked Songs cover
        if (likedHeroCover.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                likedGlow.copy(alpha = 0.22f),
                                likedGlow.copy(alpha = 0.06f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        Column(modifier = Modifier.fillMaxSize().padding(top = 14.dp)) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .staggerEnter(0)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Library",
                        color = AxioColors.TextPrimary,
                        fontSize = 33.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.7).sp
                    )
                    Text(
                        summaryLine,
                        color = AxioColors.TextSecondary,
                        fontSize = 12.5.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(AxioColors.SurfaceHigh.copy(alpha = 0.92f))
                        .border(0.6.dp, AxioColors.HairlineStrong, CircleShape)
                        .springClickable(pressedScale = 0.88f) { newPlaylistOpen = true }
                ) {
                    Icon(AxioIcons.Plus, contentDescription = "New playlist", tint = AxioColors.TextPrimary, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                if (state.isLoggedIn) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(36.dp)
                            .clip(CircleShape)
                            .background(AxioColors.SurfaceHigh.copy(alpha = 0.92f))
                            .border(0.6.dp, AxioColors.HairlineStrong, CircleShape)
                            .springClickable(enabled = !state.librarySyncing, pressedScale = 0.90f, onClick = onSyncLibrary)
                            .padding(horizontal = 13.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(
                                AxioIcons.Refresh,
                                contentDescription = "Sync library",
                                tint = if (state.librarySyncing) AxioColors.Accent else AxioColors.TextPrimary,
                                modifier = Modifier
                                    .size(14.dp)
                                    .graphicsLayer { rotationZ = if (state.librarySyncing) syncDeg else 0f }
                            )
                            Text(
                                if (state.librarySyncing) "Syncing" else "Sync",
                                color = AxioColors.TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(36.dp)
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

            // Edge-to-edge compact filter chips (all 5 fit cleanly without chopping labels)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                contentPadding = PaddingValues(horizontal = 20.dp),
                modifier = Modifier.fillMaxWidth().staggerEnter(1)
            ) {
                itemsIndexed(filters, key = { _, f -> f }) { _, lbl ->
                    val active = activeFilter == lbl
                    val bg by animateColorAsState(if (active) Color.White else AxioColors.SurfaceHigh.copy(alpha = 0.85f), tween(190), label = "libPillBg")
                    val fg by animateColorAsState(if (active) Color.Black else AxioColors.TextPrimary, tween(190), label = "libPillFg")
                    Box(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(bg)
                            .border(0.6.dp, if (active) Color.Transparent else AxioColors.Hairline, RoundedCornerShape(16.dp))
                            .springClickable(pressedScale = 0.92f) { activeFilter = lbl }
                            .padding(horizontal = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(lbl, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            PullToRefreshBox(
                isRefreshing = state.librarySyncing,
                onRefresh = { if (state.isLoggedIn) onSyncLibrary() },
                state = pullState,
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullState,
                        isRefreshing = state.librarySyncing,
                        containerColor = AxioColors.SurfaceHigh,
                        color = AxioColors.Accent,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                },
                modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()
            ) {
                AnimatedContent(
                    targetState = activeFilter,
                    transitionSpec = { fadeIn(tween(200, easing = AxioMotion.EaseOut)).togetherWith(fadeOut(tween(130))) },
                    label = "libContent",
                    modifier = Modifier.fillMaxSize()
                ) { filter ->
                    val visiblePlaylistRows = remember(visiblePlaylists) { visiblePlaylists.chunked(2) }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 180.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (filter) {
                            "Offline" -> {
                                val hasActive = state.downloadingTracks.isNotEmpty()
                                val hasFailed = state.failedDownloads.isNotEmpty()
                                val hasSaved = state.downloads.isNotEmpty()

                                if (hasActive) {
                                    item(key = "dl_active_hd") {
                                        Text(
                                            "Downloading (${state.downloadingTracks.size})",
                                            color = AxioColors.Accent,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                                        )
                                    }
                                    itemsIndexed(state.downloadingTracks, key = { _, ad -> "act_${ad.track.id}" }) { _, ad ->
                                        val pct = (ad.progress * 100).toInt().coerceIn(0, 100)
                                        val sizeLabel = if (ad.totalBytes > 0L) {
                                            "${formatBytes(ad.bytesRead)} / ${formatBytes(ad.totalBytes)} • $pct%"
                                        } else if (ad.bytesRead > 0L) {
                                            "${formatBytes(ad.bytesRead)} downloaded…"
                                        } else {
                                            "Preparing…"
                                        }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 20.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(AxioColors.Surface)
                                                .border(0.6.dp, AxioColors.Hairline, RoundedCornerShape(12.dp))
                                                .padding(10.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                AxioImage(
                                                    url = ad.track.coverUrl,
                                                    contentDescription = ad.track.title,
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.size(44.dp)
                                                )
                                                Spacer(Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(ad.track.title, color = AxioColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(sizeLabel, color = AxioColors.TextSecondary, fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"), maxLines = 1)
                                                }
                                                Text("$pct%", color = AxioColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFeatureSettings = "tnum"))
                                            }
                                            Spacer(Modifier.height(8.dp))
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(4.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.White.copy(alpha = 0.14f))
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(ad.progress.coerceIn(0.03f, 1f))
                                                        .height(4.dp)
                                                        .clip(CircleShape)
                                                        .background(AxioColors.Accent)
                                                )
                                            }
                                        }
                                    }
                                }

                                if (hasFailed) {
                                    item(key = "dl_fail_hd") {
                                        Text(
                                            "Failed downloads",
                                            color = Color(0xFFFF7A7A),
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                                        )
                                    }
                                    itemsIndexed(state.failedDownloads, key = { _, fd -> "fail_${fd.track.id}" }) { _, fd ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 20.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color(0xFF281619))
                                                .border(0.6.dp, Color(0xFFFF5C5C).copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                                .padding(10.dp)
                                        ) {
                                            AxioImage(
                                                url = fd.track.coverUrl,
                                                contentDescription = fd.track.title,
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.size(40.dp)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(fd.track.title, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(fd.reason, color = Color(0xFFFF9B9B), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(Color.White.copy(alpha = 0.14f))
                                                    .springClickable(pressedScale = 0.92f) { onRetryDownload(fd.track) }
                                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                            ) {
                                                Text("Retry", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                            IconButton(onClick = { onDismissFailedDownload(fd.track.id) }, modifier = Modifier.size(30.dp)) {
                                                Text("×", color = AxioColors.TextSecondary, fontSize = 18.sp)
                                            }
                                        }
                                    }
                                }

                                if (hasSaved) {
                                    item(key = "dl_meta") {
                                        Text(
                                            "${state.downloads.size} song${if (state.downloads.size == 1) "" else "s"} stored offline • ${formatBytes(totalBytes)}",
                                            color = AxioColors.TextSecondary,
                                            fontSize = 13.sp,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                                        )
                                    }
                                    itemsIndexed(state.downloads, key = { _, r -> "d_${r.track.id}" }) { idx, rec ->
                                        TrackRow(
                                            rec.track,
                                            isOffline = true,
                                            isCurrent = rec.track.id == state.currentTrack?.id,
                                            isPlaying = state.isPlaying,
                                            artworkKey = "lib_d_${rec.track.id}",
                                            onClick = { onPlay(rec.track) },
                                            onRemove = { onDeleteDownload(rec.track.id) },
                                            onMore = { onMore(rec.track) },
                                            modifier = Modifier
                                                .padding(horizontal = 20.dp)
                                                .animateItem()
                                                .staggerEnter(idx, key = rec.track.id)
                                        )
                                    }
                                } else if (!hasActive && !hasFailed) {
                                    item(key = "dl_empty") {
                                        EmptyHint("No offline downloads yet", "Tap ••• on any song to save it for offline listening.")
                                    }
                                }
                            }
                            "Liked" -> {
                                if (state.likes.isEmpty()) {
                                    item(key = "lk_empty") {
                                        EmptyHint("No liked songs yet", "Tap the heart inside the player to build your collection.")
                                    }
                                } else {
                                    item(key = "lk_meta") {
                                        Text(
                                            "${state.likes.size} song${if (state.likes.size == 1) "" else "s"}",
                                            color = AxioColors.TextSecondary,
                                            fontSize = 13.sp,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                                        )
                                    }
                                    itemsIndexed(state.likes, key = { _, t -> "l_${t.id}" }) { idx, t ->
                                        TrackRow(
                                            t,
                                            isOffline = state.downloads.any { it.track.id == t.id },
                                            isCurrent = t.id == state.currentTrack?.id,
                                            isPlaying = state.isPlaying,
                                            downloadProgress = state.downloadProgress[t.id],
                                            artworkKey = "lib_l_${t.id}",
                                            onClick = { onPlay(t) },
                                            onMore = { onMore(t) },
                                            modifier = Modifier
                                                .padding(horizontal = 20.dp)
                                                .animateItem()
                                                .staggerEnter(idx, key = t.id)
                                        )
                                    }
                                }
                            }
                            "Artists" -> {
                                if (libraryArtists.isEmpty()) {
                                    item(key = "ar_empty") {
                                        EmptyHint("No artists yet", "Play a few songs or follow an artist to see them here.")
                                    }
                                } else {
                                    itemsIndexed(libraryArtists, key = { i, a -> "la_${i}_${a.name}" }) { _, ar ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 20.dp)
                                                .height(64.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .springClickable(pressedScale = 0.98f) { onOpenArtist(ar) }
                                                .padding(horizontal = 4.dp)
                                        ) {
                                            AxioImage(
                                                url = ar.avatarUrl,
                                                contentDescription = ar.name,
                                                shape = CircleShape,
                                                modifier = Modifier
                                                    .size(50.dp)
                                                    .border(0.6.dp, AxioColors.HairlineStrong, CircleShape)
                                            )
                                            Spacer(Modifier.width(13.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(ar.name, color = AxioColors.TextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("Artist", color = AxioColors.TextSecondary, fontSize = 12.5.sp)
                                            }
                                            Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                            else -> {
                                // Pinned Spotlight Bento Row: Liked Songs (artwork-tinted) + Offline Downloads
                                item(key = "hero_bento") {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp)
                                    ) {
                                        LikedSpotlightCard(
                                            count = state.likes.size,
                                            coverUrls = state.likes.mapNotNull { it.coverUrl.takeIf(String::isNotBlank) }.distinct().take(4),
                                            tint = likedGlow,
                                            onClick = { activeFilter = "Liked" },
                                            modifier = Modifier.weight(1.42f)
                                        )
                                        OfflineSpotlightCard(
                                            count = state.downloads.size,
                                            activeCount = state.downloadingTracks.size,
                                            bytes = totalBytes,
                                            coverUrl = state.downloads.firstOrNull { it.track.coverUrl.isNotBlank() }?.track?.coverUrl.orEmpty(),
                                            onClick = { activeFilter = "Offline" },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }

                                // Horizontal Artists strip inside All (connects straight to full Artist page)
                                if (filter == "All" && libraryArtists.isNotEmpty()) {
                                    item(key = "lib_artists_hd") {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 2.dp)
                                        ) {
                                            Text("Artists", color = AxioColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, modifier = Modifier.weight(1f))
                                            Text(
                                                "See all",
                                                color = AxioColors.TextSecondary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .springClickable(pressedScale = 0.92f) { activeFilter = "Artists" }
                                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    item(key = "lib_artists_row") {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                            contentPadding = PaddingValues(horizontal = 20.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            itemsIndexed(libraryArtists.take(12), key = { i, a -> "strip_${i}_${a.name}" }) { _, ar ->
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    modifier = Modifier
                                                        .width(72.dp)
                                                        .springClickable(pressedScale = 0.92f) { onOpenArtist(ar) }
                                                ) {
                                                    AxioImage(
                                                        url = ar.avatarUrl,
                                                        contentDescription = ar.name,
                                                        shape = CircleShape,
                                                        modifier = Modifier
                                                            .size(68.dp)
                                                            .border(0.7.dp, AxioColors.HairlineStrong, CircleShape)
                                                    )
                                                    Spacer(Modifier.height(6.dp))
                                                    Text(
                                                        ar.name,
                                                        color = AxioColors.TextPrimary,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        textAlign = TextAlign.Center
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // Playlists section header + Grid / List toggle
                                item(key = "pl_hd") {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp)
                                    ) {
                                        Text(
                                            "Playlists",
                                            color = AxioColors.TextPrimary,
                                            fontSize = 19.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = (-0.3).sp
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            "${visiblePlaylists.size}",
                                            color = AxioColors.TextSecondary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                        Spacer(Modifier.weight(1f))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(AxioColors.SurfaceHigh)
                                                .border(0.6.dp, AxioColors.Hairline, RoundedCornerShape(10.dp))
                                                .padding(2.dp)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(width = 30.dp, height = 26.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(if (gridView) AxioColors.SurfaceRaised else Color.Transparent)
                                                    .springClickable(pressedScale = 0.88f) { gridView = true }
                                            ) {
                                                Icon(AxioIcons.Grid, contentDescription = "Grid view", tint = if (gridView) Color.White else AxioColors.TextSecondary, modifier = Modifier.size(14.dp))
                                            }
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(width = 30.dp, height = 26.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(if (!gridView) AxioColors.SurfaceRaised else Color.Transparent)
                                                    .springClickable(pressedScale = 0.88f) { gridView = false }
                                            ) {
                                                Icon(AxioIcons.Queue, contentDescription = "List view", tint = if (!gridView) Color.White else AxioColors.TextSecondary, modifier = Modifier.size(14.dp))
                                            }
                                        }
                                    }
                                }

                                if (visiblePlaylists.isEmpty()) {
                                    item(key = "pl_empty") {
                                        EmptyHint(
                                            title = if (state.isLoggedIn) "No playlists yet" else "Sign in for your playlists",
                                            subtitle = if (state.isLoggedIn) "Tap + above to create a playlist or pull down to sync." else "Connect your YouTube Music account or tap + to create one locally."
                                        )
                                    }
                                } else if (gridView) {
                                    itemsIndexed(visiblePlaylistRows, key = { _, pair -> "grid_${pair.first().id}" }) { _, pair ->
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 20.dp, vertical = 4.dp)
                                                .animateItem()
                                        ) {
                                            for (pl in pair) {
                                                val mosaicCovers = remember(pl.trackIds, trackCoverLookup) {
                                                    pl.trackIds.mapNotNull { trackCoverLookup[it] }.distinct().take(4)
                                                }
                                                PlaylistGridCard(
                                                    pl = pl,
                                                    subtitle = formatPlaylistSubtitle(pl, state.librarySyncing),
                                                    mosaicCovers = mosaicCovers,
                                                    onClick = { onOpenPlaylist(pl) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                                        }
                                    }
                                } else {
                                    itemsIndexed(visiblePlaylists, key = { _, p -> "list_${p.id}" }) { _, pl ->
                                        PlaylistRow(
                                            title = pl.name,
                                            subtitle = formatPlaylistSubtitle(pl, state.librarySyncing),
                                            modifier = Modifier.padding(horizontal = 20.dp).animateItem(),
                                            coverUrl = pl.coverUrl,
                                            isRemote = pl.isRemote || pl.id.startsWith("VL") || pl.id.startsWith("PL"),
                                            onClick = { onOpenPlaylist(pl) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom fade scrim so text scrolled beneath the floating glass dock stays legible
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(108.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, AxioColors.Bg.copy(alpha = 0.86f))
                    )
                )
        )
    }

    if (newPlaylistOpen) {
        val fieldColors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AxioColors.Accent,
            unfocusedBorderColor = AxioColors.HairlineStrong,
            focusedTextColor = AxioColors.TextPrimary,
            unfocusedTextColor = AxioColors.TextPrimary,
            cursorColor = AxioColors.Accent
        )
        AxioGlassDialog(
            title = "New or Import Playlist",
            onDismissRequest = { newPlaylistOpen = false; playlistName = ""; importUrl = "" },
            confirmLabel = if (importUrl.isNotBlank()) "Import" else "Create",
            confirmEnabled = importUrl.trim().isNotBlank() || playlistName.trim().isNotBlank(),
            onConfirm = {
                if (importUrl.trim().isNotBlank()) {
                    onImportPlaylistUrl(importUrl.trim())
                } else if (playlistName.trim().isNotBlank()) {
                    onCreatePlaylist(playlistName.trim())
                }
                playlistName = ""
                importUrl = ""
                newPlaylistOpen = false
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = playlistName,
                    onValueChange = { playlistName = it },
                    placeholder = { Text("New playlist name", color = AxioColors.TextSecondary) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Or paste a Spotify, Apple Music, YT Music, or SoundCloud link", color = AxioColors.TextSecondary, fontSize = 12.sp)
                OutlinedTextField(
                    value = importUrl,
                    onValueChange = { importUrl = it },
                    placeholder = { Text("https://open.spotify.com/playlist/…", color = AxioColors.TextSecondary, fontSize = 12.5.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private val PlaylistPositiveCountRe = Regex("\\b([1-9][\\d,]*)\\s*(song|track|video|episode)s?\\b", RegexOption.IGNORE_CASE)
private val ZeroCountOnlyRe = Regex("^0\\s*(song|track|video|episode)s?$", RegexOption.IGNORE_CASE)

private fun formatPlaylistSubtitle(pl: LocalPlaylist, syncing: Boolean): String {
    val looksRemote = pl.isRemote || pl.id.startsWith("VL") || pl.id.startsWith("PL") || pl.id.startsWith("RD") || pl.id.startsWith("OLAK")
    if (PlaylistPositiveCountRe.containsMatchIn(pl.subtitle)) return pl.subtitle
    if (pl.trackIds.isNotEmpty()) {
        val count = "${pl.trackIds.size} song${if (pl.trackIds.size == 1) "" else "s"}"
        return if (pl.subtitle.isNotBlank() && !ZeroCountOnlyRe.matches(pl.subtitle.trim())) "$count • ${pl.subtitle}" else count
    }
    if (looksRemote) {
        return when {
            pl.subtitle.isNotBlank() && !ZeroCountOnlyRe.matches(pl.subtitle.trim()) -> pl.subtitle
            syncing -> "Syncing…"
            else -> "Playlist"
        }
    }
    return "0 songs"
}

private val MutedPlaylistSwatches = listOf(
    Pair(Color(0xFF422127), Color(0xFF1F1215)), // deep burgundy
    Pair(Color(0xFF1C3538), Color(0xFF0E1B1D)), // dark slate teal
    Pair(Color(0xFF283424), Color(0xFF141B12)), // muted moss
    Pair(Color(0xFF3E2D1B), Color(0xFF1E160E)), // warm umber
    Pair(Color(0xFF1F2B3D), Color(0xFF111722)), // steel navy
    Pair(Color(0xFF3B2420), Color(0xFF1C1210))  // burnt sienna
)

private fun playlistSwatchFor(name: String): Pair<Color, Color> {
    val idx = (name.hashCode() and 0x7FFFFFFF) % MutedPlaylistSwatches.size
    return MutedPlaylistSwatches[idx]
}

private fun playlistGlyphFor(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "♪"
    val firstCodePoint = trimmed.codePointAt(0)
    return String(Character.toChars(firstCodePoint)).uppercase()
}

@Composable
private fun LikedSpotlightCard(
    count: Int,
    coverUrls: List<String>,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(134.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        tint.copy(alpha = 0.56f),
                        Color(0xFF17131A),
                        AxioColors.Surface
                    )
                )
            )
            .border(0.7.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
            .springClickable(pressedScale = 0.96f, onClick = onClick)
            .padding(14.dp)
    ) {
        // Right-aligned mini cover preview (clean single sleeve)
        if (coverUrls.isNotEmpty()) {
            AxioImage(
                url = coverUrls.first(),
                contentDescription = null,
                shape = RoundedCornerShape(10.dp),
                showFallbackIcon = false,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(56.dp)
                    .border(0.6.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopStart)
                .size(32.dp)
                .clip(CircleShape)
                .background(AxioColors.Accent)
        ) {
            Icon(AxioIcons.HeartFilled, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Column(modifier = Modifier.align(Alignment.BottomStart)) {
            Text("Liked Songs", color = Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp)
            Text(
                "$count song${if (count == 1) "" else "s"}",
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 12.5.sp,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }
    }
}

@Composable
private fun OfflineSpotlightCard(
    count: Int,
    activeCount: Int = 0,
    bytes: Long,
    coverUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(134.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF143136), Color(0xFF0A171A))
                )
            )
            .border(0.7.dp, Color.White.copy(alpha = 0.11f), RoundedCornerShape(18.dp))
            .springClickable(pressedScale = 0.96f, onClick = onClick)
            .padding(14.dp)
    ) {
        if (coverUrl.isNotBlank()) {
            AxioImage(
                url = coverUrl,
                contentDescription = null,
                alpha = 0.18f,
                showFallbackIcon = false,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopStart)
                .size(32.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f))
        ) {
            Icon(AxioIcons.Download, contentDescription = null, tint = Color(0xFF8BE2DC), modifier = Modifier.size(16.dp))
        }
        Column(modifier = Modifier.align(Alignment.BottomStart)) {
            Text("Offline", color = Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp)
            Text(
                when {
                    activeCount > 0 -> "Downloading $activeCount…"
                    count == 0 -> "0 songs"
                    else -> "$count • ${formatBytes(bytes)}"
                },
                color = if (activeCount > 0) Color(0xFF8BE2DC) else Color.White.copy(alpha = 0.72f),
                fontSize = 12.5.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PlaylistPosterTile(
    name: String,
    coverUrl: String,
    modifier: Modifier = Modifier,
    mosaicCovers: List<String> = emptyList(),
    shape: RoundedCornerShape = RoundedCornerShape(14.dp),
    glyphSize: Int = 38
) {
    val (c1, c2) = remember(name) { playlistSwatchFor(name) }
    val glyph = remember(name) { playlistGlyphFor(name) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(c1, c2)))
            .border(0.6.dp, Color.White.copy(alpha = 0.10f), shape)
    ) {
        Text(
            text = glyph,
            color = Color.White.copy(alpha = 0.78f),
            fontSize = glyphSize.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        when {
            mosaicCovers.size >= 4 -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AxioImage(mosaicCovers[0], null, shape = RoundedCornerShape(0.dp), showFallbackIcon = false, modifier = Modifier.weight(1f).fillMaxSize())
                        AxioImage(mosaicCovers[1], null, shape = RoundedCornerShape(0.dp), showFallbackIcon = false, modifier = Modifier.weight(1f).fillMaxSize())
                    }
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AxioImage(mosaicCovers[2], null, shape = RoundedCornerShape(0.dp), showFallbackIcon = false, modifier = Modifier.weight(1f).fillMaxSize())
                        AxioImage(mosaicCovers[3], null, shape = RoundedCornerShape(0.dp), showFallbackIcon = false, modifier = Modifier.weight(1f).fillMaxSize())
                    }
                }
            }
            coverUrl.isNotBlank() -> {
                AxioImage(
                    url = coverUrl,
                    contentDescription = name,
                    shape = shape,
                    showFallbackIcon = false,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun PlaylistGridCard(
    pl: LocalPlaylist,
    subtitle: String,
    mosaicCovers: List<String> = emptyList(),
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .springClickable(pressedScale = 0.96f, onClick = onClick)
    ) {
        PlaylistPosterTile(
            name = pl.name,
            coverUrl = pl.coverUrl,
            mosaicCovers = mosaicCovers,
            shape = RoundedCornerShape(14.dp),
            glyphSize = 46,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
        )
        Spacer(Modifier.height(7.dp))
        Text(
            pl.name,
            color = AxioColors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            subtitle,
            color = AxioColors.TextSecondary,
            fontSize = 12.sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun PlaylistRow(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    coverUrl: String = "",
    isRemote: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(AxioColors.Surface.copy(alpha = 0.72f))
            .border(0.5.dp, AxioColors.Hairline, RoundedCornerShape(14.dp))
            .springClickable(pressedScale = 0.985f, onClick = onClick)
            .padding(horizontal = 10.dp)
    ) {
        PlaylistPosterTile(
            name = title,
            coverUrl = coverUrl,
            shape = RoundedCornerShape(10.dp),
            glyphSize = 22,
            modifier = Modifier.size(54.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = AxioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                if (isRemote && !subtitle.contains("YouTube", true)) "$subtitle • YouTube" else subtitle,
                color = AxioColors.TextSecondary,
                fontSize = 12.5.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
    onSelectCategory: (SearchCategory) -> Unit = {},
    onSubmitQuery: (String) -> Unit = {},
    onRemoveRecentQuery: (String) -> Unit = {},
    onClearRecentQueries: () -> Unit = {},
    onClearSearchedTracks: () -> Unit = {},
    onPlay: (Track) -> Unit,
    onOpenAlbum: (HomeShelfItem) -> Unit = {},
    onOpenPlaylist: (HomeShelfItem) -> Unit = {},
    onOpenArtist: (ArtistItem) -> Unit = {},
    onMore: (Track) -> Unit
) {
    BackHandler(enabled = query.isNotEmpty()) { onQueryChange("") }
    val activeCat = state.searchCategory
    val browseTopics = remember {
        listOf(
            "Hindi Hits" to Color(0xFF4A301C),   // Saffron Umber
            "Hip-Hop" to Color(0xFF1D2A38),      // Slate Steel
            "Punjabi" to Color(0xFF4D2B1F),      // Burnished Copper
            "Lo-Fi Chill" to Color(0xFF1D352E),  // Pine Moss
            "Pop" to Color(0xFF47222D),          // Muted Claret
            "Late Night" to Color(0xFF162B31)    // Ink Teal
        )
    }
    val browseCovers = remember(state.quickPicks, state.homeShelves, state.exploreTracks) {
        buildList {
            state.quickPicks.forEach { if (it.coverUrl.isNotBlank()) add(it.coverUrl) }
            state.exploreTracks.forEach { if (it.coverUrl.isNotBlank()) add(it.coverUrl) }
            state.homeShelves.flatMap { it.items }.forEach { if (it.coverUrl.isNotBlank()) add(it.coverUrl) }
        }.distinct()
    }

    Box(modifier = Modifier.fillMaxSize().background(AxioColors.Bg)) {
        Column(modifier = Modifier.fillMaxSize().padding(top = 14.dp)) {
            Text(
                "Search",
                color = AxioColors.TextPrimary,
                fontSize = 33.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.7).sp,
                modifier = Modifier.padding(horizontal = 20.dp).staggerEnter(0)
            )
            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .staggerEnter(1)
                    .height(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(AxioColors.SurfaceHigh)
                    .border(0.6.dp, AxioColors.HairlineStrong, RoundedCornerShape(14.dp))
                    .padding(horizontal = 13.dp)
            ) {
                Icon(AxioIcons.Search, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(9.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text("Songs, videos, albums, artists", color = AxioColors.TextSecondary, fontSize = 15.5.sp)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSubmitQuery(query) }),
                        textStyle = TextStyle(color = AxioColors.TextPrimary, fontSize = 15.5.sp),
                        cursorBrush = SolidColor(AxioColors.Accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .springClickable(pressedScale = 0.86f) { onQueryChange("") }
                    ) {
                        androidx.compose.foundation.Canvas(modifier = Modifier.size(9.dp)) {
                            val s = 1.6.dp.toPx()
                            drawLine(Color(0xFFF2EFE9), Offset(0f, 0f), Offset(size.width, size.height), strokeWidth = s, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                            drawLine(Color(0xFFF2EFE9), Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = s, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        }
                    }
                }
            }

            if (query.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    itemsIndexed(SearchCategory.entries, key = { _, c -> c.name }) { _, cat ->
                        val active = activeCat == cat
                        val bg by animateColorAsState(if (active) Color.White else AxioColors.SurfaceHigh, tween(180), label = "srchCatBg")
                        val fg by animateColorAsState(if (active) Color.Black else AxioColors.TextPrimary, tween(180), label = "srchCatFg")
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(32.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(bg)
                                .border(0.6.dp, if (active) Color.Transparent else AxioColors.Hairline, RoundedCornerShape(16.dp))
                                .springClickable(pressedScale = 0.92f) { onSelectCategory(cat) }
                                .padding(horizontal = 14.dp)
                        ) {
                            Text(cat.label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            AnimatedContent(
                targetState = Triple(state.isSearching, query.isBlank(), activeCat),
                transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(130))) },
                label = "searchState",
                modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()
            ) { (loading, isEmptyQuery, cat) ->
                when {
                    loading -> Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AxioColors.Accent, strokeWidth = 2.5.dp)
                    }
                    isEmptyQuery -> {
                        LazyColumn(
                            contentPadding = PaddingValues(top = 2.dp, bottom = 180.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (state.recentSearches.isNotEmpty()) {
                                item(key = "rs_hd") {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)
                                    ) {
                                        Text("Recent searches", color = AxioColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        Text(
                                            "Clear",
                                            color = AxioColors.TextSecondary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .springClickable(pressedScale = 0.92f, onClick = onClearRecentQueries)
                                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                itemsIndexed(state.recentSearches.take(6), key = { _, q -> "rq_$q" }) { _, rq ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp)
                                            .height(42.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .springClickable(pressedScale = 0.985f) {
                                                onQueryChange(rq)
                                                onSubmitQuery(rq)
                                            }
                                            .padding(horizontal = 4.dp)
                                    ) {
                                        Icon(AxioIcons.Search, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(12.dp))
                                        Text(rq, color = AxioColors.TextPrimary, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.size(28.dp).clip(CircleShape).clickable { onRemoveRecentQuery(rq) }
                                        ) {
                                            Text("×", color = AxioColors.TextSecondary, fontSize = 17.sp)
                                        }
                                    }
                                }
                                item(key = "rs_sp") { Spacer(Modifier.height(10.dp)) }
                            }

                            if (state.recentSearchedTracks.isNotEmpty()) {
                                item(key = "rst_hd") {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            "Searched songs",
                                            color = AxioColors.TextPrimary,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            "Clear",
                                            color = AxioColors.TextSecondary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .springClickable(pressedScale = 0.92f, onClick = onClearSearchedTracks)
                                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                itemsIndexed(state.recentSearchedTracks.take(12), key = { _, t -> "sst_${t.id}" }) { idx, tr ->
                                    TrackRow(
                                        tr,
                                        isOffline = state.downloads.any { it.track.id == tr.id },
                                        isCurrent = tr.id == state.currentTrack?.id,
                                        isPlaying = state.isPlaying,
                                        artworkKey = "srec_${tr.id}",
                                        onClick = { onPlay(tr) },
                                        onMore = { onMore(tr) },
                                        modifier = Modifier.padding(horizontal = 20.dp).animateItem().staggerEnter(idx.coerceAtMost(6), key = tr.id)
                                    )
                                }
                            } else if (state.recentSearches.isEmpty()) {
                                item(key = "sr_empty") {
                                    Text(
                                        "Songs and queries you search for will show up here.",
                                        color = AxioColors.TextSecondary,
                                        fontSize = 13.5.sp,
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                                    )
                                }
                            }

                            item(key = "br_hd") {
                                Text(
                                    "Browse",
                                    color = AxioColors.TextPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp)
                                )
                            }
                            itemsIndexed(browseTopics.chunked(2), key = { i, _ -> "bt_$i" }) { rowIdx, pair ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 3.dp)
                                ) {
                                    pair.forEachIndexed { colIdx, (label, col) ->
                                        val artUrl = browseCovers.getOrNull((rowIdx * 2 + colIdx) % browseCovers.size.coerceAtLeast(1)).orEmpty()
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(74.dp)
                                                .clip(RoundedCornerShape(15.dp))
                                                .background(Brush.linearGradient(listOf(col, Color(0xFF101015))))
                                                .border(0.6.dp, Color.White.copy(alpha = 0.11f), RoundedCornerShape(15.dp))
                                                .springClickable(pressedScale = 0.96f) {
                                                    onQueryChange(label)
                                                    onSubmitQuery(label)
                                                }
                                        ) {
                                            if (artUrl.isNotBlank()) {
                                                AxioImage(
                                                    url = artUrl,
                                                    contentDescription = null,
                                                    shape = RoundedCornerShape(8.dp),
                                                    showFallbackIcon = false,
                                                    alpha = 0.84f,
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .size(48.dp)
                                                        .graphicsLayer {
                                                            rotationZ = 14f
                                                            translationX = 8f
                                                            translationY = 8f
                                                        }
                                                        .border(0.5.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(8.dp))
                                                )
                                            }
                                            Text(
                                                label,
                                                color = Color(0xFFF5F1EA),
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = (-0.2).sp,
                                                maxLines = 1,
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(start = 13.dp, top = 12.dp, end = 48.dp)
                                            )
                                        }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    cat == SearchCategory.VIDEOS -> {
                        if (state.searchVideos.isEmpty()) {
                            Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                                Text("No videos found", color = AxioColors.TextSecondary, fontSize = 15.sp)
                            }
                        } else {
                            LazyColumn(contentPadding = PaddingValues(bottom = 180.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                                itemsIndexed(state.searchVideos, key = { _, v -> "sv_${v.id}" }) { _, vid ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .springClickable(pressedScale = 0.98f) {
                                                onSubmitQuery(query)
                                                onPlay(vid)
                                            }
                                            .padding(vertical = 4.dp)
                                    ) {
                                        AxioImage(
                                            url = vid.coverUrl,
                                            contentDescription = vid.title,
                                            shape = RoundedCornerShape(9.dp),
                                            modifier = Modifier.width(116.dp).height(66.dp)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(vid.title, color = AxioColors.TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                if (vid.durationMs > 0L) "${vid.artist} • ${formatTime(vid.durationMs)}" else vid.artist,
                                                color = AxioColors.TextSecondary,
                                                fontSize = 12.sp,
                                                style = TextStyle(fontFeatureSettings = "tnum"),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    cat == SearchCategory.ALBUMS -> {
                        SearchCollectionList(
                            items = state.searchAlbums,
                            emptyLabel = "No albums found",
                            onClick = {
                                onSubmitQuery(query)
                                onOpenAlbum(it)
                            }
                        )
                    }
                    cat == SearchCategory.PLAYLISTS -> {
                        SearchCollectionList(
                            items = state.searchPlaylists,
                            emptyLabel = "No playlists found",
                            onClick = {
                                onSubmitQuery(query)
                                onOpenPlaylist(it)
                            }
                        )
                    }
                    cat == SearchCategory.ARTISTS -> {
                        if (state.searchArtists.isEmpty()) {
                            Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                                Text("No artists found", color = AxioColors.TextSecondary, fontSize = 15.sp)
                            }
                        } else {
                            LazyColumn(contentPadding = PaddingValues(bottom = 180.dp), modifier = Modifier.fillMaxSize()) {
                                itemsIndexed(state.searchArtists, key = { i, a -> "sa_${i}_${a.name}" }) { _, ar ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp)
                                            .height(66.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .springClickable(pressedScale = 0.98f) {
                                                onSubmitQuery(query)
                                                onOpenArtist(ar)
                                            }
                                            .padding(horizontal = 4.dp)
                                    ) {
                                        AxioImage(
                                            url = ar.avatarUrl,
                                            contentDescription = ar.name,
                                            shape = CircleShape,
                                            modifier = Modifier.size(50.dp).border(0.6.dp, AxioColors.HairlineStrong, CircleShape)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(ar.name, color = AxioColors.TextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("Artist", color = AxioColors.TextSecondary, fontSize = 12.5.sp)
                                        }
                                        Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                    state.searchResults.isEmpty() -> {
                        Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                            Text("No songs found", color = AxioColors.TextSecondary, fontSize = 15.sp)
                        }
                    }
                    else -> {
                        LazyColumn(contentPadding = PaddingValues(bottom = 180.dp), modifier = Modifier.fillMaxSize()) {
                            itemsIndexed(state.searchResults, key = { _, t -> "s_${t.id}" }) { idx, track ->
                                TrackRow(
                                    track = track,
                                    isOffline = state.downloads.any { it.track.id == track.id },
                                    isCurrent = track.id == state.currentTrack?.id,
                                    isPlaying = state.isPlaying,
                                    downloadProgress = state.downloadProgress[track.id],
                                    artworkKey = "search_${track.id}",
                                    trailingText = if (track.durationMs > 0L) formatTime(track.durationMs) else null,
                                    onClick = {
                                        onSubmitQuery(query)
                                        onPlay(track)
                                    },
                                    onMore = { onMore(track) },
                                    modifier = Modifier.padding(horizontal = 20.dp).animateItem().staggerEnter(idx.coerceAtMost(6), key = "s_${track.id}")
                                )
                            }
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(100.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, AxioColors.Bg.copy(alpha = 0.84f))))
        )
    }
}

@Composable
private fun SearchCollectionList(
    items: List<HomeShelfItem>,
    emptyLabel: String,
    onClick: (HomeShelfItem) -> Unit
) {
    if (items.isEmpty()) {
        Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
            Text(emptyLabel, color = AxioColors.TextSecondary, fontSize = 15.sp)
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 180.dp), modifier = Modifier.fillMaxSize()) {
        itemsIndexed(items, key = { _, it -> "sc_${it.id}" }) { _, item ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .height(70.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .springClickable(pressedScale = 0.985f) { onClick(item) }
                    .padding(horizontal = 4.dp)
            ) {
                PlaylistPosterTile(
                    name = item.title,
                    coverUrl = item.coverUrl,
                    shape = RoundedCornerShape(10.dp),
                    glyphSize = 22,
                    modifier = Modifier.size(54.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.title, color = AxioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (item.subtitle.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(item.subtitle, color = AxioColors.TextSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(18.dp))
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
