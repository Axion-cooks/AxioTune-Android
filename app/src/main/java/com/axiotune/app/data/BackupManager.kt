package com.axiotune.app.data

import com.axiotune.app.model.AppSettings
import com.axiotune.app.model.AudioQuality
import com.axiotune.app.model.GlassPreset
import com.axiotune.app.model.LocalPlaylist
import com.axiotune.app.model.MotionPreset
import com.axiotune.app.model.PlayerStyle
import com.axiotune.app.model.Track
import org.json.JSONArray
import org.json.JSONObject

data class BackupImportResult(
    val ok: Boolean,
    val message: String,
    val playlistsCount: Int = 0,
    val likesCount: Int = 0,
    val historyCount: Int = 0
)

/**
 * Exports and imports AxioTune local data as portable JSON.
 * Security: NEVER exports Google/YouTube auth cookies or account tokens.
 */
object BackupManager {
    private const val FORMAT_VERSION = 1

    fun exportJson(store: AppStore): String {
        val s = store.getSettings()
        val root = JSONObject()
            .put("app", "AxioTune")
            .put("version", FORMAT_VERSION)
            .put("exportedAtMs", System.currentTimeMillis())
            .put("lyricsOffsetMs", store.getLyricsOffsetMs())
            .put("settings", settingsToJson(s))
            .put("likes", tracksToJson(store.getLikes()))
            .put("history", tracksToJson(store.getHistory()))
            .put("playlists", playlistsToJson(store.getPlaylists()))
            .put("recentSearches", JSONArray(store.getRecentSearches()))
            .put("playCounts", JSONObject(store.getPlayCounts()))
        return root.toString(2)
    }

    fun importJson(store: AppStore, rawJson: String): BackupImportResult {
        return runCatching {
            val trimmed = rawJson.trim()
            require(trimmed.startsWith("{")) { "Invalid JSON backup file" }
            val root = JSONObject(trimmed)
            require(root.optString("app") == "AxioTune") { "Not an AxioTune backup file" }

            root.optJSONObject("settings")?.let { sObj ->
                store.saveSettings(parseSettings(sObj, store.getSettings()))
            }
            if (root.has("lyricsOffsetMs")) {
                store.saveLyricsOffsetMs(root.optLong("lyricsOffsetMs", 0L).coerceIn(-10_000L, 10_000L))
            }

            val likes = root.optJSONArray("likes")?.let(::parseTracks).orEmpty()
            if (root.has("likes")) store.saveLikes(likes)

            val history = root.optJSONArray("history")?.let(::parseTracks).orEmpty()
            if (root.has("history")) store.saveHistory(history)

            val playlists = root.optJSONArray("playlists")?.let(::parsePlaylists).orEmpty()
            if (root.has("playlists")) store.savePlaylists(playlists)

            root.optJSONObject("playCounts")?.let { pcObj ->
                val map = mutableMapOf<String, Int>()
                pcObj.keys().forEach { k ->
                    val v = pcObj.optInt(k, 0)
                    if (k.isNotBlank() && v > 0) map[k] = v.coerceAtMost(99_999)
                }
                if (map.isNotEmpty()) store.savePlayCounts(map)
            }

            BackupImportResult(
                ok = true,
                message = "Imported ${playlists.size} playlists, ${likes.size} likes, ${history.size} history items",
                playlistsCount = playlists.size,
                likesCount = likes.size,
                historyCount = history.size
            )
        }.getOrElse { e ->
            BackupImportResult(ok = false, message = e.message ?: "Failed to import backup")
        }
    }

    private fun settingsToJson(s: AppSettings): JSONObject = JSONObject()
        .put("playerStyle", s.playerStyle.name)
        .put("audioQuality", s.audioQuality.name)
        .put("mobileAudioQuality", s.mobileAudioQuality.name)
        .put("wifiOnlyDownloads", s.wifiOnlyDownloads)
        .put("offlineMode", s.offlineMode)
        .put("playbackSpeed", s.playbackSpeed.toDouble())
        .put("skipSilence", s.skipSilence)
        .put("normalizeAudio", s.normalizeAudio)
        .put("showAudioFormatBadge", s.showAudioFormatBadge)
        .put("autoplay", s.autoplay)
        .put("crossfade", s.crossfade)
        .put("ambientBlur", s.ambientBlur)
        .put("videoPosters", s.videoPosters)
        .put("backdropBrightness", s.backdropBrightness.toDouble())
        .put("showLyricsGlow", s.showLyricsGlow)
        .put("lyricsBoldFont", s.lyricsBoldFont)
        .put("lyricsCentered", s.lyricsCentered)
        .put("lyricsRomanize", s.lyricsRomanize)
        .put("showMainPlayerLyrics", s.showMainPlayerLyrics)
        .put("lyricsFontSize", s.lyricsFontSize.toDouble())
        .put("lyricsLineSpacing", s.lyricsLineSpacing.toDouble())
        .put("keepScreenOnLyrics", s.keepScreenOnLyrics)
        .put("reduceMotion", s.reduceMotion)
        .put("autoCheckUpdates", s.autoCheckUpdates)
        .put("glassPreset", s.glassPreset.name)
        .put("motionPreset", s.motionPreset.name)

    private fun parseSettings(o: JSONObject, base: AppSettings): AppSettings = base.copy(
        playerStyle = runCatching { PlayerStyle.valueOf(o.optString("playerStyle")) }.getOrDefault(base.playerStyle),
        audioQuality = runCatching { AudioQuality.valueOf(o.optString("audioQuality")) }.getOrDefault(base.audioQuality),
        mobileAudioQuality = runCatching { AudioQuality.valueOf(o.optString("mobileAudioQuality")) }.getOrDefault(base.mobileAudioQuality),
        wifiOnlyDownloads = o.optBoolean("wifiOnlyDownloads", base.wifiOnlyDownloads),
        offlineMode = o.optBoolean("offlineMode", base.offlineMode),
        playbackSpeed = o.optDouble("playbackSpeed", base.playbackSpeed.toDouble()).toFloat().coerceIn(0.5f, 2.0f),
        skipSilence = o.optBoolean("skipSilence", base.skipSilence),
        normalizeAudio = o.optBoolean("normalizeAudio", base.normalizeAudio),
        showAudioFormatBadge = o.optBoolean("showAudioFormatBadge", base.showAudioFormatBadge),
        autoplay = o.optBoolean("autoplay", base.autoplay),
        crossfade = o.optBoolean("crossfade", base.crossfade),
        ambientBlur = o.optBoolean("ambientBlur", base.ambientBlur),
        videoPosters = o.optBoolean("videoPosters", base.videoPosters),
        backdropBrightness = o.optDouble("backdropBrightness", base.backdropBrightness.toDouble()).toFloat().coerceIn(0.25f, 0.90f),
        showLyricsGlow = o.optBoolean("showLyricsGlow", base.showLyricsGlow),
        lyricsBoldFont = o.optBoolean("lyricsBoldFont", base.lyricsBoldFont),
        lyricsCentered = o.optBoolean("lyricsCentered", base.lyricsCentered),
        lyricsRomanize = o.optBoolean("lyricsRomanize", base.lyricsRomanize),
        showMainPlayerLyrics = o.optBoolean("showMainPlayerLyrics", base.showMainPlayerLyrics),
        lyricsFontSize = o.optDouble("lyricsFontSize", base.lyricsFontSize.toDouble()).toFloat().coerceIn(20f, 32f),
        lyricsLineSpacing = o.optDouble("lyricsLineSpacing", base.lyricsLineSpacing.toDouble()).toFloat().coerceIn(0.6f, 2.0f),
        keepScreenOnLyrics = o.optBoolean("keepScreenOnLyrics", base.keepScreenOnLyrics),
        reduceMotion = o.optBoolean("reduceMotion", base.reduceMotion),
        autoCheckUpdates = o.optBoolean("autoCheckUpdates", base.autoCheckUpdates),
        glassPreset = runCatching { GlassPreset.valueOf(o.optString("glassPreset")) }.getOrDefault(base.glassPreset),
        motionPreset = runCatching { MotionPreset.valueOf(o.optString("motionPreset")) }.getOrDefault(base.motionPreset)
    )

    private fun tracksToJson(list: List<Track>): JSONArray = JSONArray().apply {
        list.forEach { t ->
            put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("artist", t.artist)
                    .put("coverUrl", t.coverUrl)
                    .put("durationMs", t.durationMs)
            )
        }
    }

    private fun parseTracks(arr: JSONArray): List<Track> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optNonNullString("id")
            if (id.isBlank()) continue
            add(
                Track(
                    id = id,
                    title = o.optNonNullString("title", "Unknown"),
                    artist = o.optNonNullString("artist", ""),
                    coverUrl = o.optNonNullString("coverUrl", ""),
                    durationMs = o.optLong("durationMs", 0L).coerceAtLeast(0L)
                )
            )
        }
    }

    private fun playlistsToJson(list: List<LocalPlaylist>): JSONArray = JSONArray().apply {
        list.forEach { p ->
            put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("trackIds", JSONArray(p.trackIds))
                    .put("createdAtMs", p.createdAtMs)
                    .put("coverUrl", p.coverUrl)
                    .put("subtitle", p.subtitle)
                    .put("isRemote", p.isRemote)
            )
        }
    }

    private fun parsePlaylists(arr: JSONArray): List<LocalPlaylist> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optNonNullString("id")
            if (id.isBlank()) continue
            val idsArr = o.optJSONArray("trackIds") ?: JSONArray()
            val ids = buildList {
                for (j in 0 until idsArr.length()) {
                    val tid = idsArr.optString(j)
                    if (tid.isNotBlank() && tid != "null") add(tid)
                }
            }
            add(
                LocalPlaylist(
                    id = id,
                    name = o.optNonNullString("name", "Playlist"),
                    trackIds = ids,
                    createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                    coverUrl = o.optNonNullString("coverUrl"),
                    subtitle = o.optNonNullString("subtitle"),
                    isRemote = o.optBoolean("isRemote", false)
                )
            )
        }
    }
}
