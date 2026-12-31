package com.axiotune.app.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.axiotune.app.model.LocalPlaylist
import com.axiotune.app.model.ReleaseInfo
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioGlassDialog
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.AxioMotion
import com.axiotune.app.ui.components.FrostedGlassBox
import com.axiotune.app.ui.components.TrackRow
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.components.staggerEnter
import com.axiotune.app.ui.theme.AxioColors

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
            shape = RoundedCornerShape(26.dp),
            blurRadius = 36f,
            overlayColor = Color(0xEC111116),
            tintAlphaWhenBlurred = 0.72f,
            minTintAlpha = 0.54f,
            borderWidth = 0.9.dp,
            borderTopAlpha = 0.38f,
            borderBottomAlpha = 0.10f,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                // Artwork thumbnail header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                ) {
                    com.axiotune.app.ui.components.AxioImage(
                        url = track.coverUrl,
                        contentDescription = track.title,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .size(48.dp)
                            .border(0.6.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, color = Color(0xFFF6F2EA), fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(1.dp))
                        Text(track.artist, color = AxioColors.TextSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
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
                            // 4-tile quick action strip
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                            ) {
                                QuickActionTile(
                                    icon = if (isLiked) AxioIcons.HeartFilled else AxioIcons.HeartOutline,
                                    label = if (isLiked) "Liked" else "Like",
                                    tint = if (isLiked) AxioColors.Accent else Color(0xFFF2EFE9),
                                    bgColor = if (isLiked) AxioColors.Accent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f),
                                    onClick = { onToggleLike(); onDismiss() },
                                    modifier = Modifier.weight(1f)
                                )
                                QuickActionTile(
                                    icon = AxioIcons.Play,
                                    label = "Next",
                                    tint = Color(0xFFF2EFE9),
                                    bgColor = Color.White.copy(alpha = 0.06f),
                                    onClick = { onPlayNext(); onDismiss() },
                                    modifier = Modifier.weight(1f)
                                )
                                val dlLabel = when {
                                    downloadProgress != null -> "${(downloadProgress * 100).toInt().coerceIn(0, 100)}%"
                                    isDownloaded -> "Saved"
                                    else -> "Save"
                                }
                                QuickActionTile(
                                    icon = if (isDownloaded) AxioIcons.OfflineCheck else AxioIcons.Download,
                                    label = dlLabel,
                                    tint = if (isDownloaded) Color(0xFF7FD1AE) else Color(0xFFF2EFE9),
                                    bgColor = if (isDownloaded) Color(0xFF233A32) else Color.White.copy(alpha = 0.06f),
                                    onClick = { onDownloadOrDelete(); onDismiss() },
                                    modifier = Modifier.weight(1f)
                                )
                                QuickActionTile(
                                    icon = AxioIcons.Globe,
                                    label = "Share",
                                    tint = Color(0xFFF2EFE9),
                                    bgColor = Color.White.copy(alpha = 0.06f),
                                    onClick = { onShare(); onDismiss() },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                            SheetActionRow(AxioIcons.Queue, "Add to Queue") { onAddToQueue(); onDismiss() }
                            if (localPlaylists.isNotEmpty()) {
                                SheetActionRow(AxioIcons.Plus, "Add to Playlist", trailingChevron = true) { playlistPickerOpen = true }
                            }
                            SheetActionRow(AxioIcons.Headphones, "Open in YouTube Music") { onOpenInYtMusic(); onDismiss() }
                            SheetActionRow(AxioIcons.Sliders, "Player Theme") { onDismiss(); onOpenSettings() }
                            if (isDownloaded) {
                                SheetActionRow(AxioIcons.Download, "Remove Offline Copy", tint = Color(0xFFFF7A88)) {
                                    onDownloadOrDelete(); onDismiss()
                                }
                            }
                        } else {
                            HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
                            Text("Add to playlist", color = AxioColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 260.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                localPlaylists.forEach { pl ->
                                    SheetActionRow(AxioIcons.Library, pl.name) { onAddToPlaylist(pl.id); onDismiss() }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(13.dp))
                        .springClickable(pressedScale = 0.96f) {
                            if (playlistPickerOpen) playlistPickerOpen = false else onDismiss()
                        }
                ) {
                    Text(if (playlistPickerOpen) "Back" else "Close", color = Color(0xFFF2EFE9), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    bgColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .height(60.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(0.6.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
            .springClickable(pressedScale = 0.92f, onClick = onClick)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, color = tint, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun SheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = Color(0xFFF2EFE9),
    trailingChevron: Boolean = false,
    onClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.5.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(12.dp))
            Text(label, color = tint, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (trailingChevron) {
                Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(16.dp))
            }
        }
        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
    }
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
