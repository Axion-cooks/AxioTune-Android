package com.axiotune.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axiotune.app.BuildConfig
import com.axiotune.app.model.AppSettings
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioImage
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.edgeSwipeBack
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.theme.AxioColors
import com.axiotune.app.ui.theme.AxioRadii
import com.axiotune.app.ui.theme.AxioSpacing
import com.axiotune.app.ui.theme.formatBytes

internal enum class SettingsPage(val title: String) {
    HOME("Settings"),
    ACCOUNT("Account"),
    STATS("Listening Stats"),
    PLAYBACK("Playback & Audio"),
    LYRICS("Lyrics"),
    APPEARANCE("Appearance & Glass"),
    STORAGE("Storage & Data"),
    DIAGNOSTICS("Diagnostics"),
    UPDATES("Updates & About")
}

/**
 * Categorized Settings hub with nested sub-pages, animated push/pop transitions,
 * left-edge swipe back, and live summaries for every category.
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
    onOpenEqualizer: () -> Unit = {},
    onExportBackup: () -> String = { "{}" },
    onImportBackup: (String) -> com.axiotune.app.data.BackupImportResult = {
        com.axiotune.app.data.BackupImportResult(false, "Backup unavailable")
    },
    onImportPlaylistUrl: (String) -> Unit = {},
    onImportLibraryCsv: (String, String) -> Unit = { _, _ -> }
) {
    var currentPage by remember { mutableStateOf(SettingsPage.HOME) }
    var dialogOpen by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val totalDownloadBytes = remember(state.downloads) { state.downloads.sumOf { it.sizeBytes } }

    val navigateBack: () -> Unit = {
        if (currentPage != SettingsPage.HOME) {
            currentPage = SettingsPage.HOME
        } else {
            onClose()
        }
    }
    val openPage: (SettingsPage) -> Unit = { target ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        currentPage = target
    }

    BackHandler(enabled = !dialogOpen, onBack = navigateBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AxioColors.Bg)
            .edgeSwipeBack(enabled = !dialogOpen, onBack = navigateBack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        SettingsTopBar(
            page = currentPage,
            hasUpdate = state.availableUpdate != null,
            updateChecking = state.updateChecking,
            onBack = navigateBack,
            onClose = onClose,
            onCheckUpdates = onCheckUpdates
        )

        AnimatedContent(
            targetState = currentPage,
            transitionSpec = {
                val forward = targetState != SettingsPage.HOME
                val enter = fadeIn(tween(200, easing = AxioMotion.EaseOut)) +
                    slideInHorizontally(tween(300, easing = AxioMotion.CollapseEase)) { w ->
                        if (forward) w / 4 else -w / 6
                    }
                val exit = fadeOut(tween(150, easing = AxioMotion.EaseIn)) +
                    slideOutHorizontally(tween(240, easing = AxioMotion.CollapseEase)) { w ->
                        if (forward) -w / 6 else w / 4
                    }
                enter togetherWith exit
            },
            label = "settingsNav",
            modifier = Modifier.weight(1f)
        ) { page ->
            when (page) {
                SettingsPage.HOME -> SettingsHubPage(
                    state = state,
                    totalDownloadBytes = totalDownloadBytes,
                    audioCacheBytes = audioCacheBytes,
                    onOpenPage = openPage,
                    onOpenLogin = onOpenLogin
                )
                SettingsPage.ACCOUNT -> SettingsAccountPage(
                    state = state,
                    onOpenLogin = onOpenLogin,
                    onRefreshAccount = onRefreshAccount,
                    onSignOut = {
                        onSignOut()
                        currentPage = SettingsPage.HOME
                    }
                )
                SettingsPage.STATS -> SettingsStatsPage(state = state)
                SettingsPage.PLAYBACK -> SettingsPlaybackPage(
                    state = state,
                    onUpdateSettings = onUpdateSettings,
                    onStartSleepTimer = onStartSleepTimer,
                    onOpenEqualizer = onOpenEqualizer,
                    onOpenDiagnostics = { openPage(SettingsPage.DIAGNOSTICS) },
                    onDialogVisibleChange = { dialogOpen = it }
                )
                SettingsPage.LYRICS -> SettingsLyricsPage(
                    state = state,
                    onUpdateSettings = onUpdateSettings,
                    onClearLyricsCache = onClearLyricsCache
                )
                SettingsPage.APPEARANCE -> SettingsAppearancePage(
                    state = state,
                    onUpdateSettings = onUpdateSettings
                )
                SettingsPage.STORAGE -> SettingsStoragePage(
                    settings = state.settings,
                    downloadCount = state.downloads.size,
                    downloadBytes = totalDownloadBytes,
                    audioCacheCount = audioCacheCount,
                    audioCacheBytes = audioCacheBytes,
                    historyCount = state.history.size,
                    onUpdateSettings = onUpdateSettings,
                    onClearAudioCache = onClearAudioCache,
                    onClearHistory = onClearHistory,
                    onExportBackup = onExportBackup,
                    onImportBackup = onImportBackup,
                    importProgressText = state.importProgressText,
                    onImportPlaylistUrl = onImportPlaylistUrl,
                    onImportLibraryCsv = onImportLibraryCsv
                )
                SettingsPage.DIAGNOSTICS -> SettingsDiagnosticsPage(state = state)
                SettingsPage.UPDATES -> SettingsUpdatesPage(
                    state = state,
                    onUpdateSettings = onUpdateSettings,
                    onCheckUpdates = onCheckUpdates,
                    onOpenReleases = onOpenReleases
                )
            }
        }
    }
}

@Composable
private fun SettingsTopBar(
    page: SettingsPage,
    hasUpdate: Boolean,
    updateChecking: Boolean,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onCheckUpdates: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AxioSpacing.ScreenHorizontal, vertical = 14.dp)
    ) {
        if (page != SettingsPage.HOME) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .springClickable(pressedScale = 0.92f, onClick = onBack)
                    .padding(end = 8.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Icon(AxioIcons.Back, contentDescription = "Back", tint = AxioColors.Accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(2.dp))
                Text("Settings", color = AxioColors.Accent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.weight(1f))
            Text(
                page.title,
                color = AxioColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.weight(1f))
            Text(
                "Done",
                color = AxioColors.Accent,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.springClickable(pressedScale = 0.9f, onClick = onClose).padding(vertical = 4.dp, horizontal = 4.dp)
            )
        } else {
            Text(
                "Settings",
                color = AxioColors.TextPrimary,
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.7).sp,
                modifier = Modifier.weight(1f)
            )
            if (hasUpdate) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(AxioColors.Success.copy(alpha = 0.20f))
                        .border(0.6.dp, AxioColors.Success.copy(alpha = 0.55f), CircleShape)
                        .springClickable(enabled = !updateChecking, pressedScale = 0.90f, onClick = onCheckUpdates)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Update", color = Color(0xFF5CE07E), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
    }
}

@Composable
private fun SettingsHubPage(
    state: PlayerUiState,
    totalDownloadBytes: Long,
    audioCacheBytes: Long,
    onOpenPage: (SettingsPage) -> Unit,
    onOpenLogin: () -> Unit
) {
    val s = state.settings
    val playbackSummary = buildString {
        append(s.playerStyle.label)
        append(" • ")
        val stRem = state.sleepTimerRemainingSec
        if (stRem != null) append("Sleep %d:%02d".format(stRem / 60, stRem % 60))
        else append(s.audioQuality.label)
    }
    val lyricsSummary = buildString {
        append(if (s.lyricsBoldFont) "Bold font" else "Regular font")
        append(" • ${s.lyricsFontSize.toInt()} sp")
        if (s.showLyricsGlow) append(" • Glow")
    }
    val appearanceSummary = "${s.glassPreset.label} glass • ${s.motionPreset.label} motion"
    val storageSummary = "${state.downloads.size} offline (${formatBytes(totalDownloadBytes)}) • ${formatBytes(audioCacheBytes)} cached"
    val diagHasIssue = state.playbackDiag.contains("YT:", true) ||
        state.playbackDiag.contains("ERR", true) ||
        state.playbackDiag.contains("Stalled", true)
    val diagSummary = when {
        state.playbackDiag.isBlank() -> "Idle"
        diagHasIssue -> "Last track had an error • Tap to inspect"
        else -> state.playbackDiag.lineSequence().firstOrNull().orEmpty().take(42)
    }
    val updatesSummary = if (state.availableUpdate != null) {
        "v${state.availableUpdate.versionName} available"
    } else {
        "AxioTune v${BuildConfig.VERSION_NAME} • Up to date"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AxioSpacing.ScreenHorizontal)
    ) {
        // Account Hero Card
        SettingsCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .springClickable(pressedScale = 0.985f) {
                        if (state.isLoggedIn) onOpenPage(SettingsPage.ACCOUNT) else onOpenLogin()
                    }
                    .padding(vertical = 15.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(50.dp).clip(CircleShape).background(AxioColors.SurfaceRaised)
                ) {
                    if (state.isLoggedIn && state.accountProfile.avatarUrl.isNotBlank()) {
                        AxioImage(state.accountProfile.avatarUrl, "Account avatar", shape = CircleShape, modifier = Modifier.fillMaxSize(), showFallbackIcon = false)
                    } else {
                        Icon(AxioIcons.User, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val title = when {
                        state.authVerifying -> "Verifying session…"
                        state.isLoggedIn -> state.accountProfile.name.ifBlank { "YouTube Music Connected" }
                        else -> "Sign in to YouTube Music"
                    }
                    Text(title, color = AxioColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (state.isLoggedIn) AxioColors.Success else Color(0xFF70707A))
                        )
                        Text(
                            text = when {
                                state.isLoggedIn -> state.accountProfile.email.ifBlank { "Account synced" }
                                else -> "Sync playlists & home feed"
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
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text("Sign in", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(17.dp))
                }
            }
        }

        Spacer(Modifier.height(26.dp))
        SectionLabel("EXPERIENCE")
        SettingsCard {
            SettingsNavRow(
                icon = AxioIcons.Headphones,
                iconTint = AxioColors.Accent,
                title = "Playback & Audio",
                subtitle = playbackSummary,
                onClick = { onOpenPage(SettingsPage.PLAYBACK) }
            )
            SettingsDivider()
            SettingsNavRow(
                icon = AxioIcons.Lyrics,
                iconTint = Color(0xFF6BA6FF),
                title = "Lyrics",
                subtitle = lyricsSummary,
                onClick = { onOpenPage(SettingsPage.LYRICS) }
            )
            SettingsDivider()
            SettingsNavRow(
                icon = AxioIcons.Sliders,
                iconTint = Color(0xFF5CE1E6),
                title = "Appearance & Glass",
                subtitle = appearanceSummary,
                onClick = { onOpenPage(SettingsPage.APPEARANCE) }
            )
        }

        Spacer(Modifier.height(26.dp))
        SectionLabel("SYSTEM")
        SettingsCard {
            SettingsNavRow(
                icon = AxioIcons.StarOutline,
                iconTint = Color(0xFFFFC14D),
                title = "Listening Stats",
                subtitle = "${state.playCounts.values.sum().coerceAtLeast(state.history.size)} plays • ${state.likes.size} liked",
                onClick = { onOpenPage(SettingsPage.STATS) }
            )
            SettingsDivider()
            SettingsNavRow(
                icon = AxioIcons.Download,
                iconTint = AxioColors.Success,
                title = "Storage & Data",
                subtitle = storageSummary,
                onClick = { onOpenPage(SettingsPage.STORAGE) }
            )
            SettingsDivider()
            SettingsNavRow(
                icon = AxioIcons.DotsGrid,
                iconTint = if (diagHasIssue) Color(0xFFFFB020) else Color(0xFF9E9EAC),
                title = "Playback Diagnostics",
                subtitle = diagSummary,
                subtitleColor = if (diagHasIssue) Color(0xFFFFC14D) else AxioColors.TextSecondary,
                onClick = { onOpenPage(SettingsPage.DIAGNOSTICS) }
            )
            SettingsDivider()
            SettingsNavRow(
                icon = AxioIcons.Refresh,
                iconTint = if (state.availableUpdate != null) AxioColors.Success else Color(0xFF9E9EAC),
                title = "Updates & About",
                subtitle = updatesSummary,
                subtitleColor = if (state.availableUpdate != null) Color(0xFF5CE07E) else AxioColors.TextSecondary,
                onClick = { onOpenPage(SettingsPage.UPDATES) }
            )
        }

        Spacer(Modifier.height(28.dp))
        Text(
            text = "AxioTune v${BuildConfig.VERSION_NAME}",
            color = AxioColors.TextSecondary.copy(alpha = 0.65f),
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun SettingsAccountPage(
    state: PlayerUiState,
    onOpenLogin: () -> Unit,
    onRefreshAccount: () -> Unit,
    onSignOut: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AxioSpacing.ScreenHorizontal)
    ) {
        SettingsCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(56.dp).clip(CircleShape).background(AxioColors.SurfaceRaised)
                ) {
                    if (state.isLoggedIn && state.accountProfile.avatarUrl.isNotBlank()) {
                        AxioImage(state.accountProfile.avatarUrl, "Account avatar", shape = CircleShape, modifier = Modifier.fillMaxSize(), showFallbackIcon = false)
                    } else {
                        Icon(AxioIcons.User, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        state.accountProfile.name.ifBlank { "YouTube Music Connected" },
                        color = AxioColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(AxioColors.Success))
                        Text(
                            state.accountProfile.email.ifBlank { "Session active" },
                            color = AxioColors.TextSecondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        SectionLabel("SESSION")
        SettingsCard {
            if (state.isLoggedIn) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onRefreshAccount).padding(vertical = 14.dp)
                ) {
                    Text("Verify & refresh account", color = AxioColors.TextPrimary, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                    Icon(AxioIcons.Refresh, contentDescription = null, tint = AxioColors.Accent, modifier = Modifier.size(18.dp))
                }
                SettingsDivider()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onSignOut).padding(vertical = 14.dp)
                ) {
                    Text("Sign out", color = AxioColors.Accent, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onOpenLogin).padding(vertical = 14.dp)
                ) {
                    Text("Sign in with Google", color = AxioColors.Accent, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(16.dp))
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun SettingsStoragePage(
    settings: AppSettings,
    downloadCount: Int,
    downloadBytes: Long,
    audioCacheCount: Int,
    audioCacheBytes: Long,
    historyCount: Int,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onClearAudioCache: () -> Unit,
    onClearHistory: () -> Unit,
    onExportBackup: () -> String,
    onImportBackup: (String) -> com.axiotune.app.data.BackupImportResult,
    importProgressText: String = "",
    onImportPlaylistUrl: (String) -> Unit = {},
    onImportLibraryCsv: (String, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    var linkDialogOpen by remember { mutableStateOf(false) }
    var importLinkInput by remember { mutableStateOf("") }
    val maxCacheBytes = 200f * 1024f * 1024f
    val cacheFrac = (audioCacheBytes / maxCacheBytes).coerceIn(0f, 1f)
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(onExportBackup().toByteArray(Charsets.UTF_8))
                } != null
            }.getOrDefault(false)
            android.widget.Toast.makeText(
                context,
                if (ok) "Backup exported" else "Could not write backup file",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!raw.isNullOrBlank()) {
                onImportBackup(raw)
            }
        }
    }
    val csvImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!raw.isNullOrBlank()) {
                val displayName = uri.lastPathSegment
                    ?.substringAfterLast('/')
                    ?.substringBeforeLast('.')
                    ?.replace('_', ' ')
                    ?.takeIf { it.isNotBlank() }
                    ?: "Imported Library"
                onImportLibraryCsv(raw, displayName)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AxioSpacing.ScreenHorizontal)
    ) {
        SectionLabel("USAGE")
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Offline Downloads", color = AxioColors.TextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                    Text("$downloadCount saved tracks", color = AxioColors.TextSecondary, fontSize = 12.sp)
                }
                Text(formatBytes(downloadBytes), color = AxioColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, style = TextStyle(fontFeatureSettings = "tnum"))
            }
            SettingsDivider()
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Audio Cache", color = AxioColors.TextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                        Text("$audioCacheCount cached • 200 MB limit", color = AxioColors.TextSecondary, fontSize = 12.sp)
                    }
                    Text(formatBytes(audioCacheBytes), color = AxioColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, style = TextStyle(fontFeatureSettings = "tnum"))
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(AxioColors.SurfaceRaised)
                ) {
                    if (cacheFrac > 0.01f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(cacheFrac)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(AxioColors.Success)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        SectionLabel("IMPORT LIBRARY")
        SettingsCard {
            if (importProgressText.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                ) {
                    CircularProgressIndicator(
                        color = AxioColors.Accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(importProgressText, color = AxioColors.TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SettingsDivider()
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f) {
                    linkDialogOpen = true
                }.padding(vertical = 14.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Import playlist from link", color = AxioColors.TextPrimary, fontSize = 15.5.sp)
                    Text("Spotify, Apple Music, YouTube Music, or SoundCloud", color = AxioColors.TextSecondary, fontSize = 12.sp)
                }
                Text("Paste", color = AxioColors.Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
            SettingsDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f) {
                    csvImportLauncher.launch(arrayOf("text/*", "text/csv", "application/csv", "*/*"))
                }.padding(vertical = 14.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Import CSV / song list", color = AxioColors.TextPrimary, fontSize = 15.5.sp)
                    Text("Exportify, Soundiiz, or plain Title - Artist text file", color = AxioColors.TextSecondary, fontSize = 12.sp)
                }
                Text("Pick file", color = AxioColors.Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(24.dp))
        SectionLabel("DOWNLOADS & BACKUP")
        SettingsCard {
            SettingsToggleRow(
                label = "Wi-Fi only downloads",
                subtitle = "Prevent saving songs on mobile data",
                checked = settings.wifiOnlyDownloads
            ) { v -> onUpdateSettings { it.copy(wifiOnlyDownloads = v) } }
            SettingsDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f) {
                    exportLauncher.launch("axiotune-backup.json")
                }.padding(vertical = 14.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Export backup (JSON)", color = AxioColors.TextPrimary, fontSize = 15.5.sp)
                    Text("Playlists, likes, history & settings (no login cookies)", color = AxioColors.TextSecondary, fontSize = 12.sp)
                }
                Text("Export", color = AxioColors.Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
            SettingsDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f) {
                    importLauncher.launch(arrayOf("application/json", "*/*"))
                }.padding(vertical = 14.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Import backup (JSON)", color = AxioColors.TextPrimary, fontSize = 15.5.sp)
                    Text("Restore from a saved AxioTune backup file", color = AxioColors.TextSecondary, fontSize = 12.sp)
                }
                Text("Import", color = AxioColors.Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(24.dp))
        SectionLabel("MANAGE")
        SettingsCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onClearAudioCache).padding(vertical = 14.dp)
            ) {
                Text("Clear audio cache", color = AxioColors.TextPrimary, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                Text("Clear", color = AxioColors.Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
            SettingsDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onClearHistory).padding(vertical = 14.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Clear listening history", color = AxioColors.TextPrimary, fontSize = 15.5.sp)
                    Text("$historyCount played songs", color = AxioColors.TextSecondary, fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                }
                Text("Clear", color = AxioColors.Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(28.dp))
    }

    if (linkDialogOpen) {
        val fieldColors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AxioColors.Accent,
            unfocusedBorderColor = AxioColors.HairlineStrong,
            focusedTextColor = AxioColors.TextPrimary,
            unfocusedTextColor = AxioColors.TextPrimary,
            cursorColor = AxioColors.Accent
        )
        com.axiotune.app.ui.components.AxioGlassDialog(
            title = "Import Playlist",
            onDismissRequest = { linkDialogOpen = false; importLinkInput = "" },
            confirmLabel = "Import",
            confirmEnabled = importLinkInput.trim().isNotBlank(),
            onConfirm = {
                val u = importLinkInput.trim()
                linkDialogOpen = false
                importLinkInput = ""
                onImportPlaylistUrl(u)
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Paste a public Spotify, Apple Music, YouTube Music, or SoundCloud playlist/album link.",
                    color = AxioColors.TextSecondary,
                    fontSize = 12.5.sp
                )
                androidx.compose.material3.OutlinedTextField(
                    value = importLinkInput,
                    onValueChange = { importLinkInput = it },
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

@Composable
private fun SettingsDiagnosticsPage(state: PlayerUiState) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AxioSpacing.ScreenHorizontal)
    ) {
        SectionLabel("LAST PLAYBACK TRACE")
        SettingsCard {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                Text(
                    state.playbackDiag.ifBlank { "Idle — play a track to inspect stream resolution" },
                    color = AxioColors.TextPrimary,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            if (state.nextPreloadDiag.isNotBlank()) {
                SettingsDivider()
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                    Text("NEXT TRACK PRELOAD", color = AxioColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        state.nextPreloadDiag,
                        color = AxioColors.TextPrimary,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        SectionLabel("STATUS CODE GUIDE")
        SettingsCard {
            val legend = listOf(
                "LR" to "YouTube returned Login Required for that client",
                "UP" to "Track marked Unplayable by YouTube",
                "TMO / NET" to "Request timed out or network failed",
                "400 / 403 / 429" to "HTTP rejection from YouTube endpoint",
                "cipher / noURL" to "No direct stream URL returned"
            )
            legend.forEachIndexed { idx, (code, desc) ->
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)
                ) {
                    Text(
                        code,
                        color = AxioColors.Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.width(104.dp)
                    )
                    Text(desc, color = AxioColors.TextSecondary, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                }
                if (idx < legend.lastIndex) SettingsDivider()
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun SettingsUpdatesPage(
    state: PlayerUiState,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onCheckUpdates: () -> Unit,
    onOpenReleases: () -> Unit
) {
    val s = state.settings
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AxioSpacing.ScreenHorizontal)
    ) {
        SectionLabel("VERSION")
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("AxioTune", color = AxioColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("GitHub Releases", color = AxioColors.TextSecondary, fontSize = 12.sp)
                }
                Text(
                    "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    color = AxioColors.TextSecondary,
                    fontSize = 13.sp,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        SectionLabel("UPDATES")
        SettingsCard {
            SettingsToggleRow("Auto-check updates", s.autoCheckUpdates) { v ->
                onUpdateSettings { it.copy(autoCheckUpdates = v) }
            }
            SettingsDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .springClickable(enabled = !state.updateChecking, pressedScale = 0.98f, onClick = onCheckUpdates)
                    .padding(vertical = 14.dp)
            ) {
                Text("Check for Updates", color = AxioColors.TextPrimary, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                Text(if (state.updateChecking) "Checking…" else "Check", color = AxioColors.Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
            SettingsDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onOpenReleases).padding(vertical = 14.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Download APK from GitHub", color = AxioColors.TextPrimary, fontSize = 15.5.sp)
                    Text("Open Releases page in browser", color = AxioColors.TextSecondary, fontSize = 12.sp)
                }
                Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
internal fun SettingsNavRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    subtitleColor: Color = AxioColors.TextSecondary,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .springClickable(pressedScale = 0.985f, onClick = onClick)
            .padding(vertical = 13.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(iconTint.copy(alpha = 0.16f))
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(13.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = AxioColors.TextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(1.dp))
            Text(subtitle, color = subtitleColor, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(16.dp))
    }
}

@Composable
internal fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    subtitle: String? = null,
    onChange: (Boolean) -> Unit
) {
    val trackColor by animateColorAsState(if (checked) AxioColors.Success else Color(0xFF39393D), tween(220), label = "tgBg")
    val thumbX by animateDpAsState(if (checked) 20.dp else 2.dp, tween(220), label = "tgX")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .springClickable(pressedScale = 0.985f) { onChange(!checked) }
            .padding(vertical = 12.dp)
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, color = AxioColors.TextPrimary, fontSize = 15.5.sp)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(1.dp))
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
internal fun SettingsSliderRow(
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
internal fun SectionLabel(text: String) {
    Text(
        text,
        color = AxioColors.TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.5.sp,
        modifier = Modifier.padding(start = 12.dp, bottom = 7.dp)
    )
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
}

@Composable
internal fun SettingsCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AxioRadii.Large))
            .background(AxioColors.Surface)
            .border(0.6.dp, AxioColors.Hairline, RoundedCornerShape(AxioRadii.Large))
            .padding(horizontal = 16.dp)
    ) { content() }
}
