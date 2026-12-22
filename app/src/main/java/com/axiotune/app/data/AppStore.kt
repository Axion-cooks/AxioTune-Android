package com.axiotune.app.data

import android.content.Context
import com.axiotune.app.model.DownloadRecord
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
        val trimmed = current.take(40)
        writeTrackList("history", trimmed)
        return trimmed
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
    fun getAccountEmail(): String = prefs.getString("yt_email", "") ?: ""

    fun saveAuthCookie(cookie: String, email: String = "") {
        prefs.edit()
            .putString("yt_cookie", cookie)
            .putString("yt_email", email)
            .apply()
    }

    fun clearAuth() {
        prefs.edit().remove("yt_cookie").remove("yt_email").apply()
    }

    fun getPlayerStyle(): PlayerStyle {
        val raw = prefs.getString("player_style", PlayerStyle.CLASSIC.name)
        return runCatching { PlayerStyle.valueOf(raw ?: "") }.getOrDefault(PlayerStyle.CLASSIC)
    }

    fun savePlayerStyle(style: PlayerStyle) {
        prefs.edit().putString("player_style", style.name).apply()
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
