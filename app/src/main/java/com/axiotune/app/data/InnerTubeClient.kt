package com.axiotune.app.data

import com.axiotune.app.model.AccountProfile
import com.axiotune.app.model.ArtistItem
import com.axiotune.app.model.ArtistPageData
import com.axiotune.app.model.AudioQuality
import com.axiotune.app.model.HomeItemKind
import com.axiotune.app.model.HomeShelf
import com.axiotune.app.model.HomeShelfItem
import com.axiotune.app.model.HomeShelfLayout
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
        .connectTimeout(3500, TimeUnit.MILLISECONDS)
        .readTimeout(5000, TimeUnit.MILLISECONDS)
        .callTimeout(8000, TimeUnit.MILLISECONDS)
        .build()

    // No-redirect client for authenticated tracking pings so Google cookies/SAPISIDHASH never follow cross-host redirects
    private val authPingHttp = NetworkClient.shared.newBuilder()
        .connectTimeout(3500, TimeUnit.MILLISECONDS)
        .readTimeout(5000, TimeUnit.MILLISECONDS)
        .callTimeout(8000, TimeUnit.MILLISECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val visitorFetchInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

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
        val existing = cachedVisitorData
        if (existing.isNotBlank()) return existing
        if (!visitorFetchInFlight.compareAndSet(false, true)) {
            return cachedVisitorData
        }
        return try {
            val fetched = runCatching {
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
                    json.optJSONObject("responseContext")?.optNonNullString("visitorData").orEmpty()
                }
            }.getOrDefault("")
            if (fetched.isNotBlank()) {
                synchronized(visitorLock) {
                    if (cachedVisitorData.isBlank()) cachedVisitorData = fetched
                }
            }
            cachedVisitorData
        } finally {
            visitorFetchInFlight.set(false)
        }
    }

    /**
     * Fetches exact YouTube Music `FEmusic_home` shelves across pagination continuations
     * (personalized with the user's Google cookie when signed in, clean anonymous shelves otherwise).
     * Preserves real headings, straplines, albums (MPREb_), playlists/mixes (VL/RD), artists (UC), and songs.
     */
    suspend fun fetchHomeShelves(maxPages: Int = 4): List<HomeShelf> = withContext(Dispatchers.IO) {
        val vd = ensureVisitorData()
        val shelves = mutableListOf<HomeShelf>()
        val seenTitles = mutableSetOf<String>()

        fun parseSectionList(contents: JSONArray?) {
            if (contents == null) return
            for (i in 0 until contents.length()) {
                val entry = contents.optJSONObject(i) ?: continue
                val sh = entry.optJSONObject("musicCarouselShelfRenderer")
                    ?: entry.optJSONObject("musicImmersiveCarouselShelfRenderer")
                    ?: continue
                val hdr = sh.optJSONObject("header")
                    ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                    ?: continue
                val title = joinRuns(hdr.optJSONObject("title")).trim()
                if (title.isBlank()) continue
                val normTitle = title.lowercase()
                if (normTitle in seenTitles) continue
                val strap = joinRuns(hdr.optJSONObject("strapline")).trim()
                val moreBrowseId = hdr.optJSONObject("moreContentButton")
                    ?.optJSONObject("buttonRenderer")
                    ?.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId").orEmpty()
                val rawItems = sh.optJSONArray("contents") ?: continue
                val items = parseShelfItems(rawItems)
                if (items.isEmpty()) continue
                seenTitles.add(normTitle)
                shelves.add(
                    HomeShelf(
                        id = "yt_${shelves.size}_${normTitle.replace(Regex("[^a-z0-9]+"), "_").trim('_')}",
                        title = title,
                        strapline = strap,
                        moreBrowseId = moreBrowseId,
                        layout = classifyShelfLayout(title, strap, items),
                        items = items
                    )
                )
            }
        }

        val firstBody = baseBody(webRemix, vd).put("browseId", "FEmusic_home")
        val firstJson = post("/youtubei/v1/browse?prettyPrint=false", firstBody, webRemix) ?: return@withContext emptyList()
        val respVd = firstJson.optJSONObject("responseContext")?.optNonNullString("visitorData").orEmpty()
        if (respVd.isNotBlank()) cachedVisitorData = respVd
        val activeVd = cachedVisitorData.ifBlank { vd }

        val firstSec = firstJson.optJSONObject("contents")
            ?.optJSONObject("singleColumnBrowseResultsRenderer")
            ?.optJSONArray("tabs")
            ?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
        parseSectionList(firstSec?.optJSONArray("contents"))

        var nextToken = readContinuationToken(firstSec?.optJSONArray("continuations"))
        var page = 1
        while (nextToken.isNotBlank() && page < maxPages && shelves.size < 14) {
            val encTok = java.net.URLEncoder.encode(nextToken, "UTF-8")
            val contPath = "/youtubei/v1/browse?ctoken=$encTok&continuation=$encTok&type=next&prettyPrint=false"
            val contJson = post(contPath, baseBody(webRemix, activeVd), webRemix) ?: break
            val contSec = contJson.optJSONObject("continuationContents")
                ?.optJSONObject("sectionListContinuation")
                ?: break
            val beforeCount = shelves.size
            parseSectionList(contSec.optJSONArray("contents"))
            nextToken = readContinuationToken(contSec.optJSONArray("continuations"))
            page++
            if (shelves.size == beforeCount && nextToken.isBlank()) break
        }
        shelves
    }

    private fun readContinuationToken(arr: JSONArray?): String {
        if (arr == null || arr.length() == 0) return ""
        return arr.optJSONObject(0)
            ?.optJSONObject("nextContinuationData")
            ?.optString("continuation").orEmpty()
    }

    private fun parseShelfItems(arr: JSONArray): List<HomeShelfItem> {
        val out = mutableListOf<HomeShelfItem>()
        val seen = mutableSetOf<String>()
        for (i in 0 until arr.length()) {
            val wrap = arr.optJSONObject(i) ?: continue
            wrap.optJSONObject("musicResponsiveListItemRenderer")?.let { obj ->
                // Skip pure browse rows (albums/playlists/artists) so we never grab an unrelated nested videoId
                val rowBrowseId = obj.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optNonNullString("browseId").orEmpty()
                val directVid = obj.optJSONObject("playlistItemData")?.optNonNullString("videoId")?.takeIf { it.isNotBlank() }
                    ?: obj.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")?.optNonNullString("videoId")?.takeIf { it.isNotBlank() }
                if (directVid == null && rowBrowseId.isNotBlank()) return@let
                val vid = directVid
                    ?: obj.optJSONObject("overlay")?.optJSONObject("musicItemThumbnailOverlayRenderer")
                        ?.optJSONObject("content")?.optJSONObject("musicPlayButtonRenderer")
                        ?.optJSONObject("playNavigationEndpoint")?.optJSONObject("watchEndpoint")?.optNonNullString("videoId")?.takeIf { it.isNotBlank() }
                    ?: return@let
                val flex = obj.optJSONArray("flexColumns") ?: return@let
                val title = readFlexRuns(flex, 0)?.trim().orEmpty()
                if (title.isBlank() || !seen.add("s_$vid")) return@let
                val sub = readFlexRuns(flex, 1)?.trim().orEmpty().ifBlank { "Song" }
                val cover = upgradeThumb(readBestThumb(obj), vid)
                out.add(
                    HomeShelfItem(
                        id = vid,
                        kind = HomeItemKind.SONG,
                        title = title,
                        subtitle = sub,
                        coverUrl = cover,
                        videoId = vid
                    )
                )
            }
            wrap.optJSONObject("musicTwoRowItemRenderer")?.let { obj ->
                val nav = obj.optJSONObject("navigationEndpoint")
                val watch = nav?.optJSONObject("watchEndpoint")
                val browse = nav?.optJSONObject("browseEndpoint")
                val vid = watch?.optString("videoId").orEmpty()
                val plId = watch?.optString("playlistId").orEmpty()
                val browseId = browse?.optString("browseId").orEmpty()
                val title = joinRuns(obj.optJSONObject("title")).trim()
                if (title.isBlank()) return@let
                val sub = joinRuns(obj.optJSONObject("subtitle")).trim()
                val thumb = upgradeThumb(readTwoRowThumb(obj), vid)
                val kind = when {
                    browseId.startsWith("UC") -> HomeItemKind.ARTIST
                    browseId.startsWith("MPRE") -> HomeItemKind.ALBUM
                    vid.isNotBlank() && browseId.isBlank() -> HomeItemKind.SONG
                    browseId.startsWith("VLRD") || plId.startsWith("RD") || sub.startsWith("Mix", true) || title.contains(" Mix", true) -> HomeItemKind.MIX
                    browseId.isNotBlank() || plId.isNotBlank() -> HomeItemKind.PLAYLIST
                    else -> HomeItemKind.SONG
                }
                val itemId = when (kind) {
                    HomeItemKind.SONG -> vid.ifBlank { browseId.ifBlank { plId } }
                    HomeItemKind.ARTIST, HomeItemKind.ALBUM -> browseId
                    HomeItemKind.MIX, HomeItemKind.PLAYLIST -> browseId.ifBlank { plId }
                }
                if (itemId.isBlank() || !seen.add("${kind.name}_$itemId")) return@let
                out.add(
                    HomeShelfItem(
                        id = itemId,
                        kind = kind,
                        title = title,
                        subtitle = sub,
                        coverUrl = thumb,
                        videoId = vid,
                        browseId = browseId,
                        playlistId = plId
                    )
                )
            }
        }
        return out
    }

    private fun classifyShelfLayout(title: String, strapline: String, items: List<HomeShelfItem>): HomeShelfLayout {
        val t = title.lowercase()
        val s = strapline.lowercase()
        return when {
            t.contains("listen again") -> HomeShelfLayout.COMPACT_TWO_ROW
            t.contains("daily discover") || t.contains("quick pick") || t.contains("song mix") -> HomeShelfLayout.FOUR_ROW_LIST
            t.contains("new release") -> HomeShelfLayout.RELEASE_CARDS
            t.contains("mixed for you") || (items.isNotEmpty() && items.all { it.kind == HomeItemKind.MIX }) -> HomeShelfLayout.MIX_POSTERS
            t.contains("community") -> HomeShelfLayout.COMMUNITY_BANNERS
            s.contains("similar to") || t.contains("similar to") || items.any { it.kind == HomeItemKind.ARTIST } -> HomeShelfLayout.MIXED_SIMILAR
            else -> HomeShelfLayout.SQUARE_CARDS
        }
    }

    /** Fetches real album/EP/single tracks directly from YouTube Music using an `MPREb_...` browseId. */
    suspend fun fetchAlbumTracksByBrowseId(browseId: String): Pair<String, List<Track>> = withContext(Dispatchers.IO) {
        if (browseId.isBlank()) return@withContext "" to emptyList()
        val body = baseBody(webRemix).put("browseId", browseId)
        val json = post("/youtubei/v1/browse?prettyPrint=false", body, webRemix) ?: return@withContext "" to emptyList()
        var albumTitle = ""
        var albumCover = ""
        collectByKey(json, "musicResponsiveHeaderRenderer") { hdr ->
            if (albumTitle.isBlank()) albumTitle = joinRuns(hdr.optJSONObject("title")).trim()
            if (albumCover.isBlank()) albumCover = upgradeThumb(readBestThumb(hdr), "")
        }
        if (albumTitle.isBlank()) {
            collectByKey(json, "musicDetailHeaderRenderer") { hdr ->
                if (albumTitle.isBlank()) albumTitle = joinRuns(hdr.optJSONObject("title")).trim()
                if (albumCover.isBlank()) albumCover = upgradeThumb(readBestThumb(hdr), "")
            }
        }
        val tracks = parseTracksFromSearch(json, limit = 80).map { tr ->
            if (tr.coverUrl.isBlank() && albumCover.isNotBlank()) tr.copy(coverUrl = albumCover) else tr
        }
        albumTitle to tracks
    }

    /** Fetches an artist's top songs directly from YouTube Music using a `UC...` browseId. */
    suspend fun fetchArtistTracksByBrowseId(browseId: String): Pair<String, List<Track>> = withContext(Dispatchers.IO) {
        if (!browseId.startsWith("UC")) return@withContext "" to emptyList()
        val body = baseBody(webRemix).put("browseId", browseId)
        val json = post("/youtubei/v1/browse?prettyPrint=false", body, webRemix) ?: return@withContext "" to emptyList()
        var artistName = ""
        collectByKey(json, "musicImmersiveHeaderRenderer") { hdr ->
            if (artistName.isBlank()) artistName = joinRuns(hdr.optJSONObject("title")).trim()
        }
        val tracks = parseTracksFromSearch(json, limit = 40)
        artistName to tracks
    }

    /**
     * Fetches the complete YouTube Music artist page (`UC...` browseId, resolving by name if needed):
     * hero banner, monthly audience, subscriber count, bio, Top songs (+ full playlist browseId),
     * Albums, Singles & EPs, Videos, Featured on, Playlists, and Fans might also like.
     */
    suspend fun fetchFullArtistPage(browseId: String, nameFallback: String): ArtistPageData? = withContext(Dispatchers.IO) {
        var resolvedId = browseId.trim()
        if (!resolvedId.startsWith("UC") && nameFallback.isNotBlank()) {
            resolvedId = searchArtists(nameFallback.substringBefore(",").trim())
                .firstOrNull { it.browseId.startsWith("UC") }?.browseId.orEmpty()
        }
        if (!resolvedId.startsWith("UC")) return@withContext null

        val body = baseBody(webRemix).put("browseId", resolvedId)
        val json = post("/youtubei/v1/browse?prettyPrint=false", body, webRemix) ?: return@withContext null

        var artistName = nameFallback.trim()
        var bannerUrl = ""
        var monthly = ""
        var subs = ""
        var desc = ""

        collectByKey(json, "musicImmersiveHeaderRenderer") { hdr ->
            val t = joinRuns(hdr.optJSONObject("title")).trim()
            if (t.isNotBlank()) artistName = t
            if (bannerUrl.isBlank()) bannerUrl = upgradeThumb(readBestThumb(hdr), "")
            if (monthly.isBlank()) monthly = joinRuns(hdr.optJSONObject("monthlyListenerCount")).trim()
            if (desc.isBlank()) desc = joinRuns(hdr.optJSONObject("description")).trim()
            if (subs.isBlank()) {
                val sb = hdr.optJSONObject("subscriptionButton")?.optJSONObject("subscribeButtonRenderer")
                subs = joinRuns(sb?.optJSONObject("longSubscriberCountText")).trim()
                    .ifBlank { joinRuns(sb?.optJSONObject("subscriberCountText")).trim() }
            }
        }
        if (artistName.isBlank()) {
            collectByKey(json, "musicVisualHeaderRenderer") { hdr ->
                val t = joinRuns(hdr.optJSONObject("title")).trim()
                if (t.isNotBlank()) artistName = t
                if (bannerUrl.isBlank()) bannerUrl = upgradeThumb(readBestThumb(hdr), "")
            }
        }

        val topSongs = mutableListOf<Track>()
        var allSongsBrowseId = ""
        val albums = mutableListOf<HomeShelfItem>()
        val singles = mutableListOf<HomeShelfItem>()
        val videos = mutableListOf<HomeShelfItem>()
        val featuredOn = mutableListOf<HomeShelfItem>()
        val playlists = mutableListOf<HomeShelfItem>()
        val related = mutableListOf<ArtistItem>()

        val sections = json.optJSONObject("contents")
            ?.optJSONObject("singleColumnBrowseResultsRenderer")
            ?.optJSONArray("tabs")
            ?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")

        if (sections != null) {
            for (i in 0 until sections.length()) {
                val entry = sections.optJSONObject(i) ?: continue
                entry.optJSONObject("musicShelfRenderer")?.let { ms ->
                    val sTitle = joinRuns(ms.optJSONObject("title")).lowercase()
                    if (sTitle.contains("song") || sTitle.contains("popular") || (sTitle.isBlank() && topSongs.isEmpty())) {
                        if (allSongsBrowseId.isBlank()) {
                            allSongsBrowseId = ms.optJSONObject("bottomEndpoint")
                                ?.optJSONObject("browseEndpoint")
                                ?.optString("browseId").orEmpty()
                        }
                        val parsed = parseTracksFromSearch(ms, limit = 25)
                        parsed.forEach { tr -> if (topSongs.none { it.id == tr.id }) topSongs.add(tr) }
                    }
                }
                entry.optJSONObject("musicCarouselShelfRenderer")?.let { cs ->
                    val cTitle = joinRuns(
                        cs.optJSONObject("header")
                            ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                            ?.optJSONObject("title")
                    ).lowercase()
                    val rawItems = cs.optJSONArray("contents") ?: return@let
                    val parsedItems = parseShelfItems(rawItems)
                    when {
                        cTitle.contains("album") -> albums.addAll(parsedItems)
                        cTitle.contains("single") || cTitle.contains("ep") -> singles.addAll(parsedItems)
                        cTitle.contains("video") || cTitle.contains("live performance") -> videos.addAll(parsedItems)
                        cTitle.contains("featured") -> featuredOn.addAll(parsedItems)
                        cTitle.contains("playlist") -> playlists.addAll(parsedItems)
                        cTitle.contains("also like") || cTitle.contains("related") -> {
                            parsedItems.filter { it.kind == HomeItemKind.ARTIST }.forEach { ai ->
                                if (related.none { it.name.equals(ai.title, true) }) {
                                    related.add(ArtistItem(name = ai.title, avatarUrl = ai.coverUrl, browseId = ai.browseId))
                                }
                            }
                        }
                    }
                }
            }
        }

        if (topSongs.isEmpty()) {
            topSongs.addAll(parseTracksFromSearch(json, limit = 20))
        }

        ArtistPageData(
            browseId = resolvedId,
            name = artistName.ifBlank { nameFallback.ifBlank { "Artist" } },
            bannerUrl = bannerUrl,
            monthlyAudience = monthly,
            subscribers = subs,
            description = desc,
            topSongs = topSongs.distinctBy { it.id },
            allSongsBrowseId = allSongsBrowseId,
            albums = albums.distinctBy { it.id },
            singles = singles.distinctBy { it.id },
            videos = videos.distinctBy { it.id },
            featuredOn = featuredOn.distinctBy { it.id },
            playlists = playlists.distinctBy { it.id },
            relatedArtists = related.distinctBy { it.name.lowercase() }
        )
    }

    /** Fetches the logged-in user's personalized YouTube Music Home feed (legacy summary wrapper). */
    data class AuthenticatedHomeFeed(
        val quickPicks: List<Track> = emptyList(),
        val pickedForNow: List<Track> = emptyList(),
        val newReleases: List<Track> = emptyList(),
        val artists: List<ArtistItem> = emptyList()
    )

    suspend fun fetchAuthenticatedHome(): AuthenticatedHomeFeed? = withContext(Dispatchers.IO) {
        if (resolveEffectiveCookie().isBlank()) return@withContext null
        val shelves = fetchHomeShelves(maxPages = 3)
        if (shelves.isEmpty()) return@withContext null
        val allSongs = shelves.flatMap { it.items }.filter { it.kind == HomeItemKind.SONG }.map { it.toTrack() }.distinctBy { it.id }
        val artists = shelves.flatMap { it.items }.filter { it.kind == HomeItemKind.ARTIST }
            .map { ArtistItem(it.title, it.coverUrl, it.browseId) }.distinctBy { it.name.lowercase() }
        val newRel = shelves.firstOrNull { it.title.contains("new release", true) }?.items
            ?.filter { it.kind == HomeItemKind.SONG }
            ?.map { it.toTrack() }.orEmpty()
        if (allSongs.isEmpty() && newRel.isEmpty()) return@withContext null
        AuthenticatedHomeFeed(
            quickPicks = allSongs.take(16),
            pickedForNow = allSongs.drop(4).ifEmpty { allSongs }.take(16),
            newReleases = newRel.ifEmpty { allSongs.reversed() }.take(16),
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
                val rawBid = obj.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optNonNullString("browseId").orEmpty()
                    .ifBlank {
                        obj.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)
                            ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optNonNullString("browseId").orEmpty()
                    }
                    .ifBlank {
                        obj.optJSONObject("thumbnailOverlay")?.optJSONObject("musicItemThumbnailOverlayRenderer")
                            ?.optJSONObject("content")?.optJSONObject("musicPlayButtonRenderer")
                            ?.optJSONObject("playNavigationEndpoint")?.optJSONObject("watchEndpoint")?.optNonNullString("playlistId").orEmpty()
                    }
                val title = joinRuns(obj.optJSONObject("title")).trim()
                if (rawBid.isBlank() || title.isBlank()) return@collectByKey
                if (rawBid.startsWith("UC") || rawBid.startsWith("MPRE") || rawBid == "SE" || rawBid == "VLSE") return@collectByKey
                if (rawBid == "LM" || rawBid == "VLLM") return@collectByKey
                val bid = if (rawBid.startsWith("VL")) rawBid else "VL$rawBid"
                if (!seen.add(bid)) return@collectByKey
                val sub = normalizePlaylistSubtitle(joinRuns(obj.optJSONObject("subtitle")).trim())
                val cover = upgradeThumb(readAnyThumb(obj), "")
                out.add(com.axiotune.app.model.LocalPlaylist(id = bid, name = title, coverUrl = cover, subtitle = sub, isRemote = true))
            }
            collectByKey(json, "musicResponsiveListItemRenderer") { obj ->
                val rawBid = obj.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optNonNullString("browseId").orEmpty()
                    .ifBlank {
                        obj.optJSONArray("flexColumns")?.optJSONObject(0)
                            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                            ?.optJSONObject("text")?.optJSONArray("runs")?.optJSONObject(0)
                            ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optNonNullString("browseId").orEmpty()
                    }
                    .ifBlank {
                        obj.optJSONObject("overlay")?.optJSONObject("musicItemThumbnailOverlayRenderer")
                            ?.optJSONObject("content")?.optJSONObject("musicPlayButtonRenderer")
                            ?.optJSONObject("playNavigationEndpoint")?.optJSONObject("watchEndpoint")?.optNonNullString("playlistId").orEmpty()
                    }
                val flex = obj.optJSONArray("flexColumns") ?: return@collectByKey
                val title = readFlexRuns(flex, 0)?.trim().orEmpty()
                if (rawBid.isBlank() || title.isBlank()) return@collectByKey
                if (rawBid.startsWith("UC") || rawBid.startsWith("MPRE") || rawBid == "SE" || rawBid == "VLSE") return@collectByKey
                if (rawBid == "LM" || rawBid == "VLLM") return@collectByKey
                val bid = if (rawBid.startsWith("VL")) rawBid else "VL$rawBid"
                if (!seen.add(bid)) return@collectByKey
                val sub = normalizePlaylistSubtitle(readFlexRuns(flex, 1)?.trim().orEmpty())
                val cover = upgradeThumb(readAnyThumb(obj), "")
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
        val parsed = parseTracksFromSearch(json, limit = 200)
        if (parsed.isNotEmpty()) return@withContext parsed
        parsePlaylistVideoRenderers(json, limit = 200)
    }

    suspend fun fetchPlaylistTitle(playlistId: String): String = withContext(Dispatchers.IO) {
        if (playlistId.isBlank()) return@withContext ""
        val browseId = if (playlistId.startsWith("VL") || playlistId.startsWith("LM")) playlistId else "VL$playlistId"
        val body = baseBody(webRemix).put("browseId", browseId)
        val json = post("/youtubei/v1/browse?prettyPrint=false", body, webRemix) ?: return@withContext ""
        var title = ""
        for (key in listOf("musicResponsiveHeaderRenderer", "musicDetailHeaderRenderer", "musicImmersiveHeaderRenderer")) {
            collectByKey(json, key) { hdr ->
                if (title.isBlank()) title = joinRuns(hdr.optJSONObject("title")).trim()
            }
            if (title.isNotBlank()) break
        }
        title
    }

    /**
     * Enriches a remote playlist with its real cover poster and verified track count/subtitle.
     * Third element indicates the playlist browse response succeeded (so empty playlists are confirmed).
     */
    suspend fun fetchPlaylistMeta(playlistId: String): Triple<String, String, Boolean>? = withContext(Dispatchers.IO) {
        if (playlistId.isBlank()) return@withContext null
        val browseId = if (playlistId.startsWith("VL") || playlistId.startsWith("LM")) playlistId else "VL$playlistId"
        val body = baseBody(webRemix).put("browseId", browseId)
        val json = post("/youtubei/v1/browse?prettyPrint=false", body, webRemix) ?: return@withContext null
        var cover = ""
        var countText = ""
        fun inspectHeader(hdr: JSONObject) {
            if (cover.isBlank()) cover = upgradeThumb(readAnyThumb(hdr), "")
            if (countText.isBlank()) {
                val sec = joinRuns(hdr.optJSONObject("secondSubtitle")).trim()
                countText = extractPositiveCountSegment(sec)
                    .ifBlank { extractPositiveCountSegment(joinRuns(hdr.optJSONObject("subtitle")).trim()) }
            }
        }
        collectByKey(json, "musicResponsiveHeaderRenderer") { inspectHeader(it) }
        if (cover.isBlank() || countText.isBlank()) {
            collectByKey(json, "musicDetailHeaderRenderer") { inspectHeader(it) }
        }
        if (cover.isBlank() || countText.isBlank()) {
            collectByKey(json, "musicImmersiveHeaderRenderer") { inspectHeader(it) }
        }
        if (cover.isBlank() || countText.isBlank()) {
            collectByKey(json, "musicEditablePlaylistDetailHeaderRenderer") { ed ->
                ed.optJSONObject("header")?.optJSONObject("musicResponsiveHeaderRenderer")?.let(::inspectHeader)
                ed.optJSONObject("header")?.optJSONObject("musicDetailHeaderRenderer")?.let(::inspectHeader)
            }
        }
        val tracks = parseTracksFromSearch(json, limit = 200)
            .ifEmpty { parsePlaylistVideoRenderers(json, limit = 200) }
        if (cover.isBlank()) cover = tracks.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl.orEmpty()
        val finalSub = when {
            countText.isNotBlank() -> countText
            tracks.isNotEmpty() -> "${tracks.size} song${if (tracks.size == 1) "" else "s"}"
            else -> "0 songs"
        }
        Triple(cover, finalSub, true)
    }

    private fun extractPositiveCountSegment(raw: String): String {
        if (raw.isBlank()) return ""
        val positiveRe = Regex("\\b([1-9][\\d,]*)\\s*(song|track|video|episode)s?\\b", RegexOption.IGNORE_CASE)
        return raw.split("•")
            .map { it.trim() }
            .firstOrNull { positiveRe.containsMatchIn(it) }
            .orEmpty()
    }

    private fun normalizePlaylistSubtitle(raw: String): String {
        if (raw.isBlank()) return ""
        val pos = extractPositiveCountSegment(raw)
        if (pos.isNotBlank()) return pos
        val cleaned = raw.split("•").map { it.trim() }.filter {
            it.isNotBlank() && !Regex("^0\\s*(song|track|video|episode)s?$", RegexOption.IGNORE_CASE).matches(it)
        }
        return cleaned.joinToString(" • ")
    }

    private fun parsePlaylistVideoRenderers(json: JSONObject, limit: Int = 200): List<Track> {
        val out = mutableListOf<Track>()
        val seen = mutableSetOf<String>()
        collectByKey(json, "playlistVideoRenderer") { obj ->
            val vid = obj.optString("videoId").takeIf { it.isNotBlank() } ?: return@collectByKey
            if (!seen.add(vid)) return@collectByKey
            val title = joinRuns(obj.optJSONObject("title")).trim()
            if (title.isBlank()) return@collectByKey
            val artist = joinRuns(obj.optJSONObject("shortBylineText")).substringBefore("•").trim().ifBlank { "YouTube Music" }
            val thumb = upgradeThumb(readAnyThumb(obj), vid)
            val durMs = obj.optString("lengthSeconds").toLongOrNull()?.times(1000L) ?: 0L
            out.add(Track(id = vid, title = title, artist = artist, coverUrl = thumb, durationMs = durMs))
        }
        return out.take(limit)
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
            ?: obj.optJSONObject("thumbnail")
                ?.optJSONObject("musicThumbnailRenderer")
                ?.optJSONObject("thumbnail")
                ?.optJSONArray("thumbnails")
            ?: obj.optJSONObject("thumbnailRenderer")
                ?.optJSONObject("croppedSquareThumbnailRenderer")
                ?.optJSONObject("thumbnail")
                ?.optJSONArray("thumbnails")
            ?: obj.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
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

    suspend fun searchVideos(query: String): List<Track> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val body = baseBody(webRemix)
            .put("query", query.trim())
            .put("params", "EgWKAQIQAWoKEAMQBBAJEAoQBQ%3D%3D")
        val json = post("/youtubei/v1/search?prettyPrint=false", body, webRemix) ?: return@withContext emptyList()
        parseTracksFromSearch(json, limit = 24)
    }

    suspend fun searchAlbums(query: String): List<HomeShelfItem> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        searchCollections(query, params = "EgWKAQIYAWoKEAMQBBAJEAoQBQ%3D%3D", kind = HomeItemKind.ALBUM)
    }

    suspend fun searchPlaylists(query: String): List<HomeShelfItem> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        searchCollections(query, params = "EgWKAQIoAWoKEAMQBBAJEAoQBQ%3D%3D", kind = HomeItemKind.PLAYLIST)
    }

    private fun searchCollections(query: String, params: String, kind: HomeItemKind): List<HomeShelfItem> {
        val body = baseBody(webRemix)
            .put("query", query.trim())
            .put("params", params)
        val json = post("/youtubei/v1/search?prettyPrint=false", body, webRemix) ?: return emptyList()
        val out = mutableListOf<HomeShelfItem>()
        val seen = mutableSetOf<String>()
        collectByKey(json, "musicResponsiveListItemRenderer") { obj ->
            val rawBid = obj.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
                .ifBlank {
                    obj.optJSONArray("flexColumns")?.optJSONObject(0)
                        ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                        ?.optJSONObject("text")?.optJSONArray("runs")?.optJSONObject(0)
                        ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
                }
            if (rawBid.isBlank() || !seen.add(rawBid)) return@collectByKey
            val flex = obj.optJSONArray("flexColumns") ?: return@collectByKey
            val title = readFlexRuns(flex, 0)?.trim().orEmpty()
            if (title.isBlank()) return@collectByKey
            val subtitle = readFlexRuns(flex, 1)?.trim().orEmpty()
            val cover = upgradeThumb(readAnyThumb(obj), "")
            out.add(
                HomeShelfItem(
                    id = rawBid,
                    title = title,
                    subtitle = subtitle,
                    coverUrl = cover,
                    kind = kind,
                    browseId = rawBid,
                    playlistId = if (kind == HomeItemKind.PLAYLIST) rawBid else ""
                )
            )
        }
        return out.take(24)
    }

    data class PlaybackTrackingSession(
        val watchtimeBaseUrl: String,
        val cpn: String,
        val clientVersion: String
    )

    /**
     * Reports an authenticated user's genuine playback start to YouTube Music's own
     * `videostatsPlaybackUrl` so songs played in AxioTune appear in the user's
     * YouTube Music History / Listen again feed. No-op when signed out.
     */
    fun hasAuthCookie(): Boolean = resolveEffectiveCookie().isNotBlank()

    suspend fun reportPlaybackStarted(videoId: String): PlaybackTrackingSession? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null
        val cookie = resolveEffectiveCookie()
        if (cookie.isBlank()) return@withContext null
        val body = baseBody(webRemix)
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)
        val json = post("/youtubei/v1/player?prettyPrint=false", body, webRemix, cookieOverride = cookie)
            ?: return@withContext null
        val tracking = json.optJSONObject("playbackTracking") ?: return@withContext null
        val playbackBase = tracking.optJSONObject("videostatsPlaybackUrl")?.optString("baseUrl").orEmpty()
        if (!playbackBase.startsWith("https://")) return@withContext null
        val cpn = randomCpn()
        val sep = if (playbackBase.contains("?")) "&" else "?"
        val pingUrl = "${playbackBase}${sep}cpn=$cpn&c=WEB_REMIX&cver=${webRemix.version}&ver=2&hl=en&gl=IN&cmt=3&volume=100&muted=0"
        sendAuthenticatedTrackingPing(pingUrl, cookie)
        val watchtimeBase = tracking.optJSONObject("videostatsWatchtimeUrl")?.optString("baseUrl").orEmpty()
        if (watchtimeBase.startsWith("https://")) {
            PlaybackTrackingSession(watchtimeBase, cpn, webRemix.version)
        } else null
    }

    suspend fun reportPlaybackWatchtime(session: PlaybackTrackingSession, startSec: Int, endSec: Int) = withContext(Dispatchers.IO) {
        val cookie = resolveEffectiveCookie()
        if (cookie.isBlank() || endSec <= startSec) return@withContext
        val sep = if (session.watchtimeBaseUrl.contains("?")) "&" else "?"
        val pingUrl = "${session.watchtimeBaseUrl}${sep}cpn=${session.cpn}&c=WEB_REMIX&cver=${session.clientVersion}&ver=2&hl=en&gl=IN&st=$startSec&et=$endSec&cmt=$endSec&state=playing&volume=100&muted=0"
        sendAuthenticatedTrackingPing(pingUrl, cookie)
    }

    private fun isTrustedYouTubeTrackingUrl(url: String): Boolean {
        val uri = runCatching { android.net.Uri.parse(url) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase().orEmpty()
        return host == "youtube.com" ||
            host.endsWith(".youtube.com") ||
            host == "google.com" ||
            host.endsWith(".google.com") ||
            host.endsWith(".googlevideo.com") ||
            host.endsWith(".youtube-nocookie.com")
    }

    private fun sendAuthenticatedTrackingPing(url: String, cookie: String) {
        if (!isTrustedYouTubeTrackingUrl(url)) return
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", webRemix.userAgent)
                .header("Origin", webRemix.origin)
                .header("Referer", "${webRemix.origin}/")
                .header("Cookie", cookie)
                .header("X-Goog-AuthUser", "0")
            buildSapiSidHash(cookie, webRemix.origin)?.let { req.header("Authorization", it) }
            authPingHttp.newCall(req.build()).execute().use { _ -> }
        }
    }

    private fun randomCpn(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val rng = java.security.SecureRandom()
        return buildString(16) { repeat(16) { append(chars[rng.nextInt(chars.length)]) } }
    }

    // --- Authenticated YouTube Music write-back (likes, subscriptions, playlists) ---

    suspend fun setLikeStatus(videoId: String, liked: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (videoId.isBlank() || resolveEffectiveCookie().isBlank()) return@withContext false
        val path = if (liked) "/youtubei/v1/like/like?prettyPrint=false" else "/youtubei/v1/like/removelike?prettyPrint=false"
        val body = baseBody(webRemix).put("target", JSONObject().put("videoId", videoId))
        post(path, body, webRemix) != null
    }

    suspend fun setArtistSubscribed(channelId: String, subscribed: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!channelId.startsWith("UC") || resolveEffectiveCookie().isBlank()) return@withContext false
        val path = if (subscribed) "/youtubei/v1/subscription/subscribe?prettyPrint=false"
        else "/youtubei/v1/subscription/unsubscribe?prettyPrint=false"
        val body = baseBody(webRemix).put("channelIds", JSONArray().put(channelId))
        post(path, body, webRemix) != null
    }

    suspend fun createRemotePlaylist(title: String): String? = withContext(Dispatchers.IO) {
        val clean = title.trim()
        if (clean.isEmpty() || resolveEffectiveCookie().isBlank()) return@withContext null
        val body = baseBody(webRemix)
            .put("title", clean)
            .put("privacyStatus", "PRIVATE")
        val json = post("/youtubei/v1/playlist/create?prettyPrint=false", body, webRemix) ?: return@withContext null
        json.optString("playlistId").takeIf { it.isNotBlank() }?.let { id ->
            if (id.startsWith("VL")) id else "VL$id"
        }
    }

    suspend fun addVideoToRemotePlaylist(playlistId: String, videoId: String): Boolean = withContext(Dispatchers.IO) {
        if (playlistId.isBlank() || videoId.isBlank() || resolveEffectiveCookie().isBlank()) return@withContext false
        val rawId = playlistId.removePrefix("VL")
        val action = JSONObject().put("action", "ACTION_ADD_VIDEO").put("addedVideoId", videoId)
        val body = baseBody(webRemix)
            .put("playlistId", rawId)
            .put("actions", JSONArray().put(action))
        post("/youtubei/v1/browse/edit_playlist?prettyPrint=false", body, webRemix) != null
    }

    suspend fun renameRemotePlaylist(playlistId: String, newTitle: String): Boolean = withContext(Dispatchers.IO) {
        val clean = newTitle.trim()
        if (playlistId.isBlank() || clean.isEmpty() || resolveEffectiveCookie().isBlank()) return@withContext false
        val rawId = playlistId.removePrefix("VL")
        val action = JSONObject().put("action", "ACTION_SET_PLAYLIST_NAME").put("playlistName", clean)
        val body = baseBody(webRemix)
            .put("playlistId", rawId)
            .put("actions", JSONArray().put(action))
        post("/youtubei/v1/browse/edit_playlist?prettyPrint=false", body, webRemix) != null
    }

    suspend fun deleteRemotePlaylist(playlistId: String): Boolean = withContext(Dispatchers.IO) {
        if (playlistId.isBlank() || resolveEffectiveCookie().isBlank()) return@withContext false
        val rawId = playlistId.removePrefix("VL")
        val body = baseBody(webRemix).put("playlistId", rawId)
        post("/youtubei/v1/playlist/delete?prettyPrint=false", body, webRemix) != null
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

    @Volatile
    private var lastWorkingProfileKey: String = ""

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
        val baseProfiles = listOf(
            iosNew,
            visionOs,
            androidVrNew,
            androidMusic,
            androidVrLegacy,
            tvEmbedded,
            webRemix
        )
        // Try the last profile that succeeded on this network first to avoid burning 2-4s on failing ones
        val preferred = lastWorkingProfileKey
        val ordered = if (preferred.isNotBlank()) {
            baseProfiles.sortedByDescending { "${it.name}:${it.version}" == preferred }
        } else baseProfiles
        val profiles = ordered.filterNot { it.name + ":" + it.version in excludeClients }
        val failureNotes = mutableListOf<String>()

        for (profile in profiles) {
            val shortName = when {
                profile.name == "IOS" -> "IOS"
                profile.name == "VISIONOS" -> "VIS"
                profile.name == "ANDROID_VR" && profile.version == "1.62.27" -> "VR2"
                profile.name == "ANDROID_VR" -> "VR1"
                profile.name == "ANDROID_MUSIC" -> "AM"
                profile.name == "TVHTML5_SIMPLY_EMBEDDED_PLAYER" -> "TV"
                profile.name == "WEB_REMIX" -> "WEB"
                else -> profile.name.take(4)
            }
            val body = baseBody(profile, vd)
                .put("videoId", videoId)
                .put("contentCheckOk", true)
                .put("racyCheckOk", true)
            profile.extraBody(body)

            val (json, httpErr) = postWithDiag("/youtubei/v1/player?prettyPrint=false", body, profile, fastTimeout = true)
            if (json == null) {
                failureNotes.add("$shortName:${httpErr.ifBlank { "NET" }}")
                continue
            }
            val ps = json.optJSONObject("playabilityStatus")
            val status = ps?.optNonNullString("status").orEmpty()
            if (status.isNotBlank() && status != "OK") {
                val tag = when (status) {
                    "LOGIN_REQUIRED" -> "LR"
                    "UNPLAYABLE" -> "UP"
                    else -> status.take(6)
                }
                failureNotes.add("$shortName:$tag")
                continue
            }
            val streaming = json.optJSONObject("streamingData")
            if (streaming == null) {
                failureNotes.add("$shortName:noSD")
                continue
            }
            val adaptive = streaming.optJSONArray("adaptiveFormats")
            val progressive = streaming.optJSONArray("formats")
            val best = pickBestAudioFormat(adaptive, quality)
                ?: pickBestAudioFormat(progressive, quality, allowMuxed = true)
            if (best == null) {
                failureNotes.add("$shortName:cipher")
                continue
            }
            val url = best.optNonNullString("url")
            if (!url.startsWith("https://")) {
                failureNotes.add("$shortName:noURL")
                continue
            }
            val mime = best.optNonNullString("mimeType", "audio/mp4").substringBefore(";").trim()
            val bitrate = (best.optInt("averageBitrate", 0).takeIf { it > 0 } ?: best.optInt("bitrate", 128000)) / 1000
            lastWorkingProfileKey = "${profile.name}:${profile.version}"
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
        val summary = if (failureNotes.isNotEmpty()) failureNotes.joinToString(" ") else "No playable audio URL returned"
        StreamLookup(result = null, reason = summary)
    }

    /**
     * Verifies a Google/YouTube Music session cookie and fetches the user's real display name,
     * handle/email, and avatar URL from InnerTube account_menu.
     */
    suspend fun fetchAccountInfo(cookieOverride: String = ""): AccountProfile? = withContext(Dispatchers.IO) {
        val cookie = resolveEffectiveCookie(cookieOverride)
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
            val mime = f.optNonNullString("mimeType")
            val url = f.optNonNullString("url")
            if (url.isBlank()) continue
            if (mime.startsWith("audio/") || (allowMuxed && mime.startsWith("video/mp4"))) {
                candidates.add(f)
            }
        }
        if (candidates.isEmpty()) return null
        fun effectiveBitrate(f: JSONObject): Int {
            val avg = f.optInt("averageBitrate", 0)
            return if (avg > 0) avg else f.optInt("bitrate", 0)
        }
        val underCap = candidates.filter { effectiveBitrate(it) <= quality.maxBitrateBps }
        val pool = if (underCap.isNotEmpty()) underCap else candidates
        // Prefer Opus (WebM, e.g. itag 251 ~129-160 kbps) when its bitrate is close to or above AAC-LC
        // (itag 140 ~130 kbps) for cleaner highs & stereo separation; still pick genuinely higher-bitrate
        // AAC (e.g. 256 kbps Premium streams) whenever available.
        val bestOpus = pool.filter {
            val m = it.optNonNullString("mimeType").lowercase()
            m.contains("opus") || m.contains("webm")
        }.maxByOrNull(::effectiveBitrate)
        val bestOverall = pool.maxByOrNull(::effectiveBitrate) ?: return null
        if (bestOpus != null) {
            val opusBr = effectiveBitrate(bestOpus)
            val overallBr = effectiveBitrate(bestOverall)
            if (opusBr >= (overallBr * 0.80f).toInt()) return bestOpus
        }
        return bestOverall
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
    ): JSONObject? = postWithDiag(path, body, profile, cookieOverride, fastTimeout, recordError).first

    private fun postWithDiag(
        path: String,
        body: JSONObject,
        profile: ClientProfile,
        cookieOverride: String = "",
        fastTimeout: Boolean = false,
        recordError: Boolean = false
    ): Pair<JSONObject?, String> {
        var diagCode = ""
        val parsed = runCatching {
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
                    diagCode = "${res.code}"
                    if (recordError) lastPlaylistError = "HTTP ${res.code} from YouTube Music"
                    return@runCatching null
                }
                val raw = res.body?.string() ?: run {
                    diagCode = "EMPTY"
                    return@runCatching null
                }
                JSONObject(raw)
            }
        }.onFailure { e ->
            if (e is kotlinx.coroutines.CancellationException) throw e
            diagCode = when (e) {
                is java.net.SocketTimeoutException, is java.io.InterruptedIOException -> "TMO"
                else -> "NET"
            }
        }.getOrElse { e ->
            if (recordError) lastPlaylistError = e.message?.take(48) ?: "Network error"
            null
        }
        return parsed to diagCode
    }

    private fun buildSapiSidHash(cookie: String, origin: String): String? {
        val sapisid = cookie.split(";")
            .map { it.trim() }
            .mapNotNull { part ->
                when {
                    part.startsWith("SAPISID=") -> part.substringAfter("=")
                    part.startsWith("__Secure-3PAPISID=") -> part.substringAfter("=")
                    part.startsWith("__Secure-1PAPISID=") -> part.substringAfter("=")
                    else -> null
                }?.trim()?.takeIf { it.isNotBlank() }
            }
            .firstOrNull()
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
            val rowBrowseId = obj.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optNonNullString("browseId").orEmpty()
            val directVid = obj.optJSONObject("playlistItemData")?.optNonNullString("videoId")?.takeIf { it.isNotBlank() }
                ?: obj.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")?.optNonNullString("videoId")?.takeIf { it.isNotBlank() }
            if (directVid == null && rowBrowseId.isNotBlank()) return@collectByKey
            val vid = directVid
                ?: obj.optJSONObject("overlay")?.optJSONObject("musicItemThumbnailOverlayRenderer")
                    ?.optJSONObject("content")?.optJSONObject("musicPlayButtonRenderer")
                    ?.optJSONObject("playNavigationEndpoint")?.optJSONObject("watchEndpoint")?.optNonNullString("videoId")?.takeIf { it.isNotBlank() }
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
            val vid = obj.optNonNullString("videoId")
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

    private fun readAnyThumb(obj: JSONObject): String {
        val candidates = listOf(
            obj.optJSONObject("thumbnail")?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails"),
            obj.optJSONObject("thumbnailRenderer")?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails"),
            obj.optJSONObject("thumbnail")?.optJSONObject("croppedSquareThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails"),
            obj.optJSONObject("thumbnailRenderer")?.optJSONObject("croppedSquareThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails"),
            obj.optJSONObject("thumbnail")?.optJSONObject("musicAnimatedThumbnailRenderer")?.optJSONObject("backupRenderer")?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails"),
            obj.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        )
        for (arr in candidates) {
            if (arr != null && arr.length() > 0) {
                val url = arr.optJSONObject(arr.length() - 1)?.optString("url").orEmpty()
                if (url.isNotBlank()) return url
            }
        }
        return ""
    }

    private fun readBestThumb(obj: JSONObject): String = readAnyThumb(obj)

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
