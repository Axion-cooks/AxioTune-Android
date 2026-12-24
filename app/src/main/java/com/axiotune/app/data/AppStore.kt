package com.axiotune.app.data

import android.content.Context
import com.axiotune.app.model.AccountProfile
import com.axiotune.app.model.AppSettings
import com.axiotune.app.model.AudioQuality
import com.axiotune.app.model.DownloadRecord
import com.axiotune.app.model.LocalPlaylist
import com.axiotune.app.model.PlayerStyle
import com.axiotune.app.model.Track
import org.json.JSONArray
import org.json.JSONObject

class AppStore(context: Context) {
    private val prefs = context.getSharedPreferences("axiotune_store", Context.MODE_PRIVATE)

    fun getLikes(): List<Track> = readTrackList("likes")
    fun saveLikes(list: List<Track>) = writeTrackList("likes", list)

    fun toggleLike(track: Track): List<Track> {
        val current = getLikes().toMutableList()
        val idx = current.indexOfFirst { it.id == track.id }
        if (idx >= 0) current.removeAt(idx) else current.add(0, track)
        saveLikes(current)
        return current
    }

    fun getHistory(): List<Track> = readTrackList("history")
    fun pushHistory(track: Track): List<Track> {
        val current = getHistory().toMutableList()
        current.removeAll { it.id == track.id }
        current.add(0, track)
        val trimmed = current.take(50)
        writeTrackList("history", trimmed)
        return trimmed
    }

    fun clearHistory() {
        prefs.edit().remove("history").apply()
    }

    fun getPlaylists(): List<LocalPlaylist> {
        val raw = prefs.getString("local_playlists", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val ids = o.optJSONArray("trackIds") ?: JSONArray()
                    add(
                        LocalPlaylist(
                            id = o.optString("id"),
                            name = o.optString("name", "Playlist"),
                            trackIds = List(ids.length()) { ids.optString(it) },
                            createdAtMs = o.optLong("createdAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun savePlaylists(list: List<LocalPlaylist>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("trackIds", JSONArray(p.trackIds))
                    .put("createdAtMs", p.createdAtMs)
            )
        }
        prefs.edit().putString("local_playlists", arr.toString()).apply()
    }

    fun getDownloads(): List<DownloadRecord> {
        val raw = prefs.getString("downloads", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val t = o.getJSONObject("track").toTrack()
                    add(
                        DownloadRecord(
                            track = t.copy(isOffline = true),
                            filePath = o.getString("filePath"),
                            sizeBytes = o.optLong("sizeBytes", 0L),
                            downloadedAtMs = o.optLong("downloadedAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveDownloads(list: List<DownloadRecord>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject()
                    .put("track", r.track.toJson())
                    .put("filePath", r.filePath)
                    .put("sizeBytes", r.sizeBytes)
                    .put("downloadedAtMs", r.downloadedAtMs)
            )
        }
        prefs.edit().putString("downloads", arr.toString()).apply()
    }

    fun getAuthCookie(): String = prefs.getString("yt_cookie", "") ?: ""
    fun getAccountProfile(): AccountProfile = AccountProfile(
        name = prefs.getString("yt_name", "") ?: "",
        email = prefs.getString("yt_email", "") ?: "",
        avatarUrl = prefs.getString("yt_avatar", "") ?: ""
    )

    fun saveAuth(cookie: String, profile: AccountProfile = AccountProfile()) {
        prefs.edit()
            .putString("yt_cookie", cookie)
            .putString("yt_name", profile.name)
            .putString("yt_email", profile.email)
            .putString("yt_avatar", profile.avatarUrl)
            .apply()
    }

    fun saveAccountProfile(profile: AccountProfile) {
        prefs.edit()
            .putString("yt_name", profile.name)
            .putString("yt_email", profile.email)
            .putString("yt_avatar", profile.avatarUrl)
            .apply()
    }

    fun clearAuth() {
        prefs.edit()
            .remove("yt_cookie")
            .remove("yt_name")
            .remove("yt_email")
            .remove("yt_avatar")
            .apply()
    }

    fun getSettings(): AppSettings {
        val rawStyle = prefs.getString("player_style", PlayerStyle.MAIN.name).orEmpty()
        val style = when (rawStyle) {
            "CLASSIC" -> PlayerStyle.APPLE_MUSIC
            else -> runCatching { PlayerStyle.valueOf(rawStyle) }.getOrDefault(PlayerStyle.MAIN)
        }
        val quality = runCatching {
            AudioQuality.valueOf(prefs.getString("audio_quality", AudioQuality.MAX.name) ?: "")
        }.getOrDefault(AudioQuality.MAX)
        return AppSettings(
            playerStyle = style,
            audioQuality = quality,
            autoplay = prefs.getBoolean("autoplay", true),
            crossfade = prefs.getBoolean("crossfade", false),
            ambientBlur = prefs.getBoolean("ambient_blur", true),
            backdropBrightness = prefs.getFloat("backdrop_brightness", 0.55f).coerceIn(0.25f, 0.90f),
            showLyricsGlow = prefs.getBoolean("lyrics_glow", true),
            lyricsFontSize = prefs.getFloat("lyrics_font_size", 26f).coerceIn(20f, 32f),
            keepScreenOnLyrics = prefs.getBoolean("keep_screen_on_lyrics", false),
            reduceMotion = prefs.getBoolean("reduce_motion", false),
            autoCheckUpdates = prefs.getBoolean("auto_check_updates", true)
        )
    }

    fun saveSettings(s: AppSettings) {
        prefs.edit()
            .putString("player_style", s.playerStyle.name)
            .putString("audio_quality", s.audioQuality.name)
            .putBoolean("autoplay", s.autoplay)
            .putBoolean("crossfade", s.crossfade)
            .putBoolean("ambient_blur", s.ambientBlur)
            .putFloat("backdrop_brightness", s.backdropBrightness)
            .putBoolean("lyrics_glow", s.showLyricsGlow)
            .putFloat("lyrics_font_size", s.lyricsFontSize)
            .putBoolean("keep_screen_on_lyrics", s.keepScreenOnLyrics)
            .putBoolean("reduce_motion", s.reduceMotion)
            .putBoolean("auto_check_updates", s.autoCheckUpdates)
            .apply()
    }

    fun getLyricsOffsetMs(): Long = prefs.getLong("lyrics_offset_ms", 0L)
    fun saveLyricsOffsetMs(ms: Long) = prefs.edit().putLong("lyrics_offset_ms", ms).apply()

    fun getCachedHome(): List<Track> = readTrackList("cached_home")
    fun saveCachedHome(list: List<Track>) = writeTrackList("cached_home", list)

    private fun readTrackList(key: String): List<Track> {
        val raw = prefs.getString(key, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    add(arr.getJSONObject(i).toTrack())
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeTrackList(key: String, list: List<Track>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    private fun Track.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("artist", artist)
        .put("coverUrl", coverUrl)
        .put("durationMs", durationMs)

    private fun JSONObject.toTrack(): Track = Track(
        id = optString("id"),
        title = optString("title", "Unknown"),
        artist = optString("artist", "Unknown Artist"),
        coverUrl = optString("coverUrl"),
        durationMs = optLong("durationMs", 0L)
    )
}
