package com.axiotune.app.data

import com.axiotune.app.model.AccountProfile
import com.axiotune.app.model.ArtistItem
import com.axiotune.app.model.AudioQuality
import com.axiotune.app.model.StreamResult
import com.axiotune.app.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Direct-from-phone YouTube Music InnerTube client with:
 * - Cached visitorData token (prevents anonymous bot flags)
 * - Native mobile profiles sent WITHOUT web Origin/Referer headers
 * - Updated multi-client stream fallback ladder + diagnostic error reporting
 * - Authenticated account profile lookup for real Google sign-in verification
 */
class InnerTubeClient(private val store: AppStore) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val visitorLock = Any()
    private val http = NetworkClient.shared.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    // Dedicated fail-fast client for stream resolution so unreachable endpoints don't stall playback
    private val streamHttp = NetworkClient.shared.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedVisitorData: String = ""

    @Volatile
    var lastPlaylistError: String = ""
        private set

    suspend fun prewarmVisitorData() = withContext(Dispatchers.IO) {
        ensureVisitorData()
    }

    data class StreamLookup(
        val result: StreamResult?,
        val reason: String
    )

    private data class ClientProfile(
        val name: String,
        val version: String,
        val userAgent: String,
        val apiHost: String = "https://www.youtube.com",
        val sendOriginHeader: Boolean = false,
        val origin: String = "https://music.youtube.com",
        val useAuth: Boolean = false,
        val extraClient: JSONObject.() -> Unit = {},
        val extraBody: JSONObject.() -> Unit = {}
    )

    private val androidVrNew = ClientProfile(
        name = "ANDROID_VR",
        version = "1.62.27",
        userAgent = "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
        apiHost = "https://www.youtube.com",
        sendOriginHeader = false,
        extraClient = {
            put("deviceMake", "Oculus")
            put("deviceModel", "Quest 3")
            put("osName", "Android")
            put("osVersion", "12L")
            put("androidSdkVersion", 32)
        }
    )

    private val iosNew = ClientProfile(
        name = "IOS",
        version = "20.10.4",
        userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
        apiHost = "https://www.youtube.com",
        sendOriginHeader = false,
        extraClient = {
            put("deviceMake", "Apple")
            put("deviceModel", "iPhone16,2")
            put("osName", "iPhone")
            put("osVersion", "18.3.2.22D82")
        }
    )

    private val visionOs = ClientProfile(
        name = "VISIONOS",
        version = "0.1",
        userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15",
        apiHost = "https://www.youtube.com",
        sendOriginHeader = false,
        extraClient = {
            put("deviceMake", "Apple")
            put("deviceModel", "RealityDevice14,1")
            put("osName", "visionOS")
            put("osVersion", "2.0")
        }
    )

    private val androidMusic = ClientProfile(
        name = "ANDROID_MUSIC",
        version = "8.10.52",
        userAgent = "com.google.android.apps.youtube.music/8.10.52 (Linux; U; Android 14) gzip",
        apiHost = "https://music.youtube.com",
        sendOriginHeader = false,
        extraClient = { put("androidSdkVersion", 34) }
    )

    private val androidVrLegacy = ClientProfile(
        name = "ANDROID_VR",
        version = "1.60.19",
        userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
        apiHost = "https://www.youtube.com",
        sendOriginHeader = false,
        extraClient = {
            put("deviceMake", "Oculus")
            put("deviceModel", "Quest 3")
            put("osName", "Android")
            put("osVersion", "12L")
            put("androidSdkVersion", 32)
        }
    )

    private val tvEmbedded = ClientProfile(
        name = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
        version = "2.0",
        userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
        apiHost = "https://www.youtube.com",
        sendOriginHeader = true,
        origin = "https://www.youtube.com",
        useAuth = false,
        extraBody = {
            put("thirdParty", JSONObject().put("embedUrl", "https://www.youtube.com/"))
        }
    )

    private val webRemix = ClientProfile(
        name = "WEB_REMIX",
        version = "1.20250401.01.00",
        userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36",
        apiHost = "https://music.youtube.com",
        sendOriginHeader = true,
        origin = "https://music.youtube.com",
        useAuth = true
    )

    private fun ensureVisitorData(): String {
        if (cachedVisitorData.isNotBlank()) return cachedVisitorData
        return synchronized(visitorLock) {
            if (cachedVisitorData.isNotBlank()) return@synchronized cachedVisitorData
            runCatching {
                val body = JSONObject().put(
                    "context",
                    JSONObject().put(
                        "client",
                        JSONObject()
                            .put("clientName", "WEB_REMIX")
                            .put("clientVersion", "1.20250401.01.00")
                            .put("hl", "en")
                            .put("gl", "IN")
                    )
                )
                val req = Request.Builder()
                    .url("https://music.youtube.com/youtubei/v1/visitor_id?prettyPrint=false")
                    .header("User-Agent", webRemix.userAgent)
                    .header("Origin", "https://music.youtube.com")
                    .header("Content-Type", "application/json")
                    .post(body.toString().toRequestBody(jsonType))
                    .build()
                http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@runCatching ""
                    val json = JSONObject(res.body?.string() ?: return@runCatching "")
                    val vd = json.optJSONObject("responseContext")?.optString("visitorData").orEmpty()
                    if (vd.isNotBlank()) cachedVisitorData = vd
                    vd
                }
            }.getOrDefault("")
        }
    }

    /**
     * Fetches the logged-in user's personalized YouTube Music Home feed (FEmusic_home):
     * extracts Quick Picks, Picked/Listen Again, New Releases, and Artists from carousel shelves.
     */
    data class AuthenticatedHomeFeed(
        val quickPicks: List<Track> = emptyList(),
        val pickedForNow: List<Track> = emptyList(),
        val newReleases: List<Track> = emptyList(),
        val artists: List<ArtistItem> = emptyList()
    )

    suspend fun fetchAuthenticatedHome(): AuthenticatedHomeFeed? = withContext(Dispatchers.IO) {
        if (store.getAuthCookie().isBlank()) return@withContext null
        val body = baseBody(webRemix).put("browseId", "FEmusic_home")
        val json = post("/youtubei/v1/browse?prettyPrint=false", body, webRemix) ?: return@withContext null
        val allTracks = mutableListOf<Track>()
        val quickTracks = mutableListOf<Track>()
        val newTracks = mutableListOf<Track>()
        val artists = mutableListOf<ArtistItem>()
        val seenIds = mutableSetOf<String>()
        val seenArtists = mutableSetOf<String>()

        // Parse both shelf item renderers (musicResponsiveListItemRenderer + musicTwoRowItemRenderer)
        collectByKey(json, "musicResponsiveListItemRenderer") { obj ->
            val vid = obj.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() }
                ?: findStringByKey(obj, "videoId") ?: return@collectByKey
            if (!seenIds.add(vid)) return@collectByKey
            val flex = obj.optJSONArray("flexColumns") ?: return@collectByKey
            val title = readFlexRuns(flex, 0)?.trim().orEmpty()
            if (title.isBlank()) return@collectByKey
            val artist = readFlexRuns(flex, 1)?.split("•")?.firstOrNull()?.trim().orEmpty().ifBlank { "Unknown Artist" }
            val tr = Track(id = vid, title = title, artist = artist, coverUrl = upgradeThumb(readBestThumb(obj), vid))
            quickTracks.add(tr)
            allTracks.add(tr)
        }
        collectByKey(json, "musicTwoRowItemRenderer") { obj ->
            val nav = obj.optJSONObject("navigationEndpoint")
            val vid = nav?.optJSONObject("watchEndpoint")?.optString("videoId").orEmpty()
            val browse = nav?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
            val title = joinRuns(obj.optJSONObject("title")).trim()
            if (title.isBlank()) return@collectByKey
            val sub = joinRuns(obj.optJSONObject("subtitle")).split("•").lastOrNull()?.trim().orEmpty().ifBlank { "Recommended" }
            val thumb = readTwoRowThumb(obj)
            if (vid.isNotBlank() && seenIds.add(vid)) {
                val tr = Track(id = vid, title = title, artist = sub, coverUrl = upgradeThumb(thumb, vid))
                newTracks.add(tr)
                allTracks.add(tr)
            } else if (browse.startsWith("UC") && thumb.isNotBlank() && seenArtists.add(title.lowercase())) {
                artists.add(ArtistItem(name = title, avatarUrl = upgradeThumb(thumb, ""), browseId = browse))
            }
        }
        if (allTracks.isEmpty()) return@withContext null
        AuthenticatedHomeFeed(
            quickPicks = quickTracks.ifEmpty { allTracks }.take(16),
            pickedForNow = allTracks.drop(6).ifEmpty { allTracks }.take(16),
            newReleases = newTracks.ifEmpty { allTracks.reversed() }.take(16),
            artists = artists.take(12)
        )
    }

    /** Fetches the user's YouTube Music Liked Songs trying VLLM, LM, then FEmusic_liked_videos (up to 200 tracks). */
    suspend fun fetchLikedSongs(): List<Track> = withContext(Dispatchers.IO) {
        if (resolveEffectiveCookie().isBlank()) return@withContext emptyList()
        for (bid in listOf("VLLM", "LM", "FEmusic_liked_videos")) {
            val body = baseBody(webRemix).put("browseId", bid)
            val json = post("/youtubei/v1/browse?prettyPrint=false", body, webRemix) ?: continue
            val tracks = parseTracksFromSearch(json, limit = 200)
            if (tracks.isNotEmpty()) return@withContext tracks
        }
        emptyList()
    }

    /** Fetches the user's YouTube Music History (FEmusic_history, up to 100 tracks). */
    suspend fun fetchAccountHistory(): List<Track> = withContext(Dispatchers.IO) {
        if (resolveEffectiveCookie().isBlank()) return@withContext emptyList()
        val body = baseBody(webRemix).put("browseId", "FEmusic_history")
        val json = post("/youtubei/v1/browse?prettyPrint=false", body, webRemix) ?: return@withContext emptyList()
        parseTracksFromSearch(json, limit = 100)
    }

    /** Fetches the user's YouTube Music Playlists (merges liked_playlists, library_landing & aggregation). */
    suspend fun fetchAccountPlaylists(): List<com.axiotune.app.model.LocalPlaylist> = withContext(Dispatchers.IO) {
        if (resolveEffectiveCookie().isBlank()) {
            lastPlaylistError = "Not signed in"
            return@withContext emptyList()
        }
        lastPlaylistError = ""
        val out = mutableListOf<com.axiotune.app.model.LocalPlaylist>()
        val seen = mutableSetOf<String>()
        ensureVisitorData()
        for (sourceBid in listOf("FEmusic_liked_playlists", "FEmusic_library_landing", "FEplaylist_aggregation")) {
            val body = baseBody(webRemix).put("browseId", sourceBid)
            val json = post("/youtubei/v1/browse?prettyPrint=false", body, webRemix, recordError = true) ?: continue
            collectByKey(json, "musicTwoRowItemRenderer") { obj ->
                val rawBid = obj.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
                    .ifBlank {
                        obj.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)
                            ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
                    }
                    .ifBlank {
                        obj.optJSONObject("thumbnailOverlay")?.optJSONObject("musicItemThumbnailOverlayRenderer")
                            ?.optJSONObject("content")?.optJSONObject("musicPlayButtonRenderer")
                            ?.optJSONObject("playNavigationEndpoint")?.optJSONObject("watchEndpoint")?.optString("playlistId").orEmpty()
                    }
                val title = joinRuns(obj.optJSONObject("title")).trim()
                if (rawBid.isBlank() || title.isBlank()) return@collectByKey
                if (rawBid.startsWith("UC") || rawBid.startsWith("MPRE") || rawBid == "SE") return@collectByKey
                val bid = if (rawBid.startsWith("VL") || rawBid.startsWith("LM")) rawBid else "VL$rawBid"
                if (!seen.add(bid)) return@collectByKey
                val sub = joinRuns(obj.optJSONObject("subtitle")).trim()
                val cover = upgradeThumb(readTwoRowThumb(obj), "")
                out.add(com.axiotune.app.model.LocalPlaylist(id = bid, name = title, coverUrl = cover, subtitle = sub, isRemote = true))
            }
            collectByKey(json, "musicResponsiveListItemRenderer") { obj ->
                val rawBid = obj.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
                    .ifBlank {
                        obj.optJSONArray("flexColumns")?.optJSONObject(0)
                            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                            ?.optJSONObject("text")?.optJSONArray("runs")?.optJSONObject(0)
                            ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
                    }
                val flex = obj.optJSONArray("flexColumns") ?: return@collectByKey
                val title = readFlexRuns(flex, 0)?.trim().orEmpty()
                if (rawBid.isBlank() || title.isBlank() || rawBid.startsWith("UC") || rawBid == "SE") return@collectByKey
                val bid = if (rawBid.startsWith("VL") || rawBid.startsWith("LM")) rawBid else "VL$rawBid"
                if (!seen.add(bid)) return@collectByKey
                val sub = readFlexRuns(flex, 1)?.trim().orEmpty()
                val cover = upgradeThumb(readBestThumb(obj), "")
                out.add(com.axiotune.app.model.LocalPlaylist(id = bid, name = title, coverUrl = cover, subtitle = sub, isRemote = true))
            }
        }
        if (out.isEmpty() && lastPlaylistError.isBlank()) {
            lastPlaylistError = "No playlists returned (try re-signing in)"
        }
        out.take(80)
    }

    /** Fetches tracks inside any YouTube Music playlist ID (`VL...` or raw `PL...` / `RD...`). */
    suspend fun fetchPlaylistTracks(playlistId: String): List<Track> = withContext(Dispatchers.IO) {
        if (playlistId.isBlank()) return@withContext emptyList()
        val browseId = if (playlistId.startsWith("VL") || playlistId.startsWith("LM")) playlistId else "VL$playlistId"
        val body = baseBody(webRemix).put("browseId", browseId)
        val json = post("/youtubei/v1/browse?prettyPrint=false", body, webRemix) ?: return@withContext emptyList()
        parseTracksFromSearch(json, limit = 200)
    }

    /** Fetches the user's real subscribed/library artists (`FEmusic_library_corpus_track_artists` / `corpus_artists`). */
    suspend fun fetchLibraryArtists(): List<ArtistItem> = withContext(Dispatchers.IO) {
        if (resolveEffectiveCookie().isBlank()) return@withContext emptyList()
        val out = mutableListOf<ArtistItem>()
        val seen = mutableSetOf<String>()
        for (bid in listOf("FEmusic_library_corpus_track_artists", "FEmusic_library_corpus_artists")) {
            val body = baseBody(webRemix).put("browseId", bid)
            val json = post("/youtubei/v1/browse?prettyPrint=false", body, webRemix) ?: continue
            collectByKey(json, "musicResponsiveListItemRenderer") { obj ->
                val flex = obj.optJSONArray("flexColumns") ?: return@collectByKey
                val name = readFlexRuns(flex, 0)?.trim().orEmpty()
                if (name.isBlank() || !seen.add(name.lowercase())) return@collectByKey
                val abid = obj.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
                val avatar = upgradeThumb(readBestThumb(obj), "")
                out.add(ArtistItem(name = name, avatarUrl = avatar, browseId = abid))
            }
            if (out.isNotEmpty()) break
        }
        out.take(40)
    }

    private fun resolveEffectiveCookie(cookieOverride: String = ""): String {
        if (cookieOverride.isNotBlank()) return cookieOverride
        val stored = store.getAuthCookie()
        if (stored.isNotBlank()) return stored
        return runCatching {
            val cm = android.webkit.CookieManager.getInstance()
            cm.getCookie("https://music.youtube.com").orEmpty()
                .ifBlank { cm.getCookie("https://www.youtube.com").orEmpty() }
        }.getOrDefault("")
    }

    private fun readTwoRowThumb(obj: JSONObject): String {
        val thumbs = obj.optJSONObject("thumbnailRenderer")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?: return ""
        return if (thumbs.length() > 0) thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty() else ""
    }

    suspend fun searchSongs(query: String): List<Track> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val body = baseBody(webRemix)
            .put("query", query.trim())
            .put("params", "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D")
        val json = post("/youtubei/v1/search?prettyPrint=false", body, webRemix) ?: return@withContext emptyList()
        val results = parseTracksFromSearch(json)
        if (results.isNotEmpty()) return@withContext results
        val fallbackBody = baseBody(webRemix).put("query", query.trim())
        val fallbackJson = post("/youtubei/v1/search?prettyPrint=false", fallbackBody, webRemix) ?: return@withContext emptyList()
        parseTracksFromSearch(fallbackJson)
    }

    suspend fun searchArtists(query: String): List<ArtistItem> = withContext(Dispatchers.IO) {
        val body = baseBody(webRemix)
            .put("query", query.trim())
            .put("params", "EgWKAQIgAWoKEAMQBBAJEAoQBQ%3D%3D")
        val json = post("/youtubei/v1/search?prettyPrint=false", body, webRemix) ?: return@withContext emptyList()
        val out = mutableListOf<ArtistItem>()
        val seen = mutableSetOf<String>()
        collectByKey(json, "musicResponsiveListItemRenderer") { obj ->
            val flex = obj.optJSONArray("flexColumns") ?: return@collectByKey
            val name = readFlexRuns(flex, 0)?.trim().orEmpty()
            if (name.isBlank() || !seen.add(name.lowercase())) return@collectByKey
            val browseId = obj.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
            val avatar = upgradeThumb(readBestThumb(obj), "")
            if (avatar.isNotBlank()) out.add(ArtistItem(name = name, avatarUrl = avatar, browseId = browseId))
        }
        out.take(12)
    }

    suspend fun fetchRadioQueue(videoId: String): List<Track> = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext emptyList()
        val body = baseBody(webRemix)
            .put("videoId", videoId)
            .put("playlistId", "RDAMVM$videoId")
            .put("isAudioOnly", true)
        val json = post("/youtubei/v1/next?prettyPrint=false", body, webRemix) ?: return@withContext emptyList()
        parseTracksFromNext(json, videoId)
    }

    suspend fun resolveStream(
        videoId: String,
        quality: AudioQuality = AudioQuality.MAX
    ): StreamResult? = resolveStreamDiagnostic(videoId, quality).result

    suspend fun resolveStreamDiagnostic(
        videoId: String,
        quality: AudioQuality = AudioQuality.MAX,
        excludeClients: Set<String> = emptySet()
    ): StreamLookup = withContext(Dispatchers.IO) {
        val vd = ensureVisitorData()
        val allProfiles = listOf(
            androidVrNew,
            iosNew,
            visionOs,
            androidMusic,
            androidVrLegacy,
            tvEmbedded,
            webRemix
        )
        val profiles = allProfiles.filterNot { it.name + ":" + it.version in excludeClients }
        var lastReason = "No playable audio URL returned"

        for (profile in profiles) {
            val body = baseBody(profile, vd)
                .put("videoId", videoId)
                .put("contentCheckOk", true)
                .put("racyCheckOk", true)
            profile.extraBody(body)

            val json = post("/youtubei/v1/player?prettyPrint=false", body, profile, fastTimeout = true)
            if (json == null) {
                lastReason = "${profile.name}: network/HTTP error"
                continue
            }
            val ps = json.optJSONObject("playabilityStatus")
            val status = ps?.optString("status").orEmpty()
            if (status.isNotBlank() && status != "OK") {
                val r = ps?.optString("reason").orEmpty()
                lastReason = "${profile.name}: $status ${r.take(40)}".trim()
                continue
            }
            val streaming = json.optJSONObject("streamingData")
            if (streaming == null) {
                lastReason = "${profile.name}: no streamingData"
                continue
            }
            val adaptive = streaming.optJSONArray("adaptiveFormats")
            val progressive = streaming.optJSONArray("formats")
            val best = pickBestAudioFormat(adaptive, quality)
                ?: pickBestAudioFormat(progressive, quality, allowMuxed = true)
            if (best == null) {
                lastReason = "${profile.name}: cipher/no direct URL"
                continue
            }
            val url = best.optString("url")
            if (!url.startsWith("https://")) {
                lastReason = "${profile.name}: invalid/empty URL"
                continue
            }
            val mime = best.optString("mimeType", "audio/mp4").substringBefore(";").trim()
            val bitrate = best.optInt("averageBitrate", best.optInt("bitrate", 128000)) / 1000
            return@withContext StreamLookup(
                result = StreamResult(
                    url = url,
                    userAgent = profile.userAgent,
                    mimeType = mime,
                    bitrateKbps = bitrate,
                    clientName = "${profile.name}:${profile.version}"
                ),
                reason = "OK"
            )
        }
        StreamLookup(result = null, reason = lastReason)
    }

    /**
     * Verifies a Google/YouTube Music session cookie and fetches the user's real display name,
     * handle/email, and avatar URL from InnerTube account_menu.
     */
    suspend fun fetchAccountInfo(cookieOverride: String = ""): AccountProfile? = withContext(Dispatchers.IO) {
        val cookie = cookieOverride.ifBlank { store.getAuthCookie() }
        if (cookie.isBlank()) return@withContext null
        val body = baseBody(webRemix)
        val json = post("/youtubei/v1/account/account_menu?prettyPrint=false", body, webRemix, cookieOverride = cookie)
            ?: return@withContext null
        var name = ""
        var email = ""
        var avatar = ""
        collectByKey(json, "activeAccountHeaderRenderer") { obj ->
            if (name.isBlank()) name = joinRuns(obj.optJSONObject("accountName")).trim()
            if (email.isBlank()) {
                email = joinRuns(obj.optJSONObject("channelHandle")).trim()
                    .ifBlank { joinRuns(obj.optJSONObject("email")).trim() }
            }
            if (avatar.isBlank()) {
                val thumbs = obj.optJSONObject("accountPhoto")?.optJSONArray("thumbnails")
                if (thumbs != null && thumbs.length() > 0) {
                    avatar = thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
                }
            }
        }
        if (name.isBlank() && email.isBlank()) return@withContext null
        AccountProfile(name = name, email = email, avatarUrl = avatar)
    }

    private fun pickBestAudioFormat(
        formats: JSONArray?,
        quality: AudioQuality,
        allowMuxed: Boolean = false
    ): JSONObject? {
        if (formats == null || formats.length() == 0) return null
        val candidates = mutableListOf<JSONObject>()
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val mime = f.optString("mimeType")
            val url = f.optString("url")
            if (url.isBlank()) continue
            if (mime.startsWith("audio/") || (allowMuxed && mime.startsWith("video/mp4"))) {
                candidates.add(f)
            }
        }
        if (candidates.isEmpty()) return null
        val m4a = candidates.filter { it.optString("mimeType").contains("mp4") }
        val pool = if (m4a.isNotEmpty()) m4a else candidates
        val underCap = pool.filter {
            val br = it.optInt("averageBitrate", it.optInt("bitrate", 0))
            br <= quality.maxBitrateBps
        }
        val finalPool = if (underCap.isNotEmpty()) underCap else pool
        return finalPool.maxByOrNull { it.optInt("averageBitrate", it.optInt("bitrate", 0)) }
    }

    private fun baseBody(profile: ClientProfile, visitorData: String = cachedVisitorData): JSONObject {
        val client = JSONObject()
            .put("clientName", profile.name)
            .put("clientVersion", profile.version)
            .put("hl", "en")
            .put("gl", "IN")
        if (visitorData.isNotBlank()) client.put("visitorData", visitorData)
        profile.extraClient(client)
        return JSONObject().put("context", JSONObject().put("client", client))
    }

    private fun post(
        path: String,
        body: JSONObject,
        profile: ClientProfile,
        cookieOverride: String = "",
        fastTimeout: Boolean = false,
        recordError: Boolean = false
    ): JSONObject? {
        return runCatching {
            val builder = Request.Builder()
                .url(profile.apiHost + path)
                .header("User-Agent", profile.userAgent)
                .header("Content-Type", "application/json")
                .header("X-YouTube-Client-Version", profile.version)
                .post(body.toString().toRequestBody(jsonType))

            // WEB_REMIX requires X-YouTube-Client-Name: 67 for authenticated library/playlist endpoints
            if (profile.name == "WEB_REMIX") {
                builder.header("X-YouTube-Client-Name", "67")
            }
            if (cachedVisitorData.isNotBlank()) {
                builder.header("X-Goog-Visitor-Id", cachedVisitorData)
            }

            if (profile.sendOriginHeader) {
                builder.header("Origin", profile.origin)
                builder.header("X-Origin", profile.origin)
                builder.header("Referer", "${profile.origin}/")
            }

            if (profile.useAuth) {
                val cookie = resolveEffectiveCookie(cookieOverride)
                if (cookie.isNotBlank()) {
                    builder.header("Cookie", cookie)
                    buildSapiSidHash(cookie, profile.origin)?.let {
                        builder.header("Authorization", it)
                    }
                    builder.header("X-Goog-AuthUser", "0")
                }
            }
            val client = if (fastTimeout) streamHttp else http
            client.newCall(builder.build()).execute().use { res ->
                if (!res.isSuccessful) {
                    if (recordError) lastPlaylistError = "HTTP ${res.code} from YouTube Music"
                    return@runCatching null
                }
                val raw = res.body?.string() ?: return@runCatching null
                JSONObject(raw)
            }
        }.getOrElse { e ->
            if (recordError) lastPlaylistError = e.message?.take(48) ?: "Network error"
            null
        }
    }

    private fun buildSapiSidHash(cookie: String, origin: String): String? {
        val sapisid = cookie.split(";")
            .map { it.trim() }
            .firstOrNull {
                it.startsWith("SAPISID=") ||
                    it.startsWith("__Secure-3PAPISID=") ||
                    it.startsWith("__Secure-1PAPISID=")
            }
            ?.substringAfter("=")
            ?.takeIf { it.isNotBlank() }
            ?: return null
        val ts = System.currentTimeMillis() / 1000L
        val hashInput = "$ts $sapisid $origin"
        val digest = MessageDigest.getInstance("SHA-1").digest(hashInput.toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "SAPISIDHASH ${ts}_$hex"
    }

    private fun parseTracksFromSearch(json: JSONObject, limit: Int = 24): List<Track> {
        val out = mutableListOf<Track>()
        val seen = mutableSetOf<String>()
        collectByKey(json, "musicResponsiveListItemRenderer") { obj ->
            val vid = obj.optJSONObject("playlistItemData")?.optString("videoId")
                ?.takeIf { it.isNotBlank() }
                ?: obj.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotBlank() }
                ?: findStringByKey(obj, "videoId")
                ?: return@collectByKey
            if (!seen.add(vid)) return@collectByKey
            val flex = obj.optJSONArray("flexColumns") ?: return@collectByKey
            val title = readFlexRuns(flex, 0)?.trim().orEmpty()
            if (title.isBlank()) return@collectByKey
            val subRuns = readFlexRuns(flex, 1).orEmpty()
            val parts = subRuns.split("•").map { it.trim() }.filter { it.isNotBlank() }
            val artist = parts.firstOrNull {
                !it.equals("Song", true) && !it.equals("Video", true) && !it.equals("Single", true) && !Regex("^\\d+:\\d+$").matches(it)
            } ?: "Unknown Artist"
            val durStr = parts.firstOrNull { Regex("^\\d+:\\d{2}(?::\\d{2})?$").matches(it) }.orEmpty()
            val durMs = parseDurationMs(durStr)
            val thumb = upgradeThumb(readBestThumb(obj), vid)
            out.add(Track(id = vid, title = title, artist = artist, coverUrl = thumb, durationMs = durMs))
        }
        return out.take(limit)
    }

    private fun parseDurationMs(raw: String): Long {
        val parts = raw.split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]) * 1000L
            3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
            else -> 0L
        }
    }

    private fun parseTracksFromNext(json: JSONObject, excludeId: String): List<Track> {
        val out = mutableListOf<Track>()
        val seen = mutableSetOf(excludeId)
        collectByKey(json, "playlistPanelVideoRenderer") { obj ->
            val vid = obj.optString("videoId")
            if (vid.isBlank() || !seen.add(vid)) return@collectByKey
            val title = joinRuns(obj.optJSONObject("title")).trim()
            if (title.isBlank()) return@collectByKey
            val byline = joinRuns(obj.optJSONObject("shortBylineText"))
            val artist = byline.substringBefore("•").trim().ifBlank { "Unknown Artist" }
            val thumb = upgradeThumb(readBestThumb(obj), vid)
            out.add(Track(id = vid, title = title, artist = artist, coverUrl = thumb))
        }
        return out.take(25)
    }

    private fun collectByKey(node: Any?, key: String, onItem: (JSONObject) -> Unit) {
        when (node) {
            is JSONObject -> {
                val target = node.optJSONObject(key)
                if (target != null) onItem(target)
                val it = node.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    if (k != key) collectByKey(node.opt(k), key, onItem)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) collectByKey(node.opt(i), key, onItem)
            }
        }
    }

    private fun findStringByKey(node: Any?, key: String): String? {
        when (node) {
            is JSONObject -> {
                val v = node.optString(key)
                if (v.isNotBlank() && v.length == 11) return v
                val it = node.keys()
                while (it.hasNext()) {
                    val found = findStringByKey(node.opt(it.next()), key)
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = findStringByKey(node.opt(i), key)
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun readFlexRuns(flex: JSONArray, index: Int): String? {
        val col = flex.optJSONObject(index)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer") ?: return null
        return joinRuns(col.optJSONObject("text"))
    }

    private fun joinRuns(textObj: JSONObject?): String {
        val runs = textObj?.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text") ?: "")
        }
        return sb.toString()
    }

    private fun readBestThumb(obj: JSONObject): String {
        val thumbs = obj.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?: obj.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            ?: return ""
        return if (thumbs.length() > 0) thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty() else ""
    }

    private fun upgradeThumb(raw: String, videoId: String): String {
        if (raw.contains("googleusercontent.com") || raw.contains("ggpht.com")) {
            return raw
                .replace(Regex("=w\\d+-h\\d+[^&\\s]*"), "=w1200-h1200-p-l90-rj")
                .replace(Regex("=s\\d+[^&\\s]*"), "=s1200")
        }
        if (raw.contains("i.ytimg.com/vi/")) {
            return raw.replace("/hqdefault.jpg", "/sddefault.jpg").replace("/mqdefault.jpg", "/sddefault.jpg")
        }
        if (raw.isNotBlank()) return raw
        if (videoId.isBlank()) return ""
        return "https://i.ytimg.com/vi/$videoId/sddefault.jpg"
    }
}
