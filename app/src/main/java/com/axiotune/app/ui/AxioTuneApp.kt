package com.axiotune.app.ui

import android.view.ViewGroup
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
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
import com.axiotune.app.ui.components.FrostedGlassBox
import com.axiotune.app.ui.components.LocalBlurTarget
import com.axiotune.app.ui.components.LocalPlayerDock
import com.axiotune.app.ui.components.PlayerDock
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

@Stable
class AxioNavState {
    var activeTab by mutableStateOf(AppTab.HOME)
    var seeAllRequest by mutableStateOf<SeeAllRequest?>(null)
    var playerOpen by mutableStateOf(false)
    var lyricsOpen by mutableStateOf(false)
    var inlineQueueOpen by mutableStateOf(false)
    var modalQueueOpen by mutableStateOf(false)
    var settingsOpen by mutableStateOf(false)
    var loginOpen by mutableStateOf(false)
    var menuTrack by mutableStateOf<Track?>(null)

    fun openTrack(controller: PlayerController, track: Track) {
        controller.playTrack(track)
        lyricsOpen = false
        inlineQueueOpen = false
        playerOpen = true
    }
}

@Composable
fun AxioTuneContentLayer(
    controller: PlayerController,
    nav: AxioNavState,
    dock: PlayerDock
) {
    val state by controller.state.collectAsState()

    CompositionLocalProvider(LocalPlayerDock provides dock) {
        Box(modifier = Modifier.fillMaxSize().background(AxioColors.Bg)) {
            AnimatedContent(
                targetState = nav.activeTab,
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
                        onPlay = { nav.openTrack(controller, it) },
                        onPlayMix = { mix ->
                            controller.playMix(mix)
                            nav.lyricsOpen = false
                            nav.inlineQueueOpen = false
                            nav.playerOpen = true
                        },
                        onMore = { nav.menuTrack = it },
                        onOpenSettings = { nav.settingsOpen = true },
                        onOpenSearch = { nav.activeTab = AppTab.SEARCH },
                        onSeeAll = { nav.seeAllRequest = it },
                        onMoodClick = { controller.loadMood(it); nav.activeTab = AppTab.EXPLORE },
                        onRefresh = { controller.loadInitialHome(refresh = true) },
                        onCheckUpdates = { controller.checkForUpdates(silent = false) }
                    )
                    AppTab.EXPLORE -> ExploreScreen(
                        state = state,
                        moods = controller.moods,
                        onMoodClick = { controller.loadMood(it) },
                        onPlay = { nav.openTrack(controller, it) },
                        onMore = { nav.menuTrack = it }
                    )
                    AppTab.LIBRARY -> LibraryScreen(
                        state = state,
                        onPlay = { nav.openTrack(controller, it) },
                        onMore = { nav.menuTrack = it },
                        onDeleteDownload = { controller.deleteDownload(it) },
                        onCreatePlaylist = { controller.createPlaylist(it) },
                        onImportHint = { controller.showToast("Paste playlist link in Search to import soon") }
                    )
                    AppTab.SEARCH -> SearchScreen(
                        state = state,
                        onQueryChange = { controller.search(it) },
                        onPlay = { nav.openTrack(controller, it) },
                        onMore = { nav.menuTrack = it }
                    )
                }
            }

            SeeAllOverlay(
                request = nav.seeAllRequest,
                state = state,
                moods = controller.moods,
                onBack = { nav.seeAllRequest = null },
                onPlay = { nav.openTrack(controller, it) },
                onMore = { nav.menuTrack = it },
                onMoodClick = { controller.loadMood(it); nav.activeTab = AppTab.EXPLORE }
            )
        }
    }
}

@Composable
fun AxioTuneOverlayLayer(
    controller: PlayerController,
    nav: AxioNavState,
    dock: PlayerDock,
    blurTarget: ViewGroup?
) {
    val state by controller.state.collectAsState()

    BackHandler(
        enabled = nav.loginOpen || nav.modalQueueOpen || nav.settingsOpen ||
            nav.lyricsOpen || nav.inlineQueueOpen || nav.playerOpen || nav.seeAllRequest != null
    ) {
        when {
            nav.loginOpen -> nav.loginOpen = false
            nav.modalQueueOpen -> nav.modalQueueOpen = false
            nav.settingsOpen -> nav.settingsOpen = false
            nav.lyricsOpen -> nav.lyricsOpen = false
            nav.inlineQueueOpen -> nav.inlineQueueOpen = false
            nav.playerOpen -> nav.playerOpen = false
            nav.seeAllRequest != null -> nav.seeAllRequest = null
        }
    }

    CompositionLocalProvider(
        LocalPlayerDock provides dock,
        LocalBlurTarget provides blurTarget
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Bottom floating Frosted Glass Mini Player + Frosted Glass Tab Bar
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
                                nav.lyricsOpen = false
                                nav.inlineQueueOpen = false
                                nav.playerOpen = true
                            },
                            onPlayPause = { controller.togglePlayPause() },
                            onNext = { controller.skipNext() }
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }

                FrostedGlassBox(
                    shape = RectangleShape,
                    blurRadius = 24f,
                    overlayColor = Color(0x88141418),
                    borderWidth = 0.5.dp,
                    borderTopAlpha = 0.22f,
                    borderBottomAlpha = 0f,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .height(56.dp)
                    ) {
                        AppTab.entries.forEach { tab ->
                            val active = nav.activeTab == tab
                            val tint by animateColorAsState(
                                if (active) AxioColors.Accent else Color.White.copy(alpha = 0.65f),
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
                                        nav.seeAllRequest = null
                                        nav.activeTab = tab
                                    }
                                    .padding(vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = tab.label,
                                    tint = tint,
                                    modifier = Modifier
                                        .size(22.dp)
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
            }

            // Full Player
            FullPlayerOverlay(
                visible = nav.playerOpen,
                lyricsOpen = nav.lyricsOpen,
                inlineQueueOpen = nav.inlineQueueOpen,
                state = state,
                onDismiss = { nav.playerOpen = false; nav.lyricsOpen = false; nav.inlineQueueOpen = false },
                onToggleLyrics = {
                    if (!nav.lyricsOpen) { nav.inlineQueueOpen = false; nav.lyricsOpen = true }
                    else nav.lyricsOpen = false
                },
                onToggleInlineQueue = {
                    if (!nav.inlineQueueOpen) { nav.lyricsOpen = false; nav.inlineQueueOpen = true }
                    else nav.inlineQueueOpen = false
                },
                onCloseInlinePanels = { nav.lyricsOpen = false; nav.inlineQueueOpen = false },
                onOpenQueueModal = { nav.modalQueueOpen = true },
                onOpenMore = { nav.menuTrack = it },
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
                visible = nav.modalQueueOpen,
                enter = fadeIn(tween(180)) + slideInVertically(tween(AxioMotion.SheetEnterMs, easing = AxioMotion.EaseOut)) { it / 2 },
                exit = fadeOut(tween(160)) + slideOutVertically(tween(AxioMotion.SheetExitMs, easing = AxioMotion.EaseIn)) { it / 2 }
            ) {
                QueueSheet(
                    state = state,
                    onClose = { nav.modalQueueOpen = false },
                    onClear = { controller.clearUpcomingQueue() },
                    onPlayIndex = { controller.playQueueIndex(it) }
                )
            }

            // Organized Settings Screen
            AnimatedVisibility(
                visible = nav.settingsOpen,
                enter = fadeIn(tween(180)) + slideInHorizontally(tween(300, easing = AxioMotion.EaseOut)) { it / 3 },
                exit = fadeOut(tween(160)) + slideOutHorizontally(tween(220, easing = AxioMotion.EaseIn)) { it / 3 }
            ) {
                SettingsScreen(
                    state = state,
                    onClose = { nav.settingsOpen = false },
                    onUpdateSettings = { controller.updateSettings(it) },
                    onCheckUpdates = { controller.checkForUpdates(silent = false) },
                    onOpenReleases = { controller.openReleasesPage() },
                    onOpenLogin = { nav.loginOpen = true },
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
                visible = nav.loginOpen,
                enter = fadeIn(tween(180)) + slideInVertically(tween(300, easing = AxioMotion.EaseOut)) { it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(220, easing = AxioMotion.EaseIn)) { it / 2 }
            ) {
                GoogleLoginDialog(
                    onSignedIn = { cookie ->
                        controller.saveAuth(cookie)
                        nav.loginOpen = false
                    },
                    onDismiss = { nav.loginOpen = false }
                )
            }

            // Track More / Download dialog
            nav.menuTrack?.let { tr ->
                TrackActionsDialog(
                    track = tr,
                    isLiked = state.likes.any { it.id == tr.id },
                    isDownloaded = state.downloads.any { it.track.id == tr.id },
                    onDismiss = { nav.menuTrack = null },
                    onPlayNext = { controller.addToQueue(tr, playNext = true) },
                    onAddToQueue = { controller.addToQueue(tr, playNext = false) },
                    onToggleLike = { controller.toggleLike(tr) },
                    onDownloadOrDelete = {
                        if (state.downloads.any { it.track.id == tr.id }) controller.deleteDownload(tr.id)
                        else controller.downloadTrack(tr)
                    },
                    onOpenSettings = { nav.settingsOpen = true }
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
