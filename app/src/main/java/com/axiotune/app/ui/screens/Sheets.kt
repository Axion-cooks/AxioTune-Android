package com.axiotune.app.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.axiotune.app.BuildConfig
import com.axiotune.app.model.PlayerStyle
import com.axiotune.app.model.ReleaseInfo
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.TrackRow
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.components.staggerEnter
import com.axiotune.app.ui.theme.AxioColors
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
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.12f))
                    .springClickable(pressedScale = 0.88f, onClick = onClose)
            ) {
                Icon(AxioIcons.Down, contentDescription = "Close queue", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        if (cur != null) {
            Text("NOW PLAYING", color = AxioColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            TrackRow(track = cur, isOffline = state.downloads.any { it.track.id == cur.id }, onClick = onClose, showDivider = false)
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
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleLike: () -> Unit,
    onDownloadOrDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AxioColors.SurfaceHigh,
        title = {
            Column {
                Text(track.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(track.artist, color = AxioColors.TextSecondary, fontSize = 13.5.sp, maxLines = 1)
            }
        },
        text = {
            Column {
                SheetActionRow("Play Next") { onPlayNext(); onDismiss() }
                SheetActionRow("Add to Queue") { onAddToQueue(); onDismiss() }
                SheetActionRow(if (isLiked) "Remove Like" else "Like Song") { onToggleLike(); onDismiss() }
                SheetActionRow(if (isDownloaded) "Delete Offline Copy" else "Download Offline") { onDownloadOrDelete(); onDismiss() }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = AxioColors.Accent) }
        }
    )
}

@Composable
private fun SheetActionRow(label: String, onClick: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Text(label, color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(vertical = 13.dp))
        HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
    }
}

@Composable
fun SettingsScreen(
    state: PlayerUiState,
    onClose: () -> Unit,
    onSelectStyle: (PlayerStyle) -> Unit,
    onCheckUpdates: () -> Unit,
    onOpenLogin: () -> Unit,
    onSignOut: () -> Unit
) {
    val totalBytes = state.downloads.sumOf { it.sizeBytes }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AxioColors.Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Settings", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("Done", color = AxioColors.Accent, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onClose).padding(8.dp))
        }
        Spacer(Modifier.height(18.dp))

        SectionLabel("PLAYER STYLE")
        SettingsCard {
            PlayerStyle.entries.forEachIndexed { idx, style ->
                val selected = state.playerStyle == style
                val activeColor by animateColorAsState(if (selected) AxioColors.Accent else Color.Transparent, tween(200), label = "styleActive")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f) { onSelectStyle(style) }.padding(vertical = 12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(style.label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Text(style.subtitle, color = AxioColors.TextSecondary, fontSize = 12.5.sp)
                    }
                    Text("Active", color = activeColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                if (idx < PlayerStyle.entries.lastIndex) HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
            }
        }

        Spacer(Modifier.height(18.dp))
        SectionLabel("ACCOUNT")
        SettingsCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { if (state.isLoggedIn) onSignOut() else onOpenLogin() }
                    .padding(vertical = 12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (state.isLoggedIn) "YouTube Music Connected" else "Sign in with Google",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        if (state.isLoggedIn) (state.accountEmail.ifBlank { "Tap to sign out" }) else "Sync YouTube Music session cookies",
                        color = AxioColors.TextSecondary,
                        fontSize = 12.5.sp
                    )
                }
                Text(if (state.isLoggedIn) "Sign out" else "Connect", color = AxioColors.Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(Modifier.height(18.dp))
        SectionLabel("UPDATES & STORAGE")
        SettingsCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(onClick = onCheckUpdates).padding(vertical = 12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Check for Updates", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text("AxioTune v${BuildConfig.VERSION_NAME} • GitHub Releases", color = AxioColors.TextSecondary, fontSize = 12.5.sp)
                }
                Text(if (state.updateChecking) "Checking…" else "Check", color = AxioColors.Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
            HorizontalDivider(color = AxioColors.Hairline, thickness = 0.5.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
            ) {
                Text("Offline Downloads", color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Text("${state.downloads.size} tracks • ${formatBytes(totalBytes)}", color = AxioColors.TextSecondary, fontSize = 13.5.sp)
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = AxioColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp, bottom = 6.dp))
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AxioColors.SurfaceHigh)
            .padding(horizontal = 16.dp)
    ) { content() }
}

@Composable
fun UpdateDialog(
    release: ReleaseInfo,
    progress: Float?,
    onInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (progress == null) onDismiss() },
        containerColor = AxioColors.SurfaceHigh,
        title = { Text("Update Available • v${release.versionName}", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(release.notes.take(400), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress },
                        color = AxioColors.Accent,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Downloading ${(progress * 100).toInt()}%", color = AxioColors.TextSecondary, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onInstall,
                enabled = progress == null,
                colors = ButtonDefaults.buttonColors(containerColor = AxioColors.Accent)
            ) {
                Text(if (progress == null) "Update Now" else "Downloading…", color = Color.White)
            }
        },
        dismissButton = {
            if (progress == null) {
                TextButton(onClick = onDismiss) { Text("Later", color = AxioColors.TextSecondary) }
            }
        }
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GoogleLoginDialog(
    onSignedIn: (cookie: String, email: String) -> Unit,
    onDismiss: () -> Unit
) {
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
            Text("Sign in with Google", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                val cookie = CookieManager.getInstance().getCookie("https://music.youtube.com").orEmpty()
                if (cookie.contains("SAPISID") || cookie.contains("__Secure-3PAPISID")) {
                    onSignedIn(cookie, "YouTube Music Account")
                } else {
                    onDismiss()
                }
            }) { Text("Done", color = AxioColors.Accent, fontWeight = FontWeight.SemiBold) }
            TextButton(onClick = onDismiss) { Text("Cancel", color = AxioColors.TextSecondary) }
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            val cookie = CookieManager.getInstance().getCookie("https://music.youtube.com").orEmpty()
                            if (url != null && url.startsWith("https://music.youtube.com") &&
                                (cookie.contains("SAPISID=") || cookie.contains("__Secure-3PAPISID="))
                            ) {
                                onSignedIn(cookie, "YouTube Music Account")
                            }
                        }
                    }
                    loadUrl("https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F")
                }
            }
        )
    }
}
