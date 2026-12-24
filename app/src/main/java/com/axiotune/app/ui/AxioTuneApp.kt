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
import com.axiotune.app.model.SeeAllRequest
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerController
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.BackdropBlurSource
import com.axiotune.app.ui.components.BottomScrollEdgeFade
import com.axiotune.app.ui.components.FrostedGlassBox
import com.axiotune.app.ui.components.LocalPlayerDock
import com.axiotune.app.ui.components.ProvideBackdropBlur
import com.axiotune.app.ui.components.TrackRow
import com.axiotune.app.ui.components.rememberBackdropBlurState
import com.axiotune.app.ui.components.rememberPlayerDock
import com.axiotune.app.ui.components.springClickable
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
    var collectionTitle by remember { mutableStateOf<String?>(null) }
    var collectionTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var collectionLoading by remember { mutableStateOf(false) }

    fun openTrack(track: Track) {
        controller.playTrack(track)
        lyricsOpen = false
        inlineQueueOpen = false
        playerOpen = true
    }

    fun openArtistCollection(artistName: String) {
        playerOpen = false
        lyricsOpen = false
        inlineQueueOpen = false
        collectionTitle = artistName.substringBefore(",").trim()
        collectionTracks = emptyList()
        collectionLoading = true
        scope.launch {
            val (title, tracks) = controller.loadArtistTracks(artistName)
            collectionTitle = title.ifBlank { artistName }
            collectionTracks = tracks
            collectionLoading = false
        }
    }

    fun openAlbumCollection(track: Track) {
        playerOpen = false
        lyricsOpen = false
        inlineQueueOpen = false
        collectionTitle = "Loading album…"
        collectionTracks = emptyList()
        collectionLoading = true
        scope.launch {
            val (title, tracks) = controller.loadAlbumTracks(track)
            collectionTitle = title.ifBlank { track.title }
            collectionTracks = tracks
            collectionLoading = false
        }
    }

    BackHandler(enabled = collectionTitle != null || loginOpen || modalQueueOpen || settingsOpen || lyricsOpen || inlineQueueOpen || playerOpen || seeAllRequest != null) {
        when {
            collectionTitle != null -> collectionTitle = null
            loginOpen -> loginOpen = false
            modalQueueOpen -> modalQueueOpen = false
            settingsOpen -> settingsOpen = false
            lyricsOpen -> lyricsOpen = false
            inlineQueueOpen -> inlineQueueOpen = false
            playerOpen -> playerOpen = false
            seeAllRequest != null -> seeAllRequest = null
        }
    }

    CompositionLocalProvider(LocalPlayerDock provides dock) {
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
                    val miniVisibleAlpha = (1f - ((dock.openFractionState - 0.15f) / 0.45f)).coerceIn(0f, 1f)
                    Column(
                        modifier = Modifier.graphicsLayer { alpha = miniVisibleAlpha }
                    ) {
                        MiniPlayerPill(
                            track = cur,
                            isPlaying = state.isPlaying,
                            isBuffering = state.isBuffering,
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

                // Floating Apple-style Frosted Glass Pill Navigation Bar
                FrostedGlassBox(
                    shape = RoundedCornerShape(32.dp),
                    blurRadius = 28f,
                    overlayColor = Color(0x9E1C1C24),
                    tintAlphaWhenBlurred = 0.56f,
                    saturationBoost = 1.75f,
                    borderWidth = 0.85.dp,
                    borderTopAlpha = 0.36f,
                    borderBottomAlpha = 0.12f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 18.dp, end = 18.dp, bottom = 10.dp)
                        .height(62.dp)
                        .shadow(16.dp, RoundedCornerShape(32.dp), ambientColor = Color.Black, spotColor = Color.Black)
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 6.dp, vertical = 5.dp)
                    ) {
                        val tabCount = AppTab.entries.size
                        val slotW = maxWidth / tabCount
                        val indicatorOffset by animateDpAsState(
                            targetValue = slotW * activeTab.ordinal,
                            animationSpec = spring(dampingRatio = 0.56f, stiffness = 320f),
                            label = "navLiquidPillX"
                        )
                        // Elastic gliding liquid glass capsule behind active tab
                        Box(
                            modifier = Modifier
                                .offset(x = indicatorOffset)
                                .width(slotW)
                                .height(52.dp)
                                .clip(RoundedCornerShape(26.dp))
                                .background(Color.White.copy(alpha = 0.16f))
                                .border(0.6.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(26.dp))
                        )
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            AppTab.entries.forEach { tab ->
                                val active = activeTab == tab
                                val tint by animateColorAsState(
                                    if (active) AxioColors.Accent else Color.White.copy(alpha = 0.68f),
                                    tween(200),
                                    label = "tabTint"
                                )
                                val iconScale by animateFloatAsState(
                                    targetValue = if (active) 1.08f else 1f,
                                    animationSpec = spring(dampingRatio = 0.42f, stiffness = 380f),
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
                                        .height(52.dp)
                                        .clip(RoundedCornerShape(26.dp))
                                        .springClickable(pressedScale = 0.88f) {
                                            seeAllRequest = null
                                            activeTab = tab
                                        }
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = tab.label,
                                        tint = tint,
                                        modifier = Modifier
                                            .size(21.dp)
                                            .graphicsLayer {
                                                scaleX = iconScale
                                                scaleY = iconScale
                                            }
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        tab.label,
                                        color = tint,
                                        fontSize = 10.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }

            collectionTitle?.let { cTitle ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AxioColors.Bg)
                        .statusBarsPadding()
                        .padding(horizontal = 20.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                                .springClickable(pressedScale = 0.9f) { collectionTitle = null }
                        ) {
                            Icon(AxioIcons.Back, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.size(12.dp))
                        Text(cTitle, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
                    }
                    when {
                        collectionLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = AxioColors.Accent, strokeWidth = 2.5.dp)
                        }
                        collectionTracks.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No tracks found", color = AxioColors.TextSecondary, fontSize = 14.sp)
                        }
                        else -> LazyColumn(contentPadding = PaddingValues(bottom = 166.dp), modifier = Modifier.fillMaxSize()) {
                            itemsIndexed(collectionTracks, key = { i, t -> "col_${i}_${t.id}" }) { _, tr ->
                                TrackRow(
                                    track = tr,
                                    isOffline = state.downloads.any { it.track.id == tr.id },
                                    onClick = { collectionTitle = null; openTrack(tr) },
                                    onMore = { menuTrack = tr }
                                )
                            }
                        }
                    }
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
