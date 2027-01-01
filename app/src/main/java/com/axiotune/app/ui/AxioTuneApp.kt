package com.axiotune.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axiotune.app.model.AppTab
import com.axiotune.app.model.HomeItemKind
import com.axiotune.app.model.HomeShelfItem
import com.axiotune.app.model.LocalPlaylist
import com.axiotune.app.model.SeeAllRequest
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerController
import com.axiotune.app.ui.components.AxioGlassDock
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.BackdropBlurSource
import com.axiotune.app.ui.components.BottomScrollEdgeFade
import com.axiotune.app.ui.components.FrostedGlassBox
import com.axiotune.app.ui.components.LocalGlassConfig
import com.axiotune.app.ui.components.LocalMotionConfig
import com.axiotune.app.ui.components.LocalPlayerDock
import com.axiotune.app.ui.components.ProvideBackdropBlur
import com.axiotune.app.ui.components.TrackRow
import com.axiotune.app.ui.components.rememberBackdropBlurState
import com.axiotune.app.ui.components.rememberPlayerDock
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.components.toGlassConfig
import com.axiotune.app.ui.components.toMotionConfig
import com.axiotune.app.ui.screens.CollectionDetailScreen
import com.axiotune.app.ui.screens.DetailPageState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.axiotune.app.ui.screens.ExploreScreen
import com.axiotune.app.ui.screens.FullPlayerOverlay
import com.axiotune.app.ui.screens.GoogleLoginDialog
import com.axiotune.app.ui.screens.HomeScreen
import com.axiotune.app.ui.screens.LibraryScreen
import com.axiotune.app.ui.screens.MiniPlayerPill
import com.axiotune.app.ui.screens.QueueSheet
import com.axiotune.app.ui.screens.SearchScreen
import com.axiotune.app.ui.screens.SeeAllOverlay
import com.axiotune.app.ui.screens.SettingsScreen
import com.axiotune.app.ui.screens.TrackActionsDialog
import com.axiotune.app.ui.screens.UpdateDialog
import com.axiotune.app.ui.theme.AxioColors

@Composable
fun AxioTuneApp(
    controller: PlayerController,
    pendingDeepLink: DeepLinkTarget? = null,
    onConsumeDeepLink: () -> Unit = {}
) {
    val state by controller.state.collectAsState()
    val dock = rememberPlayerDock()
    val appBlurState = rememberBackdropBlurState()
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var lastPausedMs by remember { mutableLongStateOf(0L) }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> lastPausedMs = System.currentTimeMillis()
                Lifecycle.Event.ON_RESUME -> {
                    val awayMs = if (lastPausedMs > 0L) System.currentTimeMillis() - lastPausedMs else 0L
                    if (awayMs >= 3 * 60_000L) {
                        controller.loadInitialHome(refresh = true, silent = true)
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    var activeTab by remember { mutableStateOf(AppTab.HOME) }
    val tabHistory = remember { mutableStateListOf<AppTab>() }
    var seeAllRequest by remember { mutableStateOf<SeeAllRequest?>(null) }
    var playerOpen by remember { mutableStateOf(false) }
    var isDraggingMiniOpen by remember { mutableStateOf(false) }
    val playerOpenFraction = remember { Animatable(0f, visibilityThreshold = 0.001f) }
    var playerSettleVelocity by remember { mutableFloatStateOf(0f) }
    var returnToPlayerAfterDetail by remember { mutableStateOf(false) }
    var lyricsOpen by remember { mutableStateOf(false) }
    var inlineQueueOpen by remember { mutableStateOf(false) }
    var modalQueueOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var loginOpen by remember { mutableStateOf(false) }
    var menuTrack by remember { mutableStateOf<Track?>(null) }
    val detailStack = remember { mutableStateListOf<DetailPageState>() }
    val detailPage = detailStack.lastOrNull()
    var nextDetailPageId by remember { mutableLongStateOf(1L) }
    var lastDetailStackSize by remember { mutableIntStateOf(0) }
    var detailPushForward by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    val detailJobs = remember { mutableMapOf<String, Job>() }

    fun navigateToTab(tab: AppTab) {
        returnToPlayerAfterDetail = false
        detailJobs.values.forEach { it.cancel() }
        detailJobs.clear()
        detailStack.clear()
        seeAllRequest = null
        if (tab == activeTab) return
        if (tab == AppTab.HOME) {
            tabHistory.clear()
        } else {
            tabHistory.remove(tab)
            if (tabHistory.lastOrNull() != activeTab) {
                tabHistory.add(activeTab)
            }
        }
        activeTab = tab
    }

    fun closeDetailPage() {
        val popped = detailStack.lastOrNull()
        if (popped != null) {
            detailPushForward = false
            detailJobs.remove("${popped.kind}_${popped.playlistId}_${popped.title}")?.cancel()
            detailStack.removeAt(detailStack.lastIndex)
            lastDetailStackSize = detailStack.size
        }
        if (detailStack.isEmpty() && returnToPlayerAfterDetail) {
            returnToPlayerAfterDetail = false
            playerOpen = true
        }
    }

    fun pushDetailPage(page: DetailPageState): Int {
        detailPushForward = true
        val id = nextDetailPageId++
        detailStack.add(page.copy(pageId = id))
        lastDetailStackSize = detailStack.size
        return detailStack.lastIndex
    }

    fun updateDetailAt(index: Int, page: DetailPageState) {
        if (index in detailStack.indices) {
            val stableId = detailStack[index].pageId
            detailStack[index] = page.copy(pageId = stableId)
        }
    }

    fun trackDetailJob(key: String, job: Job) {
        detailJobs[key]?.cancel()
        detailJobs[key] = job
        job.invokeOnCompletion {
            if (detailJobs[key] === job) detailJobs.remove(key)
        }
    }

    val glassCfg = remember(state.settings) { state.settings.toGlassConfig() }
    val motionCfg = remember(state.settings) { state.settings.toMotionConfig() }
    val downloadedIds = remember(state.downloads) { state.downloads.map { it.track.id }.toSet() }
    // Allow adding songs to ALL manageable playlists (local + remote YouTube Music), excluding read-only stubs.
    val manageablePlaylists = remember(state.playlists) {
        state.playlists.filterNot { it.id == "LM" || it.id == "VLLM" || it.id == "SE" || it.id == "VLSE" }
    }

    fun openTrack(track: Track) {
        returnToPlayerAfterDetail = false
        controller.playTrack(track)
        lyricsOpen = false
        inlineQueueOpen = false
        playerOpen = true
    }

    fun openArtistCollection(artistName: String, avatarUrl: String = "", browseId: String = "") {
        if (playerOpen) returnToPlayerAfterDetail = true
        playerOpen = false
        lyricsOpen = false
        inlineQueueOpen = false
        val clean = artistName.substringBefore(",").trim()
        val idx = pushDetailPage(DetailPageState(kind = "ARTIST", title = clean, coverUrl = avatarUrl, loading = true))
        val key = "ARTIST__$clean"
        val job = scope.launch {
            val full = controller.loadFullArtistPage(clean, browseId, avatarUrl)
            updateDetailAt(
                idx,
                DetailPageState(
                    kind = "ARTIST",
                    title = full.name.ifBlank { clean },
                    subtitle = full.monthlyAudience.ifBlank { full.subscribers.ifBlank { "Artist" } },
                    coverUrl = full.bannerUrl.ifBlank { avatarUrl }.ifBlank { full.topSongs.firstOrNull()?.coverUrl.orEmpty() },
                    tracks = full.topSongs,
                    loading = false,
                    artistData = full
                )
            )
        }
        trackDetailJob(key, job)
    }

    fun openAlbumByBrowseId(browseId: String, title: String, subtitle: String, coverUrl: String) {
        if (playerOpen) returnToPlayerAfterDetail = true
        playerOpen = false
        lyricsOpen = false
        inlineQueueOpen = false
        val idx = pushDetailPage(DetailPageState(kind = "ALBUM", title = title, subtitle = subtitle, coverUrl = coverUrl, loading = true))
        val key = "ALBUM__$title"
        val job = scope.launch {
            val (albTitle, tracks) = controller.loadAlbumByBrowseId(browseId, title)
            updateDetailAt(
                idx,
                DetailPageState(
                    kind = "ALBUM",
                    title = albTitle.ifBlank { title },
                    subtitle = subtitle,
                    coverUrl = coverUrl.ifBlank { tracks.firstOrNull()?.coverUrl.orEmpty() },
                    tracks = tracks,
                    loading = false
                )
            )
        }
        trackDetailJob(key, job)
    }

    fun openAlbumCollection(track: Track) {
        if (playerOpen) returnToPlayerAfterDetail = true
        playerOpen = false
        lyricsOpen = false
        inlineQueueOpen = false
        val idx = pushDetailPage(DetailPageState(kind = "ALBUM", title = track.title, subtitle = track.artist, coverUrl = track.coverUrl, loading = true))
        val key = "ALBUM__${track.title}"
        val job = scope.launch {
            val (title, tracks) = controller.loadAlbumTracks(track)
            updateDetailAt(
                idx,
                DetailPageState(
                    kind = "ALBUM",
                    title = title.ifBlank { track.title },
                    subtitle = track.artist,
                    coverUrl = tracks.firstOrNull()?.coverUrl.orEmpty().ifBlank { track.coverUrl },
                    tracks = tracks,
                    loading = false
                )
            )
        }
        trackDetailJob(key, job)
    }

    fun openPlaylistCollection(pl: LocalPlaylist) {
        if (playerOpen) returnToPlayerAfterDetail = true
        playerOpen = false
        lyricsOpen = false
        inlineQueueOpen = false
        val idx = pushDetailPage(
            DetailPageState(
                kind = "PLAYLIST",
                title = pl.name,
                subtitle = pl.subtitle.ifBlank { if (pl.isRemote) "Playlist" else "Local playlist" },
                coverUrl = pl.coverUrl,
                loading = true,
                playlistId = pl.id,
                isLocalPlaylist = !pl.isRemote
            )
        )
        val key = "PLAYLIST_${pl.id}_${pl.name}"
        val job = scope.launch {
            val tracks = controller.loadPlaylistTracks(pl)
            val resolvedSub = if (tracks.isNotEmpty()) {
                "${tracks.size} song${if (tracks.size == 1) "" else "s"}"
            } else {
                pl.subtitle.ifBlank { if (pl.isRemote) "Playlist" else "0 songs" }
            }
            updateDetailAt(
                idx,
                DetailPageState(
                    kind = "PLAYLIST",
                    title = pl.name,
                    subtitle = resolvedSub,
                    coverUrl = pl.coverUrl.ifBlank { tracks.firstOrNull()?.coverUrl.orEmpty() },
                    tracks = tracks,
                    loading = false,
                    playlistId = pl.id,
                    isLocalPlaylist = !pl.isRemote
                )
            )
        }
        trackDetailJob(key, job)
    }

    LaunchedEffect(playerOpen, lyricsOpen) {
        controller.setPlayerOverlayActive(playerOpen || lyricsOpen)
    }

    LaunchedEffect(pendingDeepLink) {
        val target = pendingDeepLink ?: return@LaunchedEffect
        onConsumeDeepLink()
        when (target) {
            is DeepLinkTarget.Song -> {
                controller.showToast("Opening track from link…")
                val found = controller.resolveTrackById(target.videoId)
                if (found != null) {
                    openTrack(found)
                } else {
                    openTrack(Track(id = target.videoId, title = "YouTube Track", artist = "YouTube Music", coverUrl = ""))
                }
            }
            is DeepLinkTarget.Playlist -> {
                openPlaylistCollection(
                    LocalPlaylist(id = target.playlistId, name = "Playlist", isRemote = true, subtitle = "Playlist")
                )
            }
            is DeepLinkTarget.Album -> {
                openAlbumByBrowseId(target.browseId, "Album", "Album", "")
            }
            is DeepLinkTarget.Artist -> {
                openArtistCollection("Artist", "", target.browseId)
            }
        }
    }

    fun openHomeShelfItem(item: HomeShelfItem) {
        when (item.kind) {
            HomeItemKind.SONG -> openTrack(item.toTrack())
            HomeItemKind.ARTIST -> openArtistCollection(item.title, item.coverUrl, item.browseId)
            HomeItemKind.ALBUM -> openAlbumByBrowseId(item.browseId, item.title, item.subtitle, item.coverUrl)
            HomeItemKind.PLAYLIST, HomeItemKind.MIX -> {
                val id = item.browseId.ifBlank { item.playlistId }
                openPlaylistCollection(
                    LocalPlaylist(
                        id = id,
                        name = item.title,
                        coverUrl = item.coverUrl,
                        subtitle = item.subtitle,
                        isRemote = true
                    )
                )
            }
        }
    }

    // Lowest-priority Back handler: step back through visited tabs before exiting the app.
    BackHandler(enabled = tabHistory.isNotEmpty() || activeTab != AppTab.HOME) {
        activeTab = tabHistory.removeLastOrNull() ?: AppTab.HOME
    }

    CompositionLocalProvider(
        LocalPlayerDock provides dock,
        LocalGlassConfig provides glassCfg,
        LocalMotionConfig provides motionCfg
    ) {
        ProvideBackdropBlur(appBlurState) {
        Box(modifier = Modifier.fillMaxSize().background(AxioColors.Bg)) {
            BackdropBlurSource(
                state = appBlurState,
                modifier = Modifier.fillMaxSize()
            ) {
            val anySubpageOpen = detailPage != null || seeAllRequest != null || settingsOpen || modalQueueOpen || loginOpen
            val baseRecessScale by animateFloatAsState(
                targetValue = if (anySubpageOpen && !motionCfg.reduceMotion) 0.945f else 1f,
                animationSpec = tween(motionCfg.durationMs(340), easing = AxioMotion.CollapseEase),
                label = "baseRecessScale"
            )
            val baseRecessDim by animateFloatAsState(
                targetValue = if (anySubpageOpen) 0.44f else 0f,
                animationSpec = tween(motionCfg.durationMs(300), easing = AxioMotion.CollapseEase),
                label = "baseRecessDim"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = baseRecessScale
                        scaleY = baseRecessScale
                    }
            ) {
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                        val enterMs = motionCfg.durationMs(300)
                        val exitMs = motionCfg.durationMs(220)
                        if (motionCfg.reduceMotion) {
                            fadeIn(tween(120)).togetherWith(fadeOut(tween(100)))
                        } else {
                            (fadeIn(tween(enterMs, easing = AxioMotion.EaseOut)) +
                                scaleIn(tween(enterMs, easing = AxioMotion.CollapseEase), initialScale = 0.968f) +
                                slideInHorizontally(tween(enterMs, easing = AxioMotion.CollapseEase)) { dir * it / 8 })
                                .togetherWith(
                                    fadeOut(tween(exitMs, easing = AxioMotion.EaseIn)) +
                                        scaleOut(tween(exitMs, easing = AxioMotion.CollapseEase), targetScale = 0.978f) +
                                        slideOutHorizontally(tween(exitMs, easing = AxioMotion.CollapseEase)) { -dir * it / 10 }
                                )
                        }
                    },
                    label = "mainTab",
                    modifier = Modifier.fillMaxSize().statusBarsPadding()
                ) { tab ->
                when (tab) {
                    AppTab.HOME -> HomeScreen(
                        state = state,
                        moods = controller.moods,
                        onPlay = { openTrack(it) },
                        onPlayMix = { mix ->
                            controller.playMix(mix)
                            lyricsOpen = false
                            inlineQueueOpen = false
                            playerOpen = true
                        },
                        onShelfItemClick = { openHomeShelfItem(it) },
                        onOpenArtist = { openArtistCollection(it.name, it.avatarUrl, it.browseId) },
                        onMore = { menuTrack = it },
                        onOpenSettings = { controller.refreshAudioCacheStats(); settingsOpen = true },
                        onOpenSearch = { navigateToTab(AppTab.SEARCH) },
                        onSeeAll = { seeAllRequest = it },
                        onMoodClick = { controller.loadMood(it); navigateToTab(AppTab.EXPLORE) },
                        onRefresh = { controller.loadInitialHome(refresh = true) },
                        onCheckUpdates = { controller.checkForUpdates(silent = false) }
                    )
                    AppTab.EXPLORE -> ExploreScreen(
                        state = state,
                        moods = controller.moods,
                        onMoodClick = { controller.loadMood(it) },
                        onPlay = { openTrack(it) },
                        onMore = { menuTrack = it }
                    )
                    AppTab.LIBRARY -> LibraryScreen(
                        state = state,
                        onPlay = { openTrack(it) },
                        onOpenPlaylist = { openPlaylistCollection(it) },
                        onOpenArtist = { openArtistCollection(it.name, it.avatarUrl, it.browseId) },
                        onMore = { menuTrack = it },
                        onDeleteDownload = { controller.deleteDownload(it) },
                        onRetryDownload = { controller.downloadTrack(it) },
                        onDismissFailedDownload = { controller.dismissFailedDownload(it) },
                        onCreatePlaylist = { controller.createPlaylist(it) },
                        onImportPlaylistUrl = { url -> controller.importPlaylistFromUrl(url) { pl -> openPlaylistCollection(pl) } },
                        onSyncLibrary = { controller.syncLibrary() },
                        onOpenLogin = { loginOpen = true }
                    )
                    AppTab.SEARCH -> SearchScreen(
                        state = state,
                        query = searchQuery,
                        onQueryChange = { q ->
                            searchQuery = q
                            if (controller.extractPlaylistIdFromUrl(q) != null) {
                                controller.importPlaylistFromUrl(q) { pl -> openPlaylistCollection(pl) }
                                searchQuery = ""
                                controller.search("")
                            } else {
                                controller.search(q)
                            }
                        },
                        onSelectCategory = { cat -> controller.search(searchQuery, cat) },
                        onSubmitQuery = { q -> controller.recordSearchQuery(q) },
                        onRemoveRecentQuery = { q -> controller.removeSearchQuery(q) },
                        onClearRecentQueries = { controller.clearRecentSearches() },
                        onClearSearchedTracks = { controller.clearSearchedTracks() },
                        onPlay = { tr ->
                            if (searchQuery.isNotBlank()) {
                                controller.recordSearchQuery(searchQuery)
                                controller.recordSearchedTrack(tr)
                            }
                            openTrack(tr)
                        },
                        onOpenAlbum = { item -> openAlbumByBrowseId(item.browseId, item.title, item.subtitle, item.coverUrl) },
                        onOpenPlaylist = { item ->
                            openPlaylistCollection(
                                LocalPlaylist(
                                    id = item.browseId.ifBlank { item.playlistId },
                                    name = item.title,
                                    coverUrl = item.coverUrl,
                                    subtitle = item.subtitle,
                                    isRemote = true
                                )
                            )
                        },
                        onOpenArtist = { ar -> openArtistCollection(ar.name, ar.avatarUrl, ar.browseId) },
                        onMore = { menuTrack = it }
                    )
                }
            }
                if (baseRecessDim > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = baseRecessDim))
                    )
                }
            }

            SeeAllOverlay(
                request = seeAllRequest,
                state = state,
                moods = controller.moods,
                onBack = { seeAllRequest = null },
                onPlay = { openTrack(it) },
                onPlayMix = { mix ->
                    controller.playMix(mix)
                    lyricsOpen = false
                    inlineQueueOpen = false
                    playerOpen = true
                },
                onShelfItemClick = { openHomeShelfItem(it) },
                onOpenArtist = { openArtistCollection(it.name, it.avatarUrl, it.browseId) },
                onMore = { menuTrack = it },
                onMoodClick = { controller.loadMood(it); navigateToTab(AppTab.EXPLORE) }
            )

            // Kept INSIDE BackdropBlurSource (with zero FrostedGlassBox children) so MiniPlayerPill
            // and AxioGlassDock stay visible and refract live Artist/Album/Playlist artwork.
            // Keyed on stable pageId so track loads update in place while pushes/pops animate smoothly.
            AnimatedContent(
                targetState = detailPage,
                contentKey = { it?.pageId ?: -1L },
                transitionSpec = {
                    val enterMs = motionCfg.durationMs(360)
                    val exitMs = motionCfg.durationMs(290)
                    val forward = detailPushForward || (initialState == null && targetState != null)
                    when {
                        motionCfg.reduceMotion -> fadeIn(tween(120)).togetherWith(fadeOut(tween(100)))
                        targetState != null && initialState == null -> {
                            (slideInHorizontally(tween(enterMs, easing = AxioMotion.CollapseEase)) { it } +
                                fadeIn(tween(motionCfg.durationMs(220), easing = AxioMotion.EaseOut)))
                                .togetherWith(fadeOut(tween(100)))
                        }
                        targetState == null && initialState != null -> {
                            fadeIn(tween(100))
                                .togetherWith(
                                    slideOutHorizontally(tween(exitMs, easing = AxioMotion.CollapseEase)) { it } +
                                        fadeOut(tween(motionCfg.durationMs(220), easing = AxioMotion.EaseIn))
                                )
                        }
                        forward -> {
                            (slideInHorizontally(tween(enterMs, easing = AxioMotion.CollapseEase)) { it } +
                                fadeIn(tween(motionCfg.durationMs(200), easing = AxioMotion.EaseOut)))
                                .togetherWith(
                                    slideOutHorizontally(tween(exitMs, easing = AxioMotion.CollapseEase)) { -it / 4 } +
                                        scaleOut(tween(exitMs, easing = AxioMotion.CollapseEase), targetScale = 0.955f) +
                                        fadeOut(tween(motionCfg.durationMs(220), easing = AxioMotion.EaseIn))
                                )
                        }
                        else -> {
                            (slideInHorizontally(tween(enterMs, easing = AxioMotion.CollapseEase)) { -it / 4 } +
                                scaleIn(tween(enterMs, easing = AxioMotion.CollapseEase), initialScale = 0.955f) +
                                fadeIn(tween(motionCfg.durationMs(220), easing = AxioMotion.EaseOut)))
                                .togetherWith(
                                    slideOutHorizontally(tween(exitMs, easing = AxioMotion.CollapseEase)) { it } +
                                        fadeOut(tween(motionCfg.durationMs(220), easing = AxioMotion.EaseIn))
                                )
                        }
                    }
                },
                label = "detailStack"
            ) { page ->
                page?.let { d ->
                    val isFollowed = d.kind == "ARTIST" && state.followedArtists.any { fa ->
                        val bid = d.artistData?.browseId.orEmpty()
                        (bid.isNotBlank() && fa.browseId == bid) || fa.name.equals(d.title, true)
                    }
                    CollectionDetailScreen(
                        detail = d,
                        downloadedIds = downloadedIds,
                        currentTrackId = state.currentTrack?.id,
                        isPlaying = state.isPlaying,
                        isArtistFollowed = isFollowed,
                        onBack = { closeDetailPage() },
                        onPlayTrack = { tr, list ->
                            returnToPlayerAfterDetail = false
                            controller.playTrackList(list, startTrack = tr)
                            lyricsOpen = false
                            inlineQueueOpen = false
                            playerOpen = true
                        },
                        onPlayAll = { list, shuffle ->
                            returnToPlayerAfterDetail = false
                            controller.playTrackList(list, shuffleFirst = shuffle)
                            lyricsOpen = false
                            inlineQueueOpen = false
                            playerOpen = true
                        },
                        onMore = { menuTrack = it },
                        onFollowArtist = { controller.toggleFollowArtist(it) },
                        onStartRadio = { tr ->
                            returnToPlayerAfterDetail = false
                            controller.playTrack(tr, replaceQueue = true)
                            if (state.settings.autoplay) {
                                controller.showToast("Starting artist radio…")
                            } else {
                                controller.startRadio(tr)
                            }
                            lyricsOpen = false
                            inlineQueueOpen = false
                            playerOpen = true
                        },
                        onLoadAllArtistSongs = {
                            val idx = detailStack.lastIndex
                            val moreId = d.artistData?.allSongsBrowseId.orEmpty()
                            if (idx >= 0 && moreId.isNotBlank() && !d.allSongsLoading) {
                                val expectedBrowseId = d.artistData?.browseId.orEmpty()
                                updateDetailAt(idx, d.copy(allSongsLoading = true))
                                scope.launch {
                                    val all = controller.loadMoreArtistSongs(moreId)
                                    val cur = detailStack.getOrNull(idx)
                                    if (cur != null && cur.kind == "ARTIST" && cur.artistData?.browseId.orEmpty() == expectedBrowseId) {
                                        updateDetailAt(
                                            idx,
                                            cur.copy(
                                                tracks = all.ifEmpty { cur.tracks },
                                                allSongsExpanded = true,
                                                allSongsLoading = false
                                            )
                                        )
                                    }
                                }
                            }
                        },
                        onShelfItemClick = { openHomeShelfItem(it) },
                        onOpenArtist = { openArtistCollection(it.name, it.avatarUrl, it.browseId) },
                        onDownloadAll = { controller.downloadTracks(it) },
                        onRenamePlaylist = { id, newName ->
                            controller.renamePlaylist(id, newName)
                            val idx = detailStack.lastIndex
                            if (idx >= 0) updateDetailAt(idx, detailStack[idx].copy(title = newName))
                        },
                        onDeletePlaylist = { id ->
                            controller.deletePlaylist(id)
                            closeDetailPage()
                        },
                        onRemovePlaylistTrack = { plId, trackId ->
                            controller.removeTrackFromPlaylist(plId, trackId)
                            val idx = detailStack.lastIndex
                            if (idx >= 0) {
                                val cur = detailStack[idx]
                                updateDetailAt(idx, cur.copy(tracks = cur.tracks.filterNot { it.id == trackId }))
                            }
                        }
                    )
                }
            }
            }

            BottomScrollEdgeFade(
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                state.currentTrack?.let { cur ->
                    // Reveal mini-player glass bar early so the waiting empty slot is visible during drag-down,
                    // driven directly by playerOpenFraction.value on the exact same frame as FullPlayerOverlay.
                    Column(
                        modifier = Modifier.graphicsLayer {
                            val frac = playerOpenFraction.value
                            alpha = (1f - ((frac - 0.14f) / 0.48f)).coerceIn(0f, 1f)
                        }
                    ) {
                        MiniPlayerPill(
                            track = cur,
                            isPlaying = state.isPlaying,
                            isBuffering = state.isBuffering,
                            progress = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f,
                            openFractionProvider = { playerOpenFraction.value },
                            onOpen = {
                                lyricsOpen = false
                                inlineQueueOpen = false
                                playerSettleVelocity = 0f
                                isDraggingMiniOpen = false
                                playerOpen = true
                            },
                            onPullStart = {
                                lyricsOpen = false
                                inlineQueueOpen = false
                                playerSettleVelocity = 0f
                                isDraggingMiniOpen = true
                            },
                            onPullDelta = { dy ->
                                val travel = dock.posterTravelPx.takeIf { it > 200f }
                                    ?: (dock.sheetTravel * 0.56f).coerceAtLeast(360f)
                                val next = (playerOpenFraction.value - dy / travel).coerceIn(0f, 1f)
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    playerOpenFraction.snapTo(next)
                                }
                            },
                            onPullEnd = { velocityYPxPerSec ->
                                val travel = dock.posterTravelPx.takeIf { it > 200f }
                                    ?: (dock.sheetTravel * 0.56f).coerceAtLeast(360f)
                                val vFrac = (-velocityYPxPerSec / travel).coerceIn(-12f, 12f)
                                val curFrac = playerOpenFraction.value
                                val openNow = (curFrac > 0.20f && vFrac > -1.0f) || vFrac > 1.0f
                                playerSettleVelocity = vFrac
                                isDraggingMiniOpen = false
                                playerOpen = openNow
                                // FullPlayerOverlay LaunchedEffect owns the single spring settle animation.
                            },
                            onPullCancel = {
                                playerSettleVelocity = 0f
                                isDraggingMiniOpen = false
                                playerOpen = false
                            },
                            onPlayPause = { controller.togglePlayPause() },
                            onNext = { controller.skipNext() },
                            onPrev = { controller.skipPrevious() }
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }

                // Custom AxioTune Split Floating Liquid Glass Dock (Artefact real backdrop lens + detached Search Orb)
                AxioGlassDock(
                    activeTab = activeTab,
                    onSelectTab = { tab -> navigateToTab(tab) }
                )
            }

            FullPlayerOverlay(
                visible = playerOpen,
                lyricsOpen = lyricsOpen,
                inlineQueueOpen = inlineQueueOpen,
                state = state,
                openFraction = playerOpenFraction,
                isDraggingOpen = isDraggingMiniOpen,
                consumeSettleVelocity = {
                    val v = playerSettleVelocity
                    playerSettleVelocity = 0f
                    v
                },
                onDismiss = { velocityFrac ->
                    playerSettleVelocity = velocityFrac
                    isDraggingMiniOpen = false
                    playerOpen = false
                    lyricsOpen = false
                    inlineQueueOpen = false
                },
                onToggleLyrics = {
                    if (!lyricsOpen) { inlineQueueOpen = false; lyricsOpen = true }
                    else lyricsOpen = false
                },
                onToggleInlineQueue = {
                    if (!inlineQueueOpen) { lyricsOpen = false; inlineQueueOpen = true }
                    else inlineQueueOpen = false
                },
                onCloseInlinePanels = { lyricsOpen = false; inlineQueueOpen = false },
                onOpenQueueModal = { modalQueueOpen = true },
                onOpenMore = { menuTrack = it },
                isTrackCached = { controller.isTrackCached(it) },
                onStartRadio = { controller.startRadio(it) },
                onPlayNext = { controller.addToQueue(it, playNext = true) },
                onAddToQueue = { controller.addToQueue(it, playNext = false) },
                onDownloadOrDelete = { tr ->
                    if (tr.id in downloadedIds) controller.deleteDownload(tr.id)
                    else controller.downloadTrack(tr)
                },
                onRemoveFromCache = { controller.removeFromCache(it.id) },
                onOpenAlbum = { openAlbumCollection(it) },
                onOpenArtist = { openArtistCollection(it) },
                onPlayPause = { controller.togglePlayPause() },
                onNext = { controller.skipNext() },
                onPrev = { controller.skipPrevious() },
                onSeek = { controller.seekTo(it) },
                onToggleLike = { controller.toggleLike(it) },
                onToggleShuffle = { controller.toggleShuffle() },
                onCycleRepeat = { controller.cycleRepeat() },
                onToggleAutoplay = {
                    controller.updateSettings { it.copy(autoplay = !it.autoplay) }
                },
                onPlayQueueIndex = { controller.playQueueIndex(it) },
                onMoveQueueItem = { from, to -> controller.moveQueueItem(from, to) },
                onClearQueue = { controller.clearUpcomingQueue() },
                onSelectLyricSource = { controller.selectLyricSource(it) },
                onAdjustLyricsOffset = { controller.adjustLyricsOffset(it) }
            )

            AnimatedVisibility(
                visible = modalQueueOpen,
                enter = fadeIn(tween(motionCfg.durationMs(200))) + slideInVertically(tween(motionCfg.durationMs(360), easing = AxioMotion.CollapseEase)) { it },
                exit = fadeOut(tween(motionCfg.durationMs(180))) + slideOutVertically(tween(motionCfg.durationMs(260), easing = AxioMotion.CollapseEase)) { it }
            ) {
                QueueSheet(
                    state = state,
                    onClose = { modalQueueOpen = false },
                    onClear = { controller.clearUpcomingQueue() },
                    onPlayIndex = { controller.playQueueIndex(it) }
                )
            }

            AnimatedVisibility(
                visible = settingsOpen,
                enter = fadeIn(tween(motionCfg.durationMs(220), easing = AxioMotion.EaseOut)) + slideInHorizontally(tween(motionCfg.durationMs(360), easing = AxioMotion.CollapseEase)) { it },
                exit = fadeOut(tween(motionCfg.durationMs(200), easing = AxioMotion.EaseIn)) + slideOutHorizontally(tween(motionCfg.durationMs(290), easing = AxioMotion.CollapseEase)) { it }
            ) {
                SettingsScreen(
                    state = state,
                    onClose = { settingsOpen = false },
                    onUpdateSettings = { controller.updateSettings(it) },
                    onCheckUpdates = { controller.checkForUpdates(silent = false) },
                    onOpenReleases = { controller.openReleasesPage() },
                    onOpenLogin = { loginOpen = true },
                    onRefreshAccount = {
                        controller.refreshAccountInfo(silent = false)
                        controller.loadInitialHome()
                    },
                    onSignOut = { controller.signOut() },
                    onClearHistory = { controller.clearHistory() },
                    onClearLyricsCache = { controller.clearLyricsCache() },
                    audioCacheCount = state.audioCacheCount,
                    audioCacheBytes = state.audioCacheBytes,
                    onClearAudioCache = { controller.clearAudioCache() },
                    onStartSleepTimer = { mins -> controller.startSleepTimer(mins) },
                    onOpenEqualizer = { controller.openSystemEqualizer() },
                    onExportBackup = { controller.exportBackupJson() },
                    onImportBackup = { raw -> controller.importBackupJson(raw) },
                    onImportPlaylistUrl = { url -> controller.importPlaylistFromUrl(url) { pl -> settingsOpen = false; openPlaylistCollection(pl) } },
                    onImportLibraryCsv = { raw, name -> controller.importLibraryCsv(raw, name) { pl -> settingsOpen = false; openPlaylistCollection(pl) } }
                )
            }

            AnimatedVisibility(
                visible = loginOpen,
                enter = fadeIn(tween(motionCfg.durationMs(200))) + slideInVertically(tween(motionCfg.durationMs(360), easing = AxioMotion.CollapseEase)) { it },
                exit = fadeOut(tween(motionCfg.durationMs(180))) + slideOutVertically(tween(motionCfg.durationMs(260), easing = AxioMotion.CollapseEase)) { it }
            ) {
                GoogleLoginDialog(
                    onSignedIn = { cookie ->
                        controller.saveAuth(cookie)
                        loginOpen = false
                    },
                    onDismiss = { loginOpen = false }
                )
            }

            menuTrack?.let { tr ->
                TrackActionsDialog(
                    track = tr,
                    isLiked = state.likes.any { it.id == tr.id },
                    isDownloaded = tr.id in downloadedIds,
                    downloadProgress = state.downloadProgress[tr.id],
                    localPlaylists = manageablePlaylists,
                    onDismiss = { menuTrack = null },
                    onPlayNext = { controller.addToQueue(tr, playNext = true) },
                    onAddToQueue = { controller.addToQueue(tr, playNext = false) },
                    onToggleLike = { controller.toggleLike(tr) },
                    onAddToPlaylist = { plId -> controller.addTrackToPlaylist(plId, tr) },
                    onDownloadOrDelete = {
                        if (tr.id in downloadedIds) controller.deleteDownload(tr.id)
                        else controller.downloadTrack(tr)
                    },
                    onOpenInYtMusic = { controller.openInYouTubeMusic(tr) },
                    onShare = { controller.shareTrack(tr) },
                    onOpenSettings = { controller.refreshAudioCacheStats(); settingsOpen = true }
                )
            }

            state.availableUpdate?.let { rel ->
                UpdateDialog(
                    release = rel,
                    progress = state.updateDownloadProgress,
                    onInstall = { controller.installAvailableUpdate() },
                    onOpenBrowser = { controller.openReleaseUrl(rel.apkUrl.ifBlank { rel.htmlUrl }) },
                    onDismiss = { controller.dismissUpdate() }
                )
            }

            AnimatedVisibility(
                visible = state.toast != null,
                enter = fadeIn(tween(160)) + slideInVertically(tween(240, easing = AxioMotion.EaseOut)) { -it },
                exit = fadeOut(tween(180)) + slideOutVertically(tween(200, easing = AxioMotion.EaseIn)) { -it },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 12.dp, start = 20.dp, end = 20.dp)
            ) {
                val msg = state.toast.orEmpty()
                val dotColor = when {
                    msg.contains("error", true) || msg.contains("fail", true) || msg.contains("block", true) -> AxioColors.Accent
                    msg.contains("saved", true) || msg.contains("added", true) || msg.contains("liked", true) || msg.contains("downloaded", true) -> AxioColors.Success
                    else -> Color.White.copy(alpha = 0.72f)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    modifier = Modifier
                        .shadow(18.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xEB22222C), Color(0xEB15151C))
                            )
                        )
                        .border(
                            0.7.dp,
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.08f))
                            ),
                            CircleShape
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = msg,
                        color = AxioColors.TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        }
    }
}
