package com.axiotune.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axiotune.app.model.AppTab
import com.axiotune.app.model.LocalPlaylist
import com.axiotune.app.model.SeeAllRequest
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerController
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
fun AxioTuneApp(controller: PlayerController) {
    val state by controller.state.collectAsState()
    val dock = rememberPlayerDock()
    val appBlurState = rememberBackdropBlurState()
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(AppTab.HOME) }
    var seeAllRequest by remember { mutableStateOf<SeeAllRequest?>(null) }
    var playerOpen by remember { mutableStateOf(false) }
    var lyricsOpen by remember { mutableStateOf(false) }
    var inlineQueueOpen by remember { mutableStateOf(false) }
    var modalQueueOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var loginOpen by remember { mutableStateOf(false) }
    var menuTrack by remember { mutableStateOf<Track?>(null) }
    var detailPage by remember { mutableStateOf<DetailPageState?>(null) }

    val glassCfg = remember(state.settings) { state.settings.toGlassConfig() }
    val motionCfg = remember(state.settings) { state.settings.toMotionConfig() }
    val downloadedIds = remember(state.downloads) { state.downloads.map { it.track.id }.toSet() }

    fun openTrack(track: Track) {
        controller.playTrack(track)
        lyricsOpen = false
        inlineQueueOpen = false
        playerOpen = true
    }

    fun openArtistCollection(artistName: String, avatarUrl: String = "") {
        playerOpen = false
        lyricsOpen = false
        inlineQueueOpen = false
        val clean = artistName.substringBefore(",").trim()
        detailPage = DetailPageState(kind = "ARTIST", title = clean, coverUrl = avatarUrl, loading = true)
        scope.launch {
            val (title, tracks) = controller.loadArtistTracks(clean)
            detailPage = DetailPageState(
                kind = "ARTIST",
                title = title.ifBlank { clean },
                subtitle = "Artist",
                coverUrl = avatarUrl.ifBlank { tracks.firstOrNull()?.coverUrl.orEmpty() },
                tracks = tracks,
                loading = false
            )
        }
    }

    fun openAlbumCollection(track: Track) {
        playerOpen = false
        lyricsOpen = false
        inlineQueueOpen = false
        detailPage = DetailPageState(kind = "ALBUM", title = track.title, subtitle = track.artist, coverUrl = track.coverUrl, loading = true)
        scope.launch {
            val (title, tracks) = controller.loadAlbumTracks(track)
            detailPage = DetailPageState(
                kind = "ALBUM",
                title = title.ifBlank { track.title },
                subtitle = track.artist,
                coverUrl = tracks.firstOrNull()?.coverUrl.orEmpty().ifBlank { track.coverUrl },
                tracks = tracks,
                loading = false
            )
        }
    }

    fun openPlaylistCollection(pl: LocalPlaylist) {
        playerOpen = false
        lyricsOpen = false
        inlineQueueOpen = false
        detailPage = DetailPageState(
            kind = "PLAYLIST",
            title = pl.name,
            subtitle = pl.subtitle.ifBlank { if (pl.isRemote) "YouTube Music" else "Local playlist" },
            coverUrl = pl.coverUrl,
            loading = true
        )
        scope.launch {
            val tracks = controller.loadPlaylistTracks(pl)
            detailPage = DetailPageState(
                kind = "PLAYLIST",
                title = pl.name,
                subtitle = pl.subtitle.ifBlank { if (pl.isRemote) "YouTube Music" else "Local playlist" },
                coverUrl = pl.coverUrl.ifBlank { tracks.firstOrNull()?.coverUrl.orEmpty() },
                tracks = tracks,
                loading = false
            )
        }
    }

    BackHandler(enabled = detailPage != null || loginOpen || modalQueueOpen || settingsOpen || lyricsOpen || inlineQueueOpen || playerOpen || seeAllRequest != null) {
        when {
            detailPage != null -> detailPage = null
            loginOpen -> loginOpen = false
            modalQueueOpen -> modalQueueOpen = false
            settingsOpen -> settingsOpen = false
            lyricsOpen -> lyricsOpen = false
            inlineQueueOpen -> inlineQueueOpen = false
            playerOpen -> playerOpen = false
            seeAllRequest != null -> seeAllRequest = null
        }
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
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = {
                    val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                    (fadeIn(tween(AxioMotion.TabDurationMs, easing = AxioMotion.EaseOut)) +
                        slideInHorizontally(tween(AxioMotion.TabDurationMs, easing = AxioMotion.EaseOut)) { dir * it / 14 })
                        .togetherWith(
                            fadeOut(tween(150)) +
                                slideOutHorizontally(tween(200, easing = AxioMotion.EaseIn)) { -dir * it / 14 }
                        )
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
                        onOpenArtist = { openArtistCollection(it.name, it.avatarUrl) },
                        onMore = { menuTrack = it },
                        onOpenSettings = { settingsOpen = true },
                        onOpenSearch = { activeTab = AppTab.SEARCH },
                        onSeeAll = { seeAllRequest = it },
                        onMoodClick = { controller.loadMood(it); activeTab = AppTab.EXPLORE },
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
                        onOpenArtist = { openArtistCollection(it.name, it.avatarUrl) },
                        onMore = { menuTrack = it },
                        onDeleteDownload = { controller.deleteDownload(it) },
                        onCreatePlaylist = { controller.createPlaylist(it) },
                        onImportHint = { controller.showToast("Paste playlist link in Search to import soon") }
                    )
                    AppTab.SEARCH -> SearchScreen(
                        state = state,
                        onQueryChange = { controller.search(it) },
                        onPlay = { openTrack(it) },
                        onMore = { menuTrack = it }
                    )
                }
            }

            SeeAllOverlay(
                request = seeAllRequest,
                state = state,
                moods = controller.moods,
                onBack = { seeAllRequest = null },
                onPlay = { openTrack(it) },
                onMore = { menuTrack = it },
                onMoodClick = { controller.loadMood(it); activeTab = AppTab.EXPLORE }
            )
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
                    // Keep pill invisible until drag nears bottom AND keep its thumbnail hidden until flying poster actually lands!
                    val miniVisibleAlpha = (1f - ((dock.openFractionState - 0.04f) / 0.24f)).coerceIn(0f, 1f)
                    val hideMiniArt = dock.openFractionState > 0.04f
                    Column(
                        modifier = Modifier.graphicsLayer { alpha = miniVisibleAlpha }
                    ) {
                        MiniPlayerPill(
                            track = cur,
                            isPlaying = state.isPlaying,
                            isBuffering = state.isBuffering,
                            hideArt = hideMiniArt,
                            onOpen = {
                                lyricsOpen = false
                                inlineQueueOpen = false
                                playerOpen = true
                            },
                            onPlayPause = { controller.togglePlayPause() },
                            onNext = { controller.skipNext() }
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }

                // Custom AxioTune Floating Liquid Glass Dock (sleeker pill + glowing sliding underline bar)
                FrostedGlassBox(
                    shape = RoundedCornerShape(24.dp),
                    blurRadius = 26f,
                    overlayColor = Color(0xA616161C),
                    tintAlphaWhenBlurred = 0.58f,
                    saturationBoost = 1.65f,
                    borderWidth = 0.85.dp,
                    borderTopAlpha = 0.34f,
                    borderBottomAlpha = 0.12f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 18.dp, end = 18.dp, bottom = 10.dp)
                        .height(58.dp)
                        .shadow(16.dp, RoundedCornerShape(24.dp), ambientColor = Color.Black, spotColor = Color.Black)
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        val tabCount = AppTab.entries.size
                        val slotW = maxWidth / tabCount
                        val indicatorOffset by animateDpAsState(
                            targetValue = slotW * activeTab.ordinal,
                            animationSpec = spring(
                                dampingRatio = motionCfg.damping(0.62f),
                                stiffness = motionCfg.stiffness(360f)
                            ),
                            label = "axioDockBarX"
                        )
                        // Subtle translucent slot + sleek glowing accent underline bar (distinct from Apple pill)
                        Box(
                            modifier = Modifier
                                .offset(x = indicatorOffset)
                                .width(slotW)
                                .height(50.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 3.dp)
                                    .width(22.dp)
                                    .height(2.5.dp)
                                    .clip(CircleShape)
                                    .background(AxioColors.Accent)
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            AppTab.entries.forEach { tab ->
                                val active = activeTab == tab
                                val tint by animateColorAsState(
                                    if (active) Color.White else Color.White.copy(alpha = 0.56f),
                                    tween(motionCfg.durationMs(180)),
                                    label = "tabTint"
                                )
                                val iconScale by animateFloatAsState(
                                    targetValue = if (active) 1.08f else 1f,
                                    animationSpec = spring(
                                        dampingRatio = motionCfg.damping(0.46f),
                                        stiffness = motionCfg.stiffness(420f)
                                    ),
                                    label = "tabScale"
                                )
                                val icon = when (tab) {
                                    AppTab.HOME -> AxioIcons.Home
                                    AppTab.EXPLORE -> AxioIcons.Grid
                                    AppTab.LIBRARY -> AxioIcons.Library
                                    AppTab.SEARCH -> AxioIcons.Search
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .springClickable(pressedScale = 0.88f) {
                                            detailPage = null
                                            seeAllRequest = null
                                            activeTab = tab
                                        }
                                        .padding(bottom = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = tab.label,
                                        tint = tint,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .graphicsLayer {
                                                scaleX = iconScale
                                                scaleY = iconScale
                                            }
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        tab.label,
                                        color = tint,
                                        fontSize = 9.5.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = detailPage != null,
                enter = fadeIn(tween(motionCfg.durationMs(240))) + slideInHorizontally(tween(motionCfg.durationMs(320), easing = AxioMotion.EaseOut)) { it / 4 },
                exit = fadeOut(tween(motionCfg.durationMs(180))) + slideOutHorizontally(tween(motionCfg.durationMs(260), easing = AxioMotion.EaseIn)) { it / 4 }
            ) {
                detailPage?.let { d ->
                    CollectionDetailScreen(
                        detail = d,
                        downloadedIds = downloadedIds,
                        onBack = { detailPage = null },
                        onPlayTrack = { tr, list ->
                            controller.playTrackList(list, startTrack = tr)
                            lyricsOpen = false
                            inlineQueueOpen = false
                            playerOpen = true
                        },
                        onPlayAll = { list, shuffle ->
                            controller.playTrackList(list, shuffleFirst = shuffle)
                            lyricsOpen = false
                            inlineQueueOpen = false
                            playerOpen = true
                        },
                        onMore = { menuTrack = it }
                    )
                }
            }

            FullPlayerOverlay(
                visible = playerOpen,
                lyricsOpen = lyricsOpen,
                inlineQueueOpen = inlineQueueOpen,
                state = state,
                onDismiss = { playerOpen = false; lyricsOpen = false; inlineQueueOpen = false },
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
                    if (state.downloads.any { it.track.id == tr.id }) controller.deleteDownload(tr.id)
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
                enter = fadeIn(tween(180)) + slideInVertically(tween(AxioMotion.SheetEnterMs, easing = AxioMotion.EaseOut)) { it / 2 },
                exit = fadeOut(tween(160)) + slideOutVertically(tween(AxioMotion.SheetExitMs, easing = AxioMotion.EaseIn)) { it / 2 }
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
                enter = fadeIn(tween(180)) + slideInHorizontally(tween(300, easing = AxioMotion.EaseOut)) { it / 3 },
                exit = fadeOut(tween(160)) + slideOutHorizontally(tween(220, easing = AxioMotion.EaseIn)) { it / 3 }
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
                    onClearLyricsCache = { controller.clearLyricsCache() }
                )
            }

            AnimatedVisibility(
                visible = loginOpen,
                enter = fadeIn(tween(180)) + slideInVertically(tween(300, easing = AxioMotion.EaseOut)) { it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(220, easing = AxioMotion.EaseIn)) { it / 2 }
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
                    isDownloaded = state.downloads.any { it.track.id == tr.id },
                    onDismiss = { menuTrack = null },
                    onPlayNext = { controller.addToQueue(tr, playNext = true) },
                    onAddToQueue = { controller.addToQueue(tr, playNext = false) },
                    onToggleLike = { controller.toggleLike(tr) },
                    onDownloadOrDelete = {
                        if (state.downloads.any { it.track.id == tr.id }) controller.deleteDownload(tr.id)
                        else controller.downloadTrack(tr)
                    },
                    onOpenSettings = { settingsOpen = true }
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
                    .padding(top = 12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xE62C2C2E))
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text(state.toast.orEmpty(), color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        }
    }
}
