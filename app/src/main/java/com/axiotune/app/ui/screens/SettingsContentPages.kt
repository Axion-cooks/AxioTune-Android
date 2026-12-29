package com.axiotune.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axiotune.app.model.AppSettings
import com.axiotune.app.model.AudioQuality
import com.axiotune.app.model.GlassPreset
import com.axiotune.app.model.MotionPreset
import com.axiotune.app.model.PlayerStyle
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioGlassDialog
import com.axiotune.app.ui.components.AxioIcons
import com.axiotune.app.ui.components.FrostedGlassBox
import com.axiotune.app.ui.components.springClickable
import com.axiotune.app.ui.theme.AxioColors
import com.axiotune.app.ui.theme.AxioFontFamily
import com.axiotune.app.ui.theme.AxioSpacing
import com.axiotune.app.ui.theme.LyricsBoldFontFamily

@Composable
internal fun SettingsPlaybackPage(
    state: PlayerUiState,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onStartSleepTimer: (Int) -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onDialogVisibleChange: (Boolean) -> Unit
) {
    val s = state.settings
    var qualityPickerOpen by remember { mutableStateOf(false) }
    var mobileQualityPickerOpen by remember { mutableStateOf(false) }
    var sleepPickerOpen by remember { mutableStateOf(false) }

    val setQualityOpen: (Boolean) -> Unit = {
        qualityPickerOpen = it
        onDialogVisibleChange(it || mobileQualityPickerOpen || sleepPickerOpen)
    }
    val setMobileQualityOpen: (Boolean) -> Unit = {
        mobileQualityPickerOpen = it
        onDialogVisibleChange(qualityPickerOpen || it || sleepPickerOpen)
    }
    val setSleepOpen: (Boolean) -> Unit = {
        sleepPickerOpen = it
        onDialogVisibleChange(qualityPickerOpen || mobileQualityPickerOpen || it)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AxioSpacing.ScreenHorizontal)
    ) {
        SectionLabel("PLAYER THEME")
        SettingsCard {
            PlayerStyle.entries.forEachIndexed { idx, style ->
                val selected = s.playerStyle == style
                val checkTint by animateColorAsState(if (selected) AxioColors.Accent else Color.Transparent, tween(200), label = "scTint")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .springClickable(pressedScale = 0.985f) {
                            onUpdateSettings { it.copy(playerStyle = style) }
                        }
                        .padding(vertical = 13.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(style.label, color = AxioColors.TextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(1.dp))
                        Text(style.subtitle, color = AxioColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(AxioIcons.Check, contentDescription = if (selected) "Active" else null, tint = checkTint, modifier = Modifier.size(19.dp))
                }
                if (idx < PlayerStyle.entries.lastIndex) SettingsDivider()
            }
        }

        Spacer(Modifier.height(24.dp))
        SectionLabel("AUDIO & QUEUE")
        SettingsCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f) { setQualityOpen(true) }.padding(vertical = 13.dp)
            ) {
                Text("Wi-Fi quality", color = AxioColors.TextPrimary, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                Text(s.audioQuality.label, color = AxioColors.TextSecondary, fontSize = 13.5.sp)
                Spacer(Modifier.width(4.dp))
                Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(16.dp))
            }
            SettingsDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f) { setMobileQualityOpen(true) }.padding(vertical = 13.dp)
            ) {
                Text("Mobile data quality", color = AxioColors.TextPrimary, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                Text(s.mobileAudioQuality.label, color = AxioColors.TextSecondary, fontSize = 13.5.sp)
                Spacer(Modifier.width(4.dp))
                Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(16.dp))
            }
            SettingsDivider()
            SettingsToggleRow(
                label = "Offline mode",
                subtitle = "Play downloaded & cached songs only",
                checked = s.offlineMode
            ) { v -> onUpdateSettings { it.copy(offlineMode = v) } }
            SettingsDivider()
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Text("Playback speed", color = AxioColors.TextPrimary, fontSize = 15.5.sp)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(0.75f, 1.0f, 1.25f, 1.5f).forEach { spd ->
                        val active = kotlin.math.abs(s.playbackSpeed - spd) < 0.02f
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) AxioColors.Accent else AxioColors.SurfaceRaised)
                                .springClickable(pressedScale = 0.92f) {
                                    onUpdateSettings { it.copy(playbackSpeed = spd) }
                                }
                        ) {
                            val lbl = if (spd == 1.0f) "1.0×" else "${spd}×"
                            Text(lbl, color = Color.White, fontSize = 12.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }
            SettingsDivider()
            SettingsToggleRow(
                label = "Skip silence",
                subtitle = "Tighten quiet gaps between phrases",
                checked = s.skipSilence
            ) { v -> onUpdateSettings { it.copy(skipSilence = v) } }
            SettingsDivider()
            SettingsToggleRow(
                label = "Loudness normalization",
                subtitle = "Gentle boost for quieter tracks",
                checked = s.normalizeAudio
            ) { v -> onUpdateSettings { it.copy(normalizeAudio = v) } }
            SettingsDivider()
            SettingsToggleRow(
                label = "Show audio format tag",
                subtitle = "Display OPUS / AAC / speed badge on player",
                checked = s.showAudioFormatBadge
            ) { v -> onUpdateSettings { it.copy(showAudioFormatBadge = v) } }
            SettingsDivider()
            SettingsToggleRow(
                label = "Autoplay radio queue",
                subtitle = "Queue similar songs automatically",
                checked = s.autoplay
            ) { v -> onUpdateSettings { it.copy(autoplay = v) } }
            SettingsDivider()
            SettingsToggleRow(
                label = "Crossfade transitions",
                subtitle = "Smooth 2.4s fade between tracks",
                checked = s.crossfade
            ) { v -> onUpdateSettings { it.copy(crossfade = v) } }
            SettingsDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f) { setSleepOpen(true) }.padding(vertical = 13.dp)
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
            SettingsDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onOpenEqualizer).padding(vertical = 13.dp)
            ) {
                Text("Equalizer", color = AxioColors.TextPrimary, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                Text("System EQ", color = AxioColors.TextSecondary, fontSize = 13.5.sp)
                Spacer(Modifier.width(4.dp))
                Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(16.dp))
            }
        }

        Spacer(Modifier.height(24.dp))
        SectionLabel("TROUBLESHOOTING")
        SettingsCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onOpenDiagnostics).padding(vertical = 13.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Playback Diagnostics", color = AxioColors.TextPrimary, fontSize = 15.5.sp)
                    Text("Inspect stream resolution & preload status", color = AxioColors.TextSecondary, fontSize = 12.sp)
                }
                Icon(AxioIcons.ChevronRight, contentDescription = null, tint = AxioColors.TextSecondary, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.height(28.dp))
    }

    if (qualityPickerOpen) {
        AxioGlassDialog(
            title = "Wi-Fi Streaming Quality",
            onDismissRequest = { setQualityOpen(false) },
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
                                setQualityOpen(false)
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

    if (mobileQualityPickerOpen) {
        AxioGlassDialog(
            title = "Mobile Data Quality",
            onDismissRequest = { setMobileQualityOpen(false) },
            dismissLabel = "Close"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                AudioQuality.entries.forEach { q ->
                    val active = s.mobileAudioQuality == q
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) Color.White.copy(alpha = 0.08f) else Color.Transparent)
                            .clickable {
                                onUpdateSettings { it.copy(mobileAudioQuality = q) }
                                setMobileQualityOpen(false)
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

    if (sleepPickerOpen) {
        AxioGlassDialog(
            title = "Sleep Timer",
            onDismissRequest = { setSleepOpen(false) },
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
                                setSleepOpen(false)
                            }
                            .padding(horizontal = 10.dp, vertical = 12.dp)
                    ) {
                        Text(label, color = AxioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsLyricsPage(
    state: PlayerUiState,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onClearLyricsCache: () -> Unit
) {
    val s = state.settings
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AxioSpacing.ScreenHorizontal)
    ) {
        // Live typography & glow preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(AxioColors.Surface)
                .border(0.6.dp, AxioColors.Hairline, RoundedCornerShape(16.dp))
                .padding(horizontal = 18.dp, vertical = 20.dp)
        ) {
            val previewSp = s.lyricsFontSize.coerceIn(20f, 32f)
            val previewShadow = if (s.showLyricsGlow) {
                Shadow(color = Color.White.copy(alpha = 0.55f), offset = Offset.Zero, blurRadius = previewSp * 0.42f)
            } else null
            Column(verticalArrangement = Arrangement.spacedBy((4f * s.lyricsLineSpacing).dp)) {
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
                Text(
                    text = "Every beat stays in sync",
                    color = Color.White.copy(alpha = 0.40f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = if (s.lyricsBoldFont) LyricsBoldFontFamily else AxioFontFamily,
                        fontSize = previewSp.sp,
                        fontWeight = if (s.lyricsBoldFont) FontWeight.ExtraBold else FontWeight.SemiBold,
                        letterSpacing = (if (s.lyricsBoldFont) -0.025f else -0.015f).times(previewSp).sp
                    )
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        SectionLabel("STYLE")
        SettingsCard {
            SettingsToggleRow(
                label = "Bold font",
                subtitle = "Heavy display font with tighter spacing",
                checked = s.lyricsBoldFont
            ) { v -> onUpdateSettings { it.copy(lyricsBoldFont = v) } }
            SettingsDivider()
            SettingsToggleRow("Held-word soft glow", s.showLyricsGlow) { v ->
                onUpdateSettings { it.copy(showLyricsGlow = v) }
            }
            SettingsDivider()
            SettingsToggleRow(
                label = "Center-align lyrics",
                subtitle = "Center lyric lines in overlay view",
                checked = s.lyricsCentered
            ) { v -> onUpdateSettings { it.copy(lyricsCentered = v) } }
            SettingsDivider()
            SettingsToggleRow(
                label = "Romanize Hindi lyrics",
                subtitle = "Offline phonetic Hinglish below Devanagari lines",
                checked = s.lyricsRomanize
            ) { v -> onUpdateSettings { it.copy(lyricsRomanize = v) } }
            SettingsDivider()
            SettingsSliderRow(
                label = "Text size",
                valueLabel = "${s.lyricsFontSize.toInt()} sp",
                value = s.lyricsFontSize,
                range = 20f..32f
            ) { v -> onUpdateSettings { it.copy(lyricsFontSize = v) } }
            SettingsDivider()
            SettingsSliderRow(
                label = "Line spacing",
                valueLabel = String.format(java.util.Locale.US, "%.1fx", s.lyricsLineSpacing),
                value = s.lyricsLineSpacing,
                range = 0.6f..2.0f
            ) { v -> onUpdateSettings { it.copy(lyricsLineSpacing = v) } }
        }

        Spacer(Modifier.height(24.dp))
        SectionLabel("BEHAVIOR")
        SettingsCard {
            SettingsToggleRow(
                label = "Show lyrics on player",
                subtitle = "Live mini lyric line below the song title",
                checked = s.showMainPlayerLyrics
            ) { v -> onUpdateSettings { it.copy(showMainPlayerLyrics = v) } }
            SettingsDivider()
            SettingsToggleRow("Keep screen awake", s.keepScreenOnLyrics) { v ->
                onUpdateSettings { it.copy(keepScreenOnLyrics = v) }
            }
        }

        Spacer(Modifier.height(24.dp))
        SectionLabel("CACHE")
        SettingsCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().springClickable(pressedScale = 0.98f, onClick = onClearLyricsCache).padding(vertical = 14.dp)
            ) {
                Text("Clear lyrics cache", color = AxioColors.TextPrimary, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                Text("Clear", color = AxioColors.Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
internal fun SettingsAppearancePage(
    state: PlayerUiState,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit
) {
    val s = state.settings
    var advancedOpen by remember { mutableStateOf(false) }
    val advChevronRot by animateFloatAsState(
        targetValue = if (advancedOpen) 90f else 0f,
        animationSpec = tween(220),
        label = "advChev"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AxioSpacing.ScreenHorizontal)
    ) {
        SectionLabel("DISPLAY & POSTERS")
        SettingsCard {
            SettingsToggleRow("Ambient artwork blur", s.ambientBlur) { v ->
                onUpdateSettings { it.copy(ambientBlur = v) }
            }
            SettingsDivider()
            SettingsToggleRow(
                label = "Animated video posters",
                subtitle = "Cached looping cover videos when available",
                checked = s.videoPosters
            ) { v -> onUpdateSettings { it.copy(videoPosters = v) } }
            SettingsDivider()
            SettingsSliderRow(
                label = "Backdrop brightness",
                valueLabel = "${(s.backdropBrightness * 100).toInt()}%",
                value = s.backdropBrightness,
                range = 0.25f..0.90f
            ) { v -> onUpdateSettings { it.copy(backdropBrightness = v) } }
            SettingsDivider()
            SettingsToggleRow("Reduce motion", s.reduceMotion) { v ->
                onUpdateSettings { it.copy(reduceMotion = v) }
            }
        }

        Spacer(Modifier.height(24.dp))
        SectionLabel("GLASS & MOTION")
        SettingsCard {
            Text("Glass Style", color = AxioColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 14.dp))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                GlassPreset.entries.forEach { preset ->
                    val active = s.glassPreset == preset
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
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
            Spacer(Modifier.height(14.dp))
            Text("Motion Spring", color = AxioColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MotionPreset.entries.forEach { preset ->
                    val active = s.motionPreset == preset
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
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
            Spacer(Modifier.height(12.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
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
                        modifier = Modifier.height(40.dp).springClickable(pressedScale = 0.94f) {}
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
                        modifier = Modifier.size(40.dp).springClickable(pressedScale = 0.90f) {}
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(AxioIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            SettingsDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .springClickable(pressedScale = 0.985f) { advancedOpen = !advancedOpen }
                    .padding(vertical = 13.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Advanced tuning", color = AxioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        if (advancedOpen) "Hide optical & spring fine-tuning" else "Lens, blur, saturation & spring sliders",
                        color = AxioColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                Icon(
                    AxioIcons.ChevronRight,
                    contentDescription = if (advancedOpen) "Collapse advanced" else "Expand advanced",
                    tint = AxioColors.TextSecondary,
                    modifier = Modifier.size(17.dp).graphicsLayer { rotationZ = advChevronRot }
                )
            }
            AnimatedVisibility(
                visible = advancedOpen,
                enter = fadeIn(tween(180)) + expandVertically(tween(240)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(200))
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    SettingsDivider()
                    val apiNote = when {
                        android.os.Build.VERSION.SDK_INT >= 33 -> "Android ${android.os.Build.VERSION.RELEASE} • Full refraction & dispersion"
                        android.os.Build.VERSION.SDK_INT >= 31 -> "Android ${android.os.Build.VERSION.RELEASE} • Blur active (refraction requires Android 13+)"
                        else -> "Android ${android.os.Build.VERSION.RELEASE} • Translucent fallback"
                    }
                    Text(apiNote, color = AxioColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                    SettingsSliderRow("Blur", "${"%.2f".format(s.glassBlur)}×", s.glassBlur, 0f..3f) { v -> onUpdateSettings { it.copy(glassBlur = v) } }
                    SettingsDivider()
                    SettingsSliderRow("Lens height", "${"%.2f".format(s.glassRefractionHeight)}×", s.glassRefractionHeight, 0f..2.5f) { v -> onUpdateSettings { it.copy(glassRefractionHeight = v) } }
                    SettingsDivider()
                    SettingsSliderRow("Lens amount", "${"%.2f".format(s.glassRefractionAmount)}×", s.glassRefractionAmount, 0f..2.5f) { v -> onUpdateSettings { it.copy(glassRefractionAmount = v) } }
                    SettingsDivider()
                    SettingsSliderRow("Tint", "${"%.2f".format(s.glassTint)}×", s.glassTint, 0f..2.5f) { v -> onUpdateSettings { it.copy(glassTint = v) } }
                    SettingsDivider()
                    SettingsSliderRow("Saturation", "${"%.2f".format(s.glassSaturation)}×", s.glassSaturation, 0.5f..2.5f) { v -> onUpdateSettings { it.copy(glassSaturation = v) } }
                    SettingsDivider()
                    SettingsSliderRow("Brightness", "${"%+.2f".format(s.glassBrightness)}", s.glassBrightness, -0.3f..0.3f) { v -> onUpdateSettings { it.copy(glassBrightness = v) } }
                    SettingsDivider()
                    SettingsSliderRow("Highlight", "${"%.2f".format(s.glassHighlight)}×", s.glassHighlight, 0f..1.35f) { v -> onUpdateSettings { it.copy(glassHighlight = v) } }
                    SettingsDivider()
                    SettingsToggleRow("Depth effect", s.glassDepthEffect) { v -> onUpdateSettings { it.copy(glassDepthEffect = v) } }
                    SettingsDivider()
                    SettingsToggleRow("Chromatic aberration", s.glassChromaticAberration) { v -> onUpdateSettings { it.copy(glassChromaticAberration = v) } }
                    SettingsDivider()
                    SettingsSliderRow("Bounce", "${"%.2f".format(s.motionBounce)}", s.motionBounce, 0f..1f) { v -> onUpdateSettings { it.copy(motionBounce = v) } }
                    SettingsDivider()
                    SettingsSliderRow("Speed", "×${"%.2f".format(s.motionSpeed)}", s.motionSpeed, 0.4f..2.5f) { v -> onUpdateSettings { it.copy(motionSpeed = v) } }
                    SettingsDivider()
                    SettingsSliderRow("Press swell", "×${"%.2f".format(s.motionPress)}", s.motionPress, 0f..2.5f) { v -> onUpdateSettings { it.copy(motionPress = v) } }
                    SettingsDivider()
                    SettingsSliderRow("Wobble", "×${"%.2f".format(s.motionWobble)}", s.motionWobble, 0f..3f) { v -> onUpdateSettings { it.copy(motionWobble = v) } }
                    SettingsDivider()
                    SettingsSliderRow("Stretch", "×${"%.2f".format(s.motionStretch)}", s.motionStretch, 0f..1.6f) { v -> onUpdateSettings { it.copy(motionStretch = v) } }
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}
