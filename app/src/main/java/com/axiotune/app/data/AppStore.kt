package com.axiotune.app.data

import android.content.Context
import androidx.core.content.edit
import com.axiotune.app.model.AccountProfile
import com.axiotune.app.model.AppSettings
import com.axiotune.app.model.AudioQuality
import com.axiotune.app.model.DownloadRecord
import com.axiotune.app.model.GlassPreset
import com.axiotune.app.model.HomeItemKind
import com.axiotune.app.model.HomeShelf
import com.axiotune.app.model.HomeShelfItem
import com.axiotune.app.model.HomeShelfLayout
import com.axiotune.app.model.LocalPlaylist
import com.axiotune.app.model.MotionPreset
import com.axiotune.app.model.PlayerStyle
import com.axiotune.app.model.Track
import org.json.JSONArray
import org.json.JSONObject

class AppStore(context: Context) {
    private val prefs = context.getSharedPreferences("axiotune_store", Context.MODE_PRIVATE)
    private val storeLock = Any()

    fun getLikes(): List<Track> = readTrackList("likes")
    fun saveLikes(list: List<Track>) = synchronized(storeLock) { writeTrackList("likes", list) }

    fun toggleLike(track: Track): List<Track> = synchronized(storeLock) {
        val raw = prefs.getString("likes", null)
        if (!raw.isNullOrBlank() && runCatching { org.json.JSONArray(raw) }.isFailure) {
            return@synchronized emptyList()
        }
        val current = getLikes().toMutableList()
        val idx = current.indexOfFirst { it.id == track.id }
        if (idx >= 0) current.removeAt(idx) else current.add(0, track)
        writeTrackList("likes", current)
        current
    }

    fun getHistory(): List<Track> = readTrackList("history")
    fun saveHistory(list: List<Track>) = synchronized(storeLock) { writeTrackList("history", list.take(100)) }
    fun pushHistory(track: Track): List<Track> = synchronized(storeLock) {
        val raw = prefs.getString("history", null)
        if (!raw.isNullOrBlank() && runCatching { org.json.JSONArray(raw) }.isFailure) {
            return@synchronized listOf(track)
        }
        val current = getHistory().toMutableList()
        current.removeAll { it.id == track.id }
        current.add(0, track)
        val trimmed = current.take(100)
        writeTrackList("history", trimmed)
        val counts = getPlayCounts().toMutableMap()
        counts[track.id] = (counts[track.id] ?: 0) + 1
        savePlayCounts(counts)
        trimmed
    }

    fun getPlayCounts(): Map<String, Int> {
        val raw = prefs.getString("play_counts", "{}") ?: "{}"
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { k ->
                    val v = obj.optInt(k, 0)
                    if (k.isNotBlank() && v > 0) put(k, v)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun savePlayCounts(counts: Map<String, Int>) = synchronized(storeLock) {
        val trimmed = counts.entries
            .filter { it.key.isNotBlank() && it.value > 0 }
            .sortedByDescending { it.value }
            .take(300)
        val obj = JSONObject()
        trimmed.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit { putString("play_counts", obj.toString()) }
    }

    fun clearHistory() = synchronized(storeLock) {
        prefs.edit {
            remove("history")
            remove("play_counts")
        }
    }

    fun getRecentSearches(): List<String> {
        val raw = prefs.getString("recent_searches", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotBlank()) add(s)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun pushSearchQuery(query: String): List<String> = synchronized(storeLock) {
        val clean = query.trim()
        if (clean.length < 2) return getRecentSearches()
        val current = getRecentSearches().toMutableList()
        current.removeAll { it.equals(clean, ignoreCase = true) }
        current.add(0, clean)
        val trimmed = current.take(12)
        prefs.edit { putString("recent_searches", JSONArray(trimmed).toString()) }
        trimmed
    }

    fun removeSearchQuery(query: String): List<String> = synchronized(storeLock) {
        val trimmed = getRecentSearches().filterNot { it.equals(query.trim(), ignoreCase = true) }
        prefs.edit { putString("recent_searches", JSONArray(trimmed).toString()) }
        trimmed
    }

    fun clearRecentSearches() = synchronized(storeLock) {
        prefs.edit { remove("recent_searches") }
    }

    fun getSearchedTracks(): List<Track> = readTrackList("recent_searched_tracks")

    fun pushSearchedTrack(track: Track): List<Track> = synchronized(storeLock) {
        val current = getSearchedTracks().toMutableList()
        current.removeAll { it.id == track.id }
        current.add(0, track)
        val trimmed = current.take(16)
        writeTrackList("recent_searched_tracks", trimmed)
        trimmed
    }

    fun clearSearchedTracks() = synchronized(storeLock) {
        prefs.edit { remove("recent_searched_tracks") }
    }

    fun getPlaylists(): List<LocalPlaylist> {
        val raw = prefs.getString("local_playlists", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val parsed = runCatching {
                        val id = o.optNonNullString("id")
                        if (id.isBlank()) return@runCatching null
                        val ids = o.optJSONArray("trackIds") ?: JSONArray()
                        val idList = buildList {
                            for (j in 0 until ids.length()) {
                                val tid = ids.optString(j)
                                if (tid.isNotBlank() && tid != "null") add(tid)
                            }
                        }
                        LocalPlaylist(
                            id = id,
                            name = o.optNonNullString("name", "Playlist"),
                            trackIds = idList,
                            createdAtMs = o.optLong("createdAtMs", 0L),
                            coverUrl = o.optNonNullString("coverUrl"),
                            subtitle = o.optNonNullString("subtitle"),
                            isRemote = o.optBoolean("isRemote", false)
                        )
                    }.getOrNull()
                    if (parsed != null) add(parsed)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun savePlaylists(list: List<LocalPlaylist>) = synchronized(storeLock) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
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
        prefs.edit { putString("local_playlists", arr.toString()) }
    }

    private val playlistTracksPrefs = context.getSharedPreferences("axiotune_playlist_tracks", Context.MODE_PRIVATE)

    fun savePlaylistTracks(playlistId: String, tracks: List<Track>) = synchronized(storeLock) {
        val arr = JSONArray()
        tracks.forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("artist", t.artist)
                    .put("coverUrl", t.coverUrl)
                    .put("durationMs", t.durationMs)
            )
        }
        playlistTracksPrefs.edit { putString("pl_$playlistId", arr.toString()) }
    }

    fun getPlaylistTracks(playlistId: String): List<Track> {
        val raw = playlistTracksPrefs.getString("pl_$playlistId", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optNonNullString("id")
                    if (id.isBlank()) continue
                    add(
                        Track(
                            id = id,
                            title = o.optNonNullString("title", "Unknown"),
                            artist = o.optNonNullString("artist", "Unknown Artist"),
                            coverUrl = o.optNonNullString("coverUrl"),
                            durationMs = o.optLong("durationMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun deletePlaylistTracks(playlistId: String) = synchronized(storeLock) {
        playlistTracksPrefs.edit { remove("pl_$playlistId") }
    }

    fun getDownloads(): List<DownloadRecord> {
        val raw = prefs.getString("downloads", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val parsed = runCatching {
                        val tObj = o.optJSONObject("track") ?: return@runCatching null
                        val fp = o.optNonNullString("filePath")
                        if (fp.isBlank()) return@runCatching null
                        val t = tObj.toTrack()
                        if (t.id.isBlank()) return@runCatching null
                        DownloadRecord(
                            track = t.copy(isOffline = true),
                            filePath = fp,
                            sizeBytes = o.optLong("sizeBytes", 0L),
                            downloadedAtMs = o.optLong("downloadedAtMs", 0L)
                        )
                    }.getOrNull()
                    if (parsed != null) add(parsed)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveDownloads(list: List<DownloadRecord>) = synchronized(storeLock) {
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
        prefs.edit { putString("downloads", arr.toString()) }
    }

    fun getAuthCookie(): String = prefs.getString("yt_cookie", "") ?: ""
    fun getAccountProfile(): AccountProfile = AccountProfile(
        name = prefs.getString("yt_name", "") ?: "",
        email = prefs.getString("yt_email", "") ?: "",
        avatarUrl = prefs.getString("yt_avatar", "") ?: ""
    )

    fun saveAuth(cookie: String, profile: AccountProfile = AccountProfile()) = synchronized(storeLock) {
        prefs.edit {
            putString("yt_cookie", cookie)
            putString("yt_name", profile.name)
            putString("yt_email", profile.email)
            putString("yt_avatar", profile.avatarUrl)
        }
    }

    fun saveAccountProfile(profile: AccountProfile) = synchronized(storeLock) {
        prefs.edit {
            putString("yt_name", profile.name)
            putString("yt_email", profile.email)
            putString("yt_avatar", profile.avatarUrl)
        }
    }

    fun clearAuth() {
        prefs.edit {
            remove("yt_cookie")
            remove("yt_name")
            remove("yt_email")
            remove("yt_avatar")
        }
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
        val mobileQuality = runCatching {
            AudioQuality.valueOf(prefs.getString("mobile_audio_quality", AudioQuality.NORMAL.name) ?: "")
        }.getOrDefault(AudioQuality.NORMAL)
        val glassPreset = runCatching {
            GlassPreset.valueOf(prefs.getString("glass_preset", GlassPreset.CRYSTAL.name) ?: "")
        }.getOrDefault(GlassPreset.CRYSTAL)
        val migrateGlassOptics = prefs.getInt("glass_optics_ver", 1) < 2
        val motionPreset = runCatching {
            MotionPreset.valueOf(prefs.getString("motion_preset", MotionPreset.SNAPPY.name) ?: "")
        }.getOrDefault(MotionPreset.SNAPPY)
        return AppSettings(
            playerStyle = style,
            audioQuality = quality,
            mobileAudioQuality = mobileQuality,
            wifiOnlyDownloads = prefs.getBoolean("wifi_only_downloads", false),
            offlineMode = prefs.getBoolean("offline_mode", false),
            playbackSpeed = prefs.getFloat("playback_speed", 1.0f).coerceIn(0.5f, 2.0f),
            skipSilence = prefs.getBoolean("skip_silence", false),
            normalizeAudio = prefs.getBoolean("normalize_audio", true),
            showAudioFormatBadge = prefs.getBoolean("show_audio_format_badge", true),
            autoplay = prefs.getBoolean("autoplay", true),
            crossfade = prefs.getBoolean("crossfade", false),
            ambientBlur = prefs.getBoolean("ambient_blur", true),
            videoPosters = prefs.getBoolean("video_posters", true),
            backdropBrightness = prefs.getFloat("backdrop_brightness", 0.55f).coerceIn(0.25f, 0.90f),
            showLyricsGlow = prefs.getBoolean("lyrics_glow", true),
            lyricsBoldFont = prefs.getBoolean("lyrics_bold_font", false),
            lyricsCentered = prefs.getBoolean("lyrics_centered", false),
            lyricsRomanize = prefs.getBoolean("lyrics_romanize", false),
            showMainPlayerLyrics = prefs.getBoolean("show_main_player_lyrics", true),
            lyricsFontSize = prefs.getFloat("lyrics_font_size", 26f).coerceIn(20f, 32f),
            lyricsLineSpacing = prefs.getFloat("lyrics_line_spacing", 1.0f).coerceIn(0.6f, 2.0f),
            keepScreenOnLyrics = prefs.getBoolean("keep_screen_on_lyrics", false),
            reduceMotion = prefs.getBoolean("reduce_motion", false),
            autoCheckUpdates = prefs.getBoolean("auto_check_updates", true),
            glassPreset = glassPreset,
            glassBlur = if (migrateGlassOptics) glassPreset.blur else prefs.getFloat("glass_blur", glassPreset.blur).coerceIn(0f, 3f),
            glassRefractionHeight = if (migrateGlassOptics) glassPreset.refractionHeight else prefs.getFloat("glass_ref_h", glassPreset.refractionHeight).coerceIn(0f, 2.5f),
            glassRefractionAmount = if (migrateGlassOptics) glassPreset.refractionAmount else prefs.getFloat("glass_ref_a", glassPreset.refractionAmount).coerceIn(0f, 2.5f),
            glassDepthEffect = if (migrateGlassOptics) glassPreset.depthEffect else prefs.getBoolean("glass_depth", glassPreset.depthEffect),
            glassChromaticAberration = if (migrateGlassOptics) glassPreset.chromaticAberration else prefs.getBoolean("glass_ca", glassPreset.chromaticAberration),
            glassTint = if (migrateGlassOptics) glassPreset.tint else prefs.getFloat("glass_tint", glassPreset.tint).coerceIn(0f, 2.5f),
            glassSaturation = if (migrateGlassOptics) glassPreset.saturation else prefs.getFloat("glass_sat", glassPreset.saturation).coerceIn(0.5f, 2.5f),
            glassBrightness = if (migrateGlassOptics) glassPreset.brightness else prefs.getFloat("glass_bright", glassPreset.brightness).coerceIn(-0.3f, 0.3f),
            glassHighlight = if (migrateGlassOptics) glassPreset.highlight else prefs.getFloat("glass_hi", glassPreset.highlight).coerceIn(0f, 1.35f),
            motionPreset = motionPreset,
            motionBounce = prefs.getFloat("motion_bounce", motionPreset.bounce).coerceIn(0f, 1f),
            motionSpeed = prefs.getFloat("motion_speed", motionPreset.speed).coerceIn(0.4f, 2.5f),
            motionPress = prefs.getFloat("motion_press", motionPreset.press).coerceIn(0f, 2.5f),
            motionWobble = prefs.getFloat("motion_wobble", motionPreset.wobble).coerceIn(0f, 3f),
            motionStretch = prefs.getFloat("motion_stretch", motionPreset.stretch).coerceIn(0f, 1.6f),
            motionBloom = prefs.getFloat("motion_bloom", motionPreset.bloom).coerceIn(0f, 2.5f)
        )
    }

    fun saveSettings(s: AppSettings) {
        prefs.edit {
            putString("player_style", s.playerStyle.name)
            putString("audio_quality", s.audioQuality.name)
            putString("mobile_audio_quality", s.mobileAudioQuality.name)
            putBoolean("wifi_only_downloads", s.wifiOnlyDownloads)
            putBoolean("offline_mode", s.offlineMode)
            putFloat("playback_speed", s.playbackSpeed)
            putBoolean("skip_silence", s.skipSilence)
            putBoolean("normalize_audio", s.normalizeAudio)
            putBoolean("show_audio_format_badge", s.showAudioFormatBadge)
            putBoolean("autoplay", s.autoplay)
            putBoolean("crossfade", s.crossfade)
            putBoolean("ambient_blur", s.ambientBlur)
            putBoolean("video_posters", s.videoPosters)
            putFloat("backdrop_brightness", s.backdropBrightness)
            putBoolean("lyrics_glow", s.showLyricsGlow)
            putBoolean("lyrics_bold_font", s.lyricsBoldFont)
            putBoolean("lyrics_centered", s.lyricsCentered)
            putBoolean("lyrics_romanize", s.lyricsRomanize)
            putBoolean("show_main_player_lyrics", s.showMainPlayerLyrics)
            putFloat("lyrics_font_size", s.lyricsFontSize)
            putFloat("lyrics_line_spacing", s.lyricsLineSpacing)
            putBoolean("keep_screen_on_lyrics", s.keepScreenOnLyrics)
            putBoolean("reduce_motion", s.reduceMotion)
            putBoolean("auto_check_updates", s.autoCheckUpdates)
            putInt("glass_optics_ver", 2)
            putString("glass_preset", s.glassPreset.name)
            putFloat("glass_blur", s.glassBlur)
            putFloat("glass_ref_h", s.glassRefractionHeight)
            putFloat("glass_ref_a", s.glassRefractionAmount)
            putBoolean("glass_depth", s.glassDepthEffect)
            putBoolean("glass_ca", s.glassChromaticAberration)
            putFloat("glass_tint", s.glassTint)
            putFloat("glass_sat", s.glassSaturation)
            putFloat("glass_bright", s.glassBrightness)
            putFloat("glass_hi", s.glassHighlight)
            putString("motion_preset", s.motionPreset.name)
            putFloat("motion_bounce", s.motionBounce)
            putFloat("motion_speed", s.motionSpeed)
            putFloat("motion_press", s.motionPress)
            putFloat("motion_wobble", s.motionWobble)
            putFloat("motion_stretch", s.motionStretch)
            putFloat("motion_bloom", s.motionBloom)
        }
    }

    fun getLyricsOffsetMs(): Long = prefs.getLong("lyrics_offset_ms", 0L)
    fun saveLyricsOffsetMs(ms: Long) = prefs.edit { putLong("lyrics_offset_ms", ms) }

    fun getFollowedArtists(): List<com.axiotune.app.model.ArtistItem> {
        val raw = prefs.getString("followed_artists", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = o.optString("n").trim()
                    if (name.isBlank()) continue
                    add(
                        com.axiotune.app.model.ArtistItem(
                            name = name,
                            avatarUrl = o.optString("a"),
                            browseId = o.optString("b")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun toggleFollowArtist(artist: com.axiotune.app.model.ArtistItem): List<com.axiotune.app.model.ArtistItem> = synchronized(storeLock) {
        val current = getFollowedArtists().toMutableList()
        val key = artist.name.trim().lowercase()
        val idx = current.indexOfFirst {
            (artist.browseId.isNotBlank() && it.browseId == artist.browseId) ||
                it.name.trim().lowercase() == key
        }
        if (idx >= 0) current.removeAt(idx) else current.add(0, artist)
        val arr = JSONArray()
        current.take(100).forEach { a ->
            arr.put(JSONObject().put("n", a.name).put("a", a.avatarUrl).put("b", a.browseId))
        }
        prefs.edit { putString("followed_artists", arr.toString()) }
        current
    }

    fun getCachedHome(): List<Track> = readTrackList("cached_home")
    fun saveCachedHome(list: List<Track>) = synchronized(storeLock) { writeTrackList("cached_home", list) }

    fun getHomeRefreshCount(): Int = prefs.getInt("home_refresh_count", 0)
    fun incrementHomeRefreshCount(): Int = synchronized(storeLock) {
        val next = (getHomeRefreshCount() + 1) % 1000
        prefs.edit { putInt("home_refresh_count", next) }
        next
    }

    fun getCachedHomeShelves(): List<HomeShelf> {
        val raw = prefs.getString("cached_home_shelves", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val itemsArr = o.optJSONArray("items") ?: JSONArray()
                    val items = buildList {
                        for (j in 0 until itemsArr.length()) {
                            val io = itemsArr.optJSONObject(j) ?: continue
                            val id = io.optString("id")
                            val title = io.optString("t")
                            if (id.isBlank() || title.isBlank()) continue
                            val kind = runCatching { HomeItemKind.valueOf(io.optString("k")) }
                                .getOrDefault(HomeItemKind.SONG)
                            add(
                                HomeShelfItem(
                                    id = id,
                                    kind = kind,
                                    title = title,
                                    subtitle = io.optString("s"),
                                    coverUrl = io.optString("c"),
                                    videoId = io.optString("v"),
                                    browseId = io.optString("b"),
                                    playlistId = io.optString("p")
                                )
                            )
                        }
                    }
                    if (items.isNotEmpty()) {
                        val layout = runCatching { HomeShelfLayout.valueOf(o.optString("l")) }
                            .getOrDefault(HomeShelfLayout.SQUARE_CARDS)
                        add(
                            HomeShelf(
                                id = o.optString("id", "sh_$i"),
                                title = o.optString("t"),
                                strapline = o.optString("st"),
                                moreBrowseId = o.optString("mb"),
                                layout = layout,
                                items = items
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCachedHomeShelves(shelves: List<HomeShelf>) {
        val arr = JSONArray()
        shelves.take(14).forEach { sh ->
            val itemsArr = JSONArray()
            sh.items.take(30).forEach { it ->
                itemsArr.put(
                    JSONObject()
                        .put("id", it.id)
                        .put("k", it.kind.name)
                        .put("t", it.title)
                        .put("s", it.subtitle)
                        .put("c", it.coverUrl)
                        .put("v", it.videoId)
                        .put("b", it.browseId)
                        .put("p", it.playlistId)
                )
            }
            arr.put(
                JSONObject()
                    .put("id", sh.id)
                    .put("t", sh.title)
                    .put("st", sh.strapline)
                    .put("mb", sh.moreBrowseId)
                    .put("l", sh.layout.name)
                    .put("items", itemsArr)
            )
        }
        prefs.edit { putString("cached_home_shelves", arr.toString()) }
    }

    private fun readTrackList(key: String): List<Track> {
        val raw = prefs.getString(key, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val t = runCatching { o.toTrack() }.getOrNull() ?: continue
                    if (t.id.isNotBlank()) add(t)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeTrackList(key: String, list: List<Track>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit { putString(key, arr.toString()) }
    }

    private fun Track.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("artist", artist)
        .put("coverUrl", coverUrl)
        .put("durationMs", durationMs)

    private fun JSONObject.toTrack(): Track = Track(
        id = optNonNullString("id"),
        title = optNonNullString("title", "Unknown"),
        artist = optNonNullString("artist", "Unknown Artist"),
        coverUrl = optNonNullString("coverUrl"),
        durationMs = optLong("durationMs", 0L)
    )
}
