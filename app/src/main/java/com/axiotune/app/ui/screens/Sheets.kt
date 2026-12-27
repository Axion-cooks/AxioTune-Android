package com.axiotune.app.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.axiotune.app.BuildConfig
import com.axiotune.app.model.AppSettings
import com.axiotune.app.model.AudioQuality
import com.axiotune.app.model.GlassPreset
import com.axiotune.app.model.LocalPlaylist
import com.axiotune.app.model.MotionPreset
import com.axiotune.app.model.PlayerStyle
import com.axiotune.app.model.ReleaseInfo
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioGlassDialog
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.AxioImage
import com.axiotune.app.ui.components.FrostedGlassBox
import com.axiotune.app.ui.components.TrackRow
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.components.staggerEnter
import com.axiotune.app.ui.components.edgeSwipeBack
import com.axiotune.app.ui.theme.AxioColors
import com.axiotune.app.ui.theme.AxioFontFamily
import com.axiotune.app.ui.theme.LyricsBoldFontFamily
import com.axiotune.app.ui.theme.formatBytes

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QueueSheet(
    state: PlayerUiState,
    onClose: () -> Unit,
    onClear: () -> Unit,
    onPlayIndex: (Int) -> Unit
) {
    val cur = state.currentTrack
    val upNext = state.queue.mapIndexed { idx, t -> idx to t }
        .filter { (idx, _) -> if (state.queueIndex >= 0) idx > state.queueIndex else true }

    BackHandler(onBack = onClose)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF5141416))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Queue", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                "Clear",
                color = AxioColors.Accent,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.springClickable(pressedScale = 0.9f, onClick = onClear).padding(horizontal = 10.dp, vertical = 6.dp)
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
                    .springClickable(pressedScale = 0.88f, onClick = onClose)
            ) {
                Icon(AxioIcons.Down, contentDescription = "Close queue", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        if (cur != null) {
            Text("NOW PLAYING", color = AxioColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            TrackRow(track = cur, isOffline = state.downloads.any { it.track.id == cur.id }, isCurrent = true, isPlaying = state.isPlaying, onClick = onClose, showDivider = false)
            Spacer(Modifier.height(12.dp))
        }
        Text("UP NEXT${if (upNext.isNotEmpty()) " (${upNext.size})" else ""}", color = AxioColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        if (upNext.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 42.dp), contentAlignment = Alignment.Center) {
                Text("Nothing up next", color = AxioColors.TextSecondary, fontSize = 15.sp)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                itemsIndexed(upNext, key = { _, pair -> "${pair.first}_${pair.second.id}" }) { rowIdx, (idx, item) ->
                    TrackRow(
                        track = item,
                        isOffline = state.downloads.any { it.track.id == item.id },
                        onClick = { onPlayIndex(idx); onClose() },
                        modifier = Modifier.animateItem().staggerEnter(rowIdx, key = "q_${item.id}")
                    )
                }
            }
        }
    }
}

@Composable
fun TrackActionsDialog(
    track: Track,
    isLiked: Boolean,
    isDownloaded: Boolean,
    downloadProgress: Float? = null,
    localPlaylists: List<LocalPlaylist> = emptyList(),
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylist: (String) -> Unit = {},
    onDownloadOrDelete: () -> Unit,
    onOpenInYtMusic: () -> Unit = {},
    onShare: () -> Unit = {},
    onOpenSettings: () -> Unit
) {
    var playlistPickerOpen by remember { mutableStateOf(false) }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = {
            if (playlistPickerOpen) playlistPickerOpen = false else onDismiss()
        }
    ) {
        FrostedGlassBox(
            shape = RoundedCornerShape(24.dp),
            blurRadius = 34f,
            overlayColor = Color(0xEB15151C),
            tintAlphaWhenBlurred = 0.82f,
            borderWidth = 0.95.dp,
            borderTopAlpha = 0.42f,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(track.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = AxioColors.TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                AnimatedContent(
                    targetState = playlistPickerOpen,
                    transitionSpec = {
                        val dir = if (targetState) 1 else -1
                        (fadeIn(tween(180)) + slideInHorizontally(tween(220, easing = AxioMotion.CollapseEase)) { dir * it / 3 })
                            .togetherWith(fadeOut(tween(130)) + slideOutHorizontally(tween(180, easing = AxioMotion.CollapseEase)) { -dir * it / 4 })
                    },
                    label = "trackActionPane"
                ) { inPicker ->
                    Column {
                        if (!inPicker) {
                            SheetActionRow("Play Next") { onPlayNext(); onDismiss() }
                            SheetActionRow("Add to Queue") { onAddToQueue(); onDismiss() }
                            SheetActionRow(if (isLiked) "Remove Like" else "Like Song") { onToggleLike(); onDismiss() }
                            if (localPlaylists.isNotEmpty()) {
                                SheetActionRow("Add to Playlist") { playlistPickerOpen = true }
                            }
                            val dlLabel = when {
                                downloadProgress != null -> "Downloading ${(downloadProgress * 100).toInt().coerceIn(0, 100)}%…"
                                isDownloaded -> "Delete Offline Copy"
                                else -> "Download Offline"
                            }
                            SheetActionRow(dlLabel) { onDownloadOrDelete(); onDismiss() }
                            SheetActionRow("Open in YouTube Music") { onOpenInYtMusic(); onDismiss() }
                            SheetActionRow("Share Song") { onShare(); onDismiss() }
                            SheetActionRow("Change Player Theme") { onDismiss(); onOpenSettings() }
                        } else {
                            Text("ADD TO PLAYLIST", color = AxioColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                            localPlaylists.forEach { pl ->
                                SheetActionRow(pl.name) { onAddToPlaylist(pl.id); onDismiss() }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .springClickable(pressedScale = 0.96f) {
                            if (playlistPickerOpen) playlistPickerOpen = false else onDismiss()
                        }
                ) {
                    Text(if (playlistPickerOpen) "Back" else "Close", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun SheetActionRow(label: String, onClick: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Text(label, color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(vertical = 13.dp))
        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
    }
}

/**
 * Organized consumer-first Settings screen where every control persists immediately.
 * Raw glass/spring fine-tuning sliders and platform capability notes live inside a collapsed
 * "Customize glass & springs" drawer under Glass & Motion so the main list stays scannable.
 */
@Composable
fun SettingsScreen(
    state: PlayerUiState,
    onClose: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onCheckUpdates: () -> Unit,
    onOpenReleases: () -> Unit,
    onOpenLogin: () -> Unit,
    onRefreshAccount: () -> Unit,
    onSignOut: () -> Unit,
    onClearHistory: () -> Unit,
    onClearLyricsCache: () -> Unit,
    audioCacheCount: Int = 0,
    audioCacheBytes: Long = 0L,
    onClearAudioCache: () -> Unit = {},
    onStartSleepTimer: (Int) -> Unit = {},
    onOpenEqualizer: () -> Unit = {}
) {
    val s = state.settings
    val totalBytes = remember(state.downloads) { state.downloads.sumOf { it.sizeBytes } }
    var qualityPickerOpen by remember { mutableStateOf(false) }
    var sleepPickerOpen by remember { mutableStateOf(false) }
    var themePickerOpen by remember { mutableStateOf(false) }
    var advancedGlassOpen by remember { mutableStateOf(false) }
    val themeChevronRot by animateFloatAsState(
        targetValue = if (themePickerOpen) 90f else 0f,
        animationSpec = tween(220),
        label = "thmChev"
    )
    val advChevronRot by animateFloatAsState(
        targetValue = if (advancedGlassOpen) 90f else 0f,
        animationSpec = tween(220),
        label = "advChev"
    )
    BackHandler(enabled = !qualityPickerOpen, onBack = onClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AxioColors.Bg)
            .edgeSwipeBack(enabled = !qualityPickerOpen && !sleepPickerOpen, onBack = onClose)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Text("Settings", color = AxioColors.TextPrimary, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.7).sp, modifier = Modifier.weight(1f))
            if (state.availableUpdate != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(AxioColors.Success.copy(alpha = 0.20f))
                        .border(0.6.dp, AxioColors.Success.copy(alpha = 0.55f), CircleShape)
                        .springClickable(enabled = !state.updateChecking, pressedScale = 0.90f, onClick = onCheckUpdates)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Update", color = Color(0xFF5CE07E), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.width(8.dp))
            }
            Text(
                "Done",
                color = AxioColors.Accent,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.springClickable(pressedScale = 0.9f, onClick = onClose).padding(8.dp)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            // 1. ACCOUNT
            SectionLabel("ACCOUNT")
            SettingsCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 13.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(44.dp).clip(CircleShape).background(AxioColors.SurfaceRaised)
                    ) {
                        if (state.isLoggedIn && state.accountProfile.avatarUrl.isNotBlank()) {
                            AxioImage(state.accountProfile.avatarUrl, "Account avatar", shape = CircleShape, modifier = Modifier.fillMaxSize(), showFallbackIcon = false)
                        } else {
                            Icon(AxioIcons.User, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        val title = when {
                            state.authVerifying -> "Verifying session…"
                            state.isLoggedIn -> state.accountProfile.name.ifBlank { "YouTube Music Connected" }
                            else -> "Not signed in"
                        }
                        Text(title, color = AxioColors.TextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (state.isLoggedIn) AxioColors.Success else Color(0xFF70707A))
                            )
                            Text(
                                text = when {
                                    state.isLoggedIn -> state.accountProfile.email.ifBlank { "Session active" }
                                    else -> "Sync playlists & personalized home feed"
                                },
                                color = AxioColors.TextSecondary,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (state.authVerifying) {
                        CircularProgressIndicator(color = AxioColors.Accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    } else if (!state.isLoggedIn) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(AxioColors.Accent)
                                .springClickable(pressedScale = 0.92f, onClick = onOpenLogin)
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text("Sign in", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (state.isLoggedIn) {
                    HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onRefreshAccount).padding(vertical = 12.dp)
                    ) {
                        Text("Verify & refresh account", color = AxioColors.TextPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        Icon(AxioIcons.Refresh, contentDescription = null, tint = AxioColors.Accent, modifier = Modifier.size(17.dp))
                    }
                    HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onSignOut).padding(vertical = 12.dp)
                    ) {
                        Text("Sign out", color = AxioColors.Accent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // 2. PLAYER THEME (compact collapsible selector so Settings stays scannable)
            Spacer(Modifier.height(22.dp))
            SectionLabel("PLAYER THEME")
            SettingsCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .springClickable(pressedScale = 0.985f) { themePickerOpen = !themePickerOpen }
                        .padding(vertical = 13.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.playerStyle.label, color = AxioColors.TextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(s.playerStyle.subtitle, color = AxioColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        if (themePickerOpen) "Hide" else "Change",
                        color = AxioColors.Accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        AxioIcons.ChevronRight,
                        contentDescription = null,
                        tint = AxioColors.TextSecondary,
                        modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = themeChevronRot }
                    )
                }
                AnimatedVisibility(
                    visible = themePickerOpen,
                    enter = fadeIn(tween(180)) + expandVertically(tween(240)),
                    exit = fadeOut(tween(130)) + shrinkVertically(tween(200))
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        PlayerStyle.entries.forEachIndexed { idx, style ->
                            val selected = s.playerStyle == style
                            val checkTint by animateColorAsState(if (selected) AxioColors.Accent else Color.Transparent, tween(200), label = "scTint")
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f) {
                                    onUpdateSettings { it.copy(playerStyle = style) }
                                    themePickerOpen = false
                                }.padding(vertical = 12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(style.label, color = AxioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                    Text(style.subtitle, color = AxioColors.TextSecondary, fontSize = 12.sp)
                                }
                                Icon(AxioIcons.Check, contentDescription = if (selected) "Active" else null, tint = checkTint, modifier = Modifier.size(19.dp))
                            }
                            if (idx < PlayerStyle.entries.lastIndex) HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        }
                    }
                }
            }

            // 3. AUDIO & SOURCES
            Spacer(Modifier.height(22.dp))
            SectionLabel("AUDIO & SOURCES")
            SettingsCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f) { qualityPickerOpen = true }.padding(vertical = 12.dp)
                ) {
                    Text("Streaming quality", color = AxioColors.TextPrimary, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                    Text(s.audioQuality.label, color = AxioColors.TextSecondary, fontSize = 13.5.sp)
                    Spacer(Modifier.width(4.dp))
                    Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(16.dp))
                }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                SettingsToggleRow(
                    label = "Autoplay radio queue",
                    subtitle = "Up-next queue powered by YouTube Music",
                    checked = s.autoplay
                ) { v -> onUpdateSettings { it.copy(autoplay = v) } }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                SettingsToggleRow(
                    label = "Crossfade transitions",
                    subtitle = "Smooth 2.4s fade-out / fade-in between tracks",
                    checked = s.crossfade
                ) { v -> onUpdateSettings { it.copy(crossfade = v) } }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f) { sleepPickerOpen = true }.padding(vertical = 12.dp)
                ) {
                    Text("Sleep timer", color = AxioColors.TextPrimary, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                    val stRem = state.sleepTimerRemainingSec
                    Text(
                        if (stRem == null) "Off" else "%d:%02d".format(stRem / 60, stRem % 60),
                        color = if (stRem != null) AxioColors.Accent else AxioColors.TextSecondary,
                        fontSize = 13.5.sp,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(16.dp))
                }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onOpenEqualizer).padding(vertical = 12.dp)
                ) {
                    Text("Equalizer", color = AxioColors.TextPrimary, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                    Text("System EQ", color = AxioColors.TextSecondary, fontSize = 13.5.sp)
                    Spacer(Modifier.width(4.dp))
                    Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(16.dp))
                }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    Text("Last playback status", color = AxioColors.TextPrimary, fontSize = 14.5.sp)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        state.playbackDiag.ifBlank { "Idle" },
                        color = AxioColors.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (state.nextPreloadDiag.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Next: ${state.nextPreloadDiag}",
                            color = AxioColors.TextSecondary.copy(alpha = 0.85f),
                            fontSize = 11.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (sleepPickerOpen) {
                AxioGlassDialog(
                    title = "Sleep Timer",
                    onDismissRequest = { sleepPickerOpen = false },
                    dismissLabel = "Close"
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf(0 to "Off", 15 to "15 minutes", 30 to "30 minutes", 45 to "45 minutes", 60 to "60 minutes").forEach { (mins, label) ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onStartSleepTimer(mins)
                                        sleepPickerOpen = false
                                    }
                                    .padding(horizontal = 10.dp, vertical = 12.dp)
                            ) {
                                Text(label, color = AxioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // 4. DISPLAY & POSTERS
            Spacer(Modifier.height(22.dp))
            SectionLabel("DISPLAY & POSTERS")
            SettingsCard {
                SettingsToggleRow("Ambient artwork blur", s.ambientBlur) { v ->
                    onUpdateSettings { it.copy(ambientBlur = v) }
                }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                SettingsToggleRow(
                    label = "Animated video posters",
                    subtitle = "Cached looping cover videos when available",
                    checked = s.videoPosters
                ) { v -> onUpdateSettings { it.copy(videoPosters = v) } }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                SettingsSliderRow(
                    label = "Backdrop brightness",
                    valueLabel = "${(s.backdropBrightness * 100).toInt()}%",
                    value = s.backdropBrightness,
                    range = 0.25f..0.90f
                ) { v -> onUpdateSettings { it.copy(backdropBrightness = v) } }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                SettingsToggleRow("Reduce motion", s.reduceMotion) { v ->
                    onUpdateSettings { it.copy(reduceMotion = v) }
                }
            }

            // 5. LYRICS (with live typography/glow preview)
            Spacer(Modifier.height(22.dp))
            SectionLabel("LYRICS")
            SettingsCard {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AxioColors.Bg.copy(alpha = 0.72f))
                        .border(0.5.dp, AxioColors.Hairline, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    val previewSp = s.lyricsFontSize.coerceIn(20f, 30f)
                    val previewShadow = if (s.showLyricsGlow) {
                        Shadow(color = Color.White.copy(alpha = 0.55f), offset = Offset.Zero, blurRadius = previewSp * 0.42f)
                    } else null
                    Text(
                        text = "Feel the music glow",
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = if (s.lyricsBoldFont) LyricsBoldFontFamily else AxioFontFamily,
                            fontSize = previewSp.sp,
                            fontWeight = if (s.lyricsBoldFont) FontWeight.ExtraBold else FontWeight.SemiBold,
                            letterSpacing = (if (s.lyricsBoldFont) -0.025f else -0.015f).times(previewSp).sp,
                            shadow = previewShadow
                        )
                    )
                }
                SettingsToggleRow("Held-word soft glow", s.showLyricsGlow) { v ->
                    onUpdateSettings { it.copy(showLyricsGlow = v) }
                }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                SettingsToggleRow(
                    label = "Bold font",
                    subtitle = "Heavy display font with tighter spacing",
                    checked = s.lyricsBoldFont
                ) { v -> onUpdateSettings { it.copy(lyricsBoldFont = v) } }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                SettingsToggleRow(
                    label = "Show lyrics on player",
                    subtitle = "Live mini lyric line below the song title",
                    checked = s.showMainPlayerLyrics
                ) { v -> onUpdateSettings { it.copy(showMainPlayerLyrics = v) } }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                SettingsSliderRow(
                    label = "Text size",
                    valueLabel = "${s.lyricsFontSize.toInt()} sp",
                    value = s.lyricsFontSize,
                    range = 20f..32f
                ) { v -> onUpdateSettings { it.copy(lyricsFontSize = v) } }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                SettingsSliderRow(
                    label = "Line spacing",
                    valueLabel = String.format(java.util.Locale.US, "%.1fx", s.lyricsLineSpacing),
                    value = s.lyricsLineSpacing,
                    range = 0.6f..2.0f
                ) { v -> onUpdateSettings { it.copy(lyricsLineSpacing = v) } }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                SettingsToggleRow("Keep screen awake", s.keepScreenOnLyrics) { v ->
                    onUpdateSettings { it.copy(keepScreenOnLyrics = v) }
                }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onClearLyricsCache).padding(vertical = 12.dp)
                ) {
                    Text("Clear lyrics cache", color = AxioColors.TextPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Text("Clear", color = AxioColors.Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // 6. DATA & HISTORY
            Spacer(Modifier.height(22.dp))
            SectionLabel("DATA & HISTORY")
            SettingsCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                ) {
                    Text("Offline Downloads", color = AxioColors.TextPrimary, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                    Text("${state.downloads.size} tracks • ${formatBytes(totalBytes)}", color = AxioColors.TextSecondary, fontSize = 13.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onClearAudioCache).padding(vertical = 12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Audio Cache", color = AxioColors.TextPrimary, fontSize = 15.5.sp)
                        Text("$audioCacheCount cached • ${formatBytes(audioCacheBytes)} (200 MB max)", color = AxioColors.TextSecondary, fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                    }
                    Text("Clear", color = AxioColors.Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onClearHistory).padding(vertical = 12.dp)
                ) {
                    Text("Clear listening history", color = AxioColors.TextPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Text("${state.history.size} songs", color = AxioColors.TextSecondary, fontSize = 13.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                }
            }

            // 7. UPDATES & ABOUT
            Spacer(Modifier.height(22.dp))
            SectionLabel("UPDATES & ABOUT")
            SettingsCard {
                SettingsToggleRow("Auto-check updates", s.autoCheckUpdates) { v ->
                    onUpdateSettings { it.copy(autoCheckUpdates = v) }
                }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().springClickable(enabled = !state.updateChecking, pressedScale = 0.98f, onClick = onCheckUpdates).padding(vertical = 12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Check for Updates", color = AxioColors.TextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                        Text("AxioTune v${BuildConfig.VERSION_NAME} • GitHub Releases", color = AxioColors.TextSecondary, fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                    }
                    Text(if (state.updateChecking) "Checking…" else "Check", color = AxioColors.Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onOpenReleases).padding(vertical = 12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Download APK from GitHub", color = AxioColors.TextPrimary, fontSize = 15.sp)
                        Text("Open Releases page in browser", color = AxioColors.TextSecondary, fontSize = 12.sp)
                    }
                    Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(16.dp))
                }
            }

            // 8. GLASS & MOTION (presets visible, 14 raw tweak sliders tucked in collapsed drawer)
            Spacer(Modifier.height(22.dp))
            SectionLabel("GLASS & MOTION")
            SettingsCard {
                Text("Glass Style", color = AxioColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 12.dp))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    GlassPreset.entries.forEach { preset ->
                        val active = s.glassPreset == preset
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) AxioColors.Accent else AxioColors.SurfaceRaised)
                                .springClickable(pressedScale = 0.92f) {
                                    onUpdateSettings {
                                        it.copy(
                                            glassPreset = preset,
                                            glassBlur = preset.blur,
                                            glassRefractionHeight = preset.refractionHeight,
                                            glassRefractionAmount = preset.refractionAmount,
                                            glassDepthEffect = preset.depthEffect,
                                            glassChromaticAberration = preset.chromaticAberration,
                                            glassTint = preset.tint,
                                            glassSaturation = preset.saturation,
                                            glassBrightness = preset.brightness,
                                            glassHighlight = preset.highlight
                                        )
                                    }
                                }
                        ) {
                            Text(preset.label, color = Color.White, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Motion Spring", color = AxioColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    MotionPreset.entries.forEach { preset ->
                        val active = s.motionPreset == preset
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) AxioColors.Accent else AxioColors.SurfaceRaised)
                                .springClickable(pressedScale = 0.92f) {
                                    onUpdateSettings {
                                        it.copy(
                                            motionPreset = preset,
                                            motionBounce = preset.bounce,
                                            motionSpeed = preset.speed,
                                            motionPress = preset.press,
                                            motionWobble = preset.wobble,
                                            motionStretch = preset.stretch,
                                            motionBloom = preset.bloom
                                        )
                                    }
                                }
                        ) {
                            Text(preset.label, color = Color.White, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .springClickable(pressedScale = 0.985f) { advancedGlassOpen = !advancedGlassOpen }
                        .padding(vertical = 13.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Advanced", color = AxioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (advancedGlassOpen) "Hide optical & spring fine-tuning" else "Fine-tune lens, blur, saturation & springs",
                            color = AxioColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Icon(
                        AxioIcons.ChevronRight,
                        contentDescription = if (advancedGlassOpen) "Collapse advanced" else "Expand advanced",
                        tint = AxioColors.TextSecondary,
                        modifier = Modifier.size(17.dp).graphicsLayer { rotationZ = advChevronRot }
                    )
                }

                AnimatedVisibility(
                    visible = advancedGlassOpen,
                    enter = fadeIn(tween(180)) + expandVertically(tween(240)),
                    exit = fadeOut(tween(140)) + shrinkVertically(tween(200))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        val apiNote = when {
                            android.os.Build.VERSION.SDK_INT >= 33 -> "Android ${android.os.Build.VERSION.RELEASE} • Full refraction & dispersion supported"
                            android.os.Build.VERSION.SDK_INT >= 31 -> "Android ${android.os.Build.VERSION.RELEASE} • Blur active (lens refraction requires Android 13+)"
                            else -> "Android ${android.os.Build.VERSION.RELEASE} • Translucent fallback (blur requires Android 12+)"
                        }
                        Text(apiNote, color = AxioColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp)
                                .height(68.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    androidx.compose.ui.graphics.Brush.linearGradient(
                                        listOf(Color(0xFF9C2F43), Color(0xFF28486B), Color(0xFF1F524C), Color(0xFF8C5B32))
                                    )
                                )
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                FrostedGlassBox(
                                    shape = CircleShape,
                                    blurRadius = 12f,
                                    overlayColor = Color(0x66121218),
                                    tintAlphaWhenBlurred = 0.28f,
                                    lensHeightDp = 16.dp,
                                    lensAmountDp = 24.dp,
                                    modifier = Modifier
                                        .height(40.dp)
                                        .springClickable(pressedScale = 0.94f) {}
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
                                        Text("Hold to preview • ${s.glassPreset.label}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                FrostedGlassBox(
                                    shape = CircleShape,
                                    blurRadius = 10f,
                                    overlayColor = Color(0x66121218),
                                    tintAlphaWhenBlurred = 0.24f,
                                    lensHeightDp = 16.dp,
                                    lensAmountDp = 24.dp,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .springClickable(pressedScale = 0.90f) {}
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                        Icon(AxioIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                                    }
                                }
                            }
                        }
                        SettingsSliderRow("Blur", "${"%.2f".format(s.glassBlur)}×", s.glassBlur, 0f..3f) { v ->
                            onUpdateSettings { it.copy(glassBlur = v) }
                        }
                        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        SettingsSliderRow("Lens height", "${"%.2f".format(s.glassRefractionHeight)}×", s.glassRefractionHeight, 0f..2.5f) { v ->
                            onUpdateSettings { it.copy(glassRefractionHeight = v) }
                        }
                        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        SettingsSliderRow("Lens amount", "${"%.2f".format(s.glassRefractionAmount)}×", s.glassRefractionAmount, 0f..2.5f) { v ->
                            onUpdateSettings { it.copy(glassRefractionAmount = v) }
                        }
                        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        SettingsSliderRow("Tint", "${"%.2f".format(s.glassTint)}×", s.glassTint, 0f..2.5f) { v ->
                            onUpdateSettings { it.copy(glassTint = v) }
                        }
                        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        SettingsSliderRow("Saturation", "${"%.2f".format(s.glassSaturation)}×", s.glassSaturation, 0.5f..2.5f) { v ->
                            onUpdateSettings { it.copy(glassSaturation = v) }
                        }
                        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        SettingsSliderRow("Brightness", "${"%+.2f".format(s.glassBrightness)}", s.glassBrightness, -0.3f..0.3f) { v ->
                            onUpdateSettings { it.copy(glassBrightness = v) }
                        }
                        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        SettingsSliderRow("Highlight", "${"%.2f".format(s.glassHighlight)}×", s.glassHighlight, 0f..2f) { v ->
                            onUpdateSettings { it.copy(glassHighlight = v) }
                        }
                        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        SettingsToggleRow("Depth effect", s.glassDepthEffect) { v ->
                            onUpdateSettings { it.copy(glassDepthEffect = v) }
                        }
                        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        SettingsToggleRow("Chromatic aberration", s.glassChromaticAberration) { v ->
                            onUpdateSettings { it.copy(glassChromaticAberration = v) }
                        }
                        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        SettingsSliderRow("Bounce", "${"%.2f".format(s.motionBounce)}", s.motionBounce, 0f..1f) { v ->
                            onUpdateSettings { it.copy(motionBounce = v) }
                        }
                        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        SettingsSliderRow("Speed", "×${"%.2f".format(s.motionSpeed)}", s.motionSpeed, 0.4f..2.5f) { v ->
                            onUpdateSettings { it.copy(motionSpeed = v) }
                        }
                        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        SettingsSliderRow("Press swell", "×${"%.2f".format(s.motionPress)}", s.motionPress, 0f..2.5f) { v ->
                            onUpdateSettings { it.copy(motionPress = v) }
                        }
                        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        SettingsSliderRow("Wobble", "×${"%.2f".format(s.motionWobble)}", s.motionWobble, 0f..3f) { v ->
                            onUpdateSettings { it.copy(motionWobble = v) }
                        }
                        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                        SettingsSliderRow("Stretch", "×${"%.2f".format(s.motionStretch)}", s.motionStretch, 0f..1.6f) { v ->
                            onUpdateSettings { it.copy(motionStretch = v) }
                        }
                    }
                }
            }

            Spacer(Modifier.height(36.dp))
        }
    }

    if (qualityPickerOpen) {
        AxioGlassDialog(
            title = "Streaming Quality",
            onDismissRequest = { qualityPickerOpen = false },
            dismissLabel = "Close"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                AudioQuality.entries.forEach { q ->
                    val active = s.audioQuality == q
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) Color.White.copy(alpha = 0.08f) else Color.Transparent)
                            .clickable {
                                onUpdateSettings { it.copy(audioQuality = q) }
                                qualityPickerOpen = false
                            }
                            .padding(horizontal = 10.dp, vertical = 12.dp)
                    ) {
                        Text(q.label, color = AxioColors.TextPrimary, fontSize = 15.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f))
                        if (active) Icon(AxioIcons.Check, contentDescription = null, tint = AxioColors.Accent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    subtitle: String? = null,
    onChange: (Boolean) -> Unit
) {
    val trackColor by animateColorAsState(if (checked) Color(0xFF34C759) else Color(0xFF39393D), tween(220), label = "tgBg")
    val thumbX by animateDpAsState(if (checked) 20.dp else 2.dp, tween(220), label = "tgX")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .springClickable(pressedScale = 0.985f) { onChange(!checked) }
            .padding(vertical = 11.dp)
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, color = Color.White, fontSize = 15.5.sp)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = AxioColors.TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(
            modifier = Modifier
                .width(50.dp)
                .height(30.dp)
                .clip(CircleShape)
                .background(trackColor)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .offset { IntOffset(thumbX.roundToPx(), 2.dp.roundToPx()) }
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

@Composable
private fun SettingsSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(label, color = AxioColors.TextPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(valueLabel, color = AxioColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium, style = TextStyle(fontFeatureSettings = "tnum"))
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = AxioColors.Accent,
                inactiveTrackColor = Color(0xFF39393D)
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        color = AxioColors.TextSecondary,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.4.sp,
        modifier = Modifier.padding(start = 12.dp, bottom = 6.dp)
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AxioColors.Surface)
            .border(0.6.dp, AxioColors.Hairline, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp)
    ) { content() }
}

@Composable
fun UpdateDialog(
    release: ReleaseInfo,
    progress: Float?,
    onInstall: () -> Unit,
    onOpenBrowser: () -> Unit,
    onDismiss: () -> Unit
) {
    AxioGlassDialog(
        title = "Update Available • v${release.versionName}",
        onDismissRequest = onDismiss,
        dismissable = progress == null,
        dismissLabel = "Later",
        extraActionLabel = if (progress == null) "Browser" else null,
        onExtraAction = if (progress == null) onOpenBrowser else null,
        confirmLabel = if (progress == null) "Update Now" else "Downloading…",
        confirmEnabled = progress == null,
        onConfirm = onInstall
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(release.notes.take(420), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, lineHeight = 20.sp)
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = AxioColors.Accent,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth().clip(CircleShape)
                )
                Text("Downloading ${(progress * 100).toInt()}%", color = AxioColors.TextSecondary, fontSize = 12.sp)
            }
        }
    }
}

/**
 * Rebuilt Google / YouTube Music sign-in screen:
 * - Realistic Chrome mobile User-Agent (avoids Google's blocked-WebView rejection)
 * - Live status indicator showing exact sign-in / cookie / verification state
 * - Checks both music.youtube.com and youtube.com cookies and flushes immediately
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GoogleLoginDialog(
    onSignedIn: (cookie: String) -> Unit,
    onDismiss: () -> Unit
) {
    var statusText by remember { mutableStateOf("Sign in with your Google account below") }
    var detected by remember { mutableStateOf(false) }
    var canWebGoBack by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    BackHandler {
        if (canWebGoBack && webViewRef?.canGoBack() == true) {
            webViewRef?.goBack()
        } else {
            onDismiss()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.removeAllViews()
                    wv.destroy()
                }
            }
            webViewRef = null
        }
    }

    fun extractValidCookie(): String? {
        val cm = CookieManager.getInstance()
        cm.flush()
        val ytMusic = cm.getCookie("https://music.youtube.com").orEmpty()
        val ytMain = cm.getCookie("https://www.youtube.com").orEmpty()
        val best = when {
            ytMusic.contains("SAPISID=") || ytMusic.contains("__Secure-3PAPISID=") -> ytMusic
            ytMain.contains("SAPISID=") || ytMain.contains("__Secure-3PAPISID=") -> ytMain
            else -> ""
        }
        return best.takeIf { it.isNotBlank() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AxioColors.Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Sign in with Google", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(statusText, color = if (detected) Color(0xFF34C759) else AxioColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = {
                val cookie = extractValidCookie()
                if (cookie != null) {
                    detected = true
                    statusText = "Session found — verifying…"
                    onSignedIn(cookie)
                } else {
                    statusText = "Not signed in yet — finish login first"
                }
            }) { Text("Done", color = AxioColors.Accent, fontWeight = FontWeight.SemiBold) }
            TextButton(onClick = onDismiss) { Text("Cancel", color = AxioColors.TextSecondary) }
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    webViewRef = this
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    // Standard Chrome Android UA so Google allows sign-in cleanly
                    settings.userAgentString =
                        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.6943.49 Mobile Safari/537.36"
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            canWebGoBack = view?.canGoBack() == true
                        }

                        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                            canWebGoBack = view?.canGoBack() == true
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            canWebGoBack = view?.canGoBack() == true
                            if (detected) return
                            val host = runCatching { android.net.Uri.parse(url.orEmpty()).host?.lowercase().orEmpty() }.getOrDefault("")
                            val cookie = extractValidCookie()
                            if (cookie != null && (host == "music.youtube.com" || host == "www.youtube.com")) {
                                detected = true
                                statusText = "Connected! Verifying profile…"
                                onSignedIn(cookie)
                            }
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true && !detected) {
                                statusText = "Connection error: ${error?.description ?: "check internet"}"
                            }
                        }
                    }
                    loadUrl("https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F")
                }
            }
        )
    }
}
