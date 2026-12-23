package com.axiotune.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.axiotune.app.ui.components.BottomScrollEdgeFade
import com.axiotune.app.ui.components.LocalPlayerDock
import com.axiotune.app.ui.components.rememberPlayerDock
import com.axiotune.app.ui.components.springClickable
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
    var activeTab by remember { mutableStateOf(AppTab.HOME) }
    var seeAllRequest by remember { mutableStateOf<SeeAllRequest?>(null) }
    var playerOpen by remember { mutableStateOf(false) }
    var lyricsOpen by remember { mutableStateOf(false) }
    var inlineQueueOpen by remember { mutableStateOf(false) }
    var dotsOpen by remember { mutableStateOf(false) }
    var modalQueueOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var loginOpen by remember { mutableStateOf(false) }
    var menuTrack by remember { mutableStateOf<Track?>(null) }

    fun openTrack(track: Track) {
        controller.playTrack(track)
        lyricsOpen = false
        inlineQueueOpen = false
        dotsOpen = false
        playerOpen = true
    }

    BackHandler(enabled = loginOpen || modalQueueOpen || settingsOpen || dotsOpen || lyricsOpen || inlineQueueOpen || playerOpen || seeAllRequest != null) {
        when {
            loginOpen -> loginOpen = false
            modalQueueOpen -> modalQueueOpen = false
            settingsOpen -> settingsOpen = false
            dotsOpen -> dotsOpen = false
            lyricsOpen -> lyricsOpen = false
            inlineQueueOpen -> inlineQueueOpen = false
            playerOpen -> playerOpen = false
            seeAllRequest != null -> seeAllRequest = null
        }
    }

    CompositionLocalProvider(LocalPlayerDock provides dock) {
        Box(modifier = Modifier.fillMaxSize().background(AxioColors.Bg)) {
            // Main tabbed content with directional cross-slide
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
                            dotsOpen = false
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

            // Clean Home "See All" push sub-page (#sp)
            SeeAllOverlay(
                request = seeAllRequest,
                state = state,
                moods = controller.moods,
                onBack = { seeAllRequest = null },
                onPlay = { openTrack(it) },
                onMore = { menuTrack = it },
                onMoodClick = { controller.loadMood(it); activeTab = AppTab.EXPLORE }
            )

            // Website-style bottom scroll atmospheric edge fade behind MiniPlayer & Tab Bar
            BottomScrollEdgeFade(
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            // Bottom floating Mini Player + BitChord Tab Bar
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

                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xDB18181A))
                        .border(0.5.dp, Color(0xFF38383A))
                        .navigationBarsPadding()
                        .height(58.dp)
                ) {
                    AppTab.entries.forEach { tab ->
                        val active = activeTab == tab
                        val tint by animateColorAsState(
                            if (active) AxioColors.Accent else AxioColors.TextSecondary,
                            tween(200),
                            label = "tabTint"
                        )
                        val iconScale by animateFloatAsState(
                            targetValue = if (active) 1.08f else 1f,
                            animationSpec = AxioMotion.SpringBouncy,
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
                            modifier = Modifier
                                .weight(1f)
                                .springClickable(pressedScale = 0.9f) {
                                    seeAllRequest = null
                                    activeTab = tab
                                }
                                .padding(vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = tab.label,
                                tint = tint,
                                modifier = Modifier
                                    .size(23.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                            )
                            Spacer(Modifier.height(3.dp))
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

            // Full Player (Exact BitChord Player + Inline Queue/Lyrics, Dots, Poster, Lyrics Poster, Horizon, 3D Stage)
            FullPlayerOverlay(
                visible = playerOpen,
                lyricsOpen = lyricsOpen,
                inlineQueueOpen = inlineQueueOpen,
                dotsOpen = dotsOpen,
                state = state,
                onDismiss = { playerOpen = false; lyricsOpen = false; inlineQueueOpen = false; dotsOpen = false },
                onToggleLyrics = {
                    if (!lyricsOpen) { inlineQueueOpen = false; lyricsOpen = true }
                    else lyricsOpen = false
                },
                onToggleInlineQueue = {
                    if (!inlineQueueOpen) { lyricsOpen = false; inlineQueueOpen = true }
                    else inlineQueueOpen = false
                },
                onCloseInlinePanels = { lyricsOpen = false; inlineQueueOpen = false },
                onOpenDots = { dotsOpen = true },
                onCloseDots = { dotsOpen = false },
                onOpenDotsLyrics = {
                    dotsOpen = false
                    inlineQueueOpen = false
                    lyricsOpen = true
                },
                onOpenDotsQueue = { modalQueueOpen = true },
                onOpenQueueModal = { modalQueueOpen = true },
                onOpenMore = { menuTrack = it },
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

            // Queue Modal Sheet (for non-BitChord themes)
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

            // Organized Settings Screen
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

            // Google / YouTube Music WebView Login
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

            // Track More / Download dialog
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

            // In-app Update dialog
            state.availableUpdate?.let { rel ->
                UpdateDialog(
                    release = rel,
                    progress = state.updateDownloadProgress,
                    onInstall = { controller.installAvailableUpdate() },
                    onOpenBrowser = { controller.openReleaseUrl(rel.apkUrl.ifBlank { rel.htmlUrl }) },
                    onDismiss = { controller.dismissUpdate() }
                )
            }

            // Toast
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
