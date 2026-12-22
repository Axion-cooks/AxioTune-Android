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
import com.axiotune.app.ui.components.ArtworkFlightController
import com.axiotune.app.ui.components.ArtworkFlightOverlay
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.LocalArtworkFlight
import com.axiotune.app.ui.components.rememberArtworkFlightController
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
    val flight = rememberArtworkFlightController()
    var activeTab by remember { mutableStateOf(AppTab.HOME) }
    var seeAllRequest by remember { mutableStateOf<SeeAllRequest?>(null) }
    var playerOpen by remember { mutableStateOf(false) }
    var lyricsOpen by remember { mutableStateOf(false) }
    var queueOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var loginOpen by remember { mutableStateOf(false) }
    var menuTrack by remember { mutableStateOf<Track?>(null) }

    fun openTrack(track: Track) {
        controller.playTrack(track)
        playerOpen = true
        lyricsOpen = false
    }

    fun dismissPlayer(dragOffsetY: Float = 0f) {
        val cover = state.currentTrack?.coverUrl
        if (!cover.isNullOrBlank() && !lyricsOpen) {
            flight.flyBackToOrigin(coverUrl = cover, dragOffsetY = dragOffsetY)
        }
        lyricsOpen = false
        playerOpen = false
    }

    fun toggleLyrics() {
        val cover = state.currentTrack?.coverUrl.orEmpty()
        if (!lyricsOpen) {
            flight.prepareFlight(
                fromKey = ArtworkFlightController.PLAYER_ART_KEY,
                toKey = ArtworkFlightController.LYRICS_ART_KEY,
                coverUrl = cover
            )
            lyricsOpen = true
        } else {
            flight.prepareFlight(
                fromKey = ArtworkFlightController.LYRICS_ART_KEY,
                toKey = ArtworkFlightController.PLAYER_ART_KEY,
                coverUrl = cover
            )
            lyricsOpen = false
        }
    }

    BackHandler(enabled = loginOpen || queueOpen || settingsOpen || lyricsOpen || playerOpen || seeAllRequest != null) {
        when {
            loginOpen -> loginOpen = false
            queueOpen -> queueOpen = false
            settingsOpen -> settingsOpen = false
            lyricsOpen -> toggleLyrics()
            playerOpen -> dismissPlayer()
            seeAllRequest != null -> seeAllRequest = null
        }
    }

    CompositionLocalProvider(LocalArtworkFlight provides flight) {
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
                        onMore = { menuTrack = it },
                        onOpenSettings = { settingsOpen = true },
                        onOpenSearch = { activeTab = AppTab.SEARCH },
                        onSeeAll = { seeAllRequest = it },
                        onMoodClick = { controller.loadMood(it); activeTab = AppTab.EXPLORE },
                        onRefresh = { controller.loadInitialHome() }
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

            // Bottom floating Mini Player (60dp, 16dp corners) + Tab Bar
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                AnimatedVisibility(
                    visible = state.currentTrack != null && !playerOpen,
                    enter = fadeIn(tween(220, easing = AxioMotion.EaseOut)) +
                        slideInVertically(tween(280, easing = AxioMotion.EaseOut)) { it / 2 },
                    exit = fadeOut(tween(160)) +
                        slideOutVertically(tween(200, easing = AxioMotion.EaseIn)) { it / 2 }
                ) {
                    state.currentTrack?.let { cur ->
                        Column {
                            MiniPlayerPill(
                                track = cur,
                                isPlaying = state.isPlaying,
                                isBuffering = state.isBuffering,
                                onOpen = {
                                    lyricsOpen = false
                                    playerOpen = true
                                },
                                onPlayPause = { controller.togglePlayPause() },
                                onNext = { controller.skipNext() }
                            )
                            Spacer(Modifier.height(8.dp))
                        }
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

            // Full Player (hosts all 5 themes: BitChord, Poster, Lyrics Poster, Horizon, 3D Stage)
            FullPlayerOverlay(
                visible = playerOpen,
                lyricsOpen = lyricsOpen,
                state = state,
                onDismiss = { dragY -> dismissPlayer(dragY) },
                onToggleLyrics = { toggleLyrics() },
                onOpenQueue = { queueOpen = true },
                onOpenMore = { menuTrack = it },
                onPlayPause = { controller.togglePlayPause() },
                onNext = { controller.skipNext() },
                onPrev = { controller.skipPrevious() },
                onSeek = { controller.seekTo(it) },
                onToggleLike = { controller.toggleLike(it) },
                onToggleShuffle = { controller.toggleShuffle() },
                onCycleRepeat = { controller.cycleRepeat() },
                onSelectLyricSource = { controller.selectLyricSource(it) },
                onAdjustLyricsOffset = { controller.adjustLyricsOffset(it) }
            )

            // Queue Sheet
            AnimatedVisibility(
                visible = queueOpen,
                enter = fadeIn(tween(180)) + slideInVertically(tween(AxioMotion.SheetEnterMs, easing = AxioMotion.EaseOut)) { it / 2 },
                exit = fadeOut(tween(160)) + slideOutVertically(tween(AxioMotion.SheetExitMs, easing = AxioMotion.EaseIn)) { it / 2 }
            ) {
                QueueSheet(
                    state = state,
                    onClose = { queueOpen = false },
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
                    onOpenLogin = { loginOpen = true },
                    onRefreshAccount = { controller.refreshAccountInfo(silent = false) },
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

            // Single top-level flying poster
            ArtworkFlightOverlay(controller = flight)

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
