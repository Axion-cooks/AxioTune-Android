package com.axiotune.app.data

import com.axiotune.app.BuildConfig
import com.axiotune.app.model.ArtistItem
import com.axiotune.app.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class WebHomeResponse(
    val quickPicks: List<Track>,
    val pickedForNow: List<Track>,
    val trending: List<Track>,
    val newReleases: List<Track>,
    val artists: List<ArtistItem>,
    val shelves: List<Pair<String, List<Track>>>
)

/**
 * Direct client for AxioTune Web's FastAPI backend (https://axiotune.onrender.com):
 * - /api/home (smart hybrid Quick Picks, Taste Picks, YTMusic Home feed)
 * - /api/trending
 * - /api/recommendations (rich ytmusic_direct radio)
 * - /api/stream (last-resort audio stream fallback)
 */
class AxioTuneWebClient {
    companion object {
        private const val BASE = "https://axiotune.onrender.com"
        private val UA: String = "AxioTuneAndroid/${BuildConfig.VERSION_NAME}"
    }

    private val http = NetworkClient.shared.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    // Fail-fast client for background radio/recommendations so Render cold-starts never stall UX
    private val fastHttp = NetworkClient.shared.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun fetchHome(
        seedVideoIds: List<String>,
        historyIds: List<String>,
        tasteArtists: List<String> = emptyList(),
        refresh: Boolean = false
    ): WebHomeResponse? = withContext(Dispatchers.IO) {
        runCatching {
            val s = enc(seedVideoIds.take(6).joinToString(","))
            val h = enc(historyIds.take(15).joinToString(","))
            val ta = enc(tasteArtists.take(6).joinToString(","))
            val url = "$BASE/api/home?seeds=$s&history=$h&taste_artists=$ta&refresh=$refresh"
            val req = Request.Builder().url(url).header("User-Agent", UA).build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching null
                val json = JSONObject(res.body?.string() ?: return@runCatching null)
                val feed = json.optJSONArray("feed") ?: return@runCatching null

                val quick = mutableListOf<Track>()
                val picked = mutableListOf<Track>()
                val trending = mutableListOf<Track>()
                val releases = mutableListOf<Track>()
                val artists = mutableListOf<ArtistItem>()
                val shelves = mutableListOf<Pair<String, List<Track>>>()

                for (i in 0 until feed.length()) {
                    val sec = feed.optJSONObject(i) ?: continue
                    val title = sec.optNonNullString("title").trim()
                    val contents = sec.optJSONArray("contents") ?: continue
                    val sectionTracks = mutableListOf<Track>()
                    for (j in 0 until contents.length()) {
                        val item = contents.optJSONObject(j) ?: continue
                        val type = item.optNonNullString("type", "song")
                        val vid = item.optNonNullString("videoId").trim()
                        val itemTitle = item.optNonNullString("title").trim()
                        val artist = item.optNonNullString("artist").trim()
                        val cover = upgradeThumb(item.optNonNullString("cover"))
                        if (type == "artist" && itemTitle.isNotBlank()) {
                            artists.add(ArtistItem(itemTitle, cover, item.optNonNullString("browseId")))
                            continue
                        }
                        if (vid.isNotBlank() && itemTitle.isNotBlank()) {
                            sectionTracks.add(
                                Track(
                                    id = vid,
                                    title = itemTitle,
                                    artist = artist.ifBlank { "Unknown" },
                                    coverUrl = cover
                                )
                            )
                        }
                    }
                    if (sectionTracks.isEmpty()) continue
                    shelves.add(title to sectionTracks)
                    val tl = title.lowercase()
                    when {
                        "quick pick" in tl -> quick.addAll(sectionTracks)
                        "picked" in tl || "taste" in tl || "for you" in tl -> picked.addAll(sectionTracks)
                        "trend" in tl || "chart" in tl || "hit" in tl -> trending.addAll(sectionTracks)
                        "new" in tl || "release" in tl -> releases.addAll(sectionTracks)
                        else -> {
                            if (picked.size < 24) picked.addAll(sectionTracks)
                            else releases.addAll(sectionTracks)
                        }
                    }
                }
                WebHomeResponse(
                    quickPicks = quick.distinctBy { it.id },
                    pickedForNow = picked.distinctBy { it.id },
                    trending = trending.distinctBy { it.id },
                    newReleases = releases.distinctBy { it.id },
                    artists = artists.distinctBy { it.name.lowercase() },
                    shelves = shelves
                )
            }
        }.getOrNull()
    }

    suspend fun fetchTrending(): List<Track> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("$BASE/api/trending").header("User-Agent", UA).build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching emptyList()
                val text = res.body?.string() ?: return@runCatching emptyList()
                val arr = if (text.trimStart().startsWith("[")) JSONArray(text)
                else JSONObject(text).optJSONArray("tracks") ?: JSONObject(text).optJSONArray("results") ?: return@runCatching emptyList()
                parseTrackArray(arr)
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchRecommendations(videoId: String, title: String, artist: String): List<Track> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$BASE/api/recommendations?videoId=${enc(videoId)}&title=${enc(title)}&artist=${enc(artist)}"
            val req = Request.Builder().url(url).header("User-Agent", UA).build()
            fastHttp.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching emptyList()
                val text = res.body?.string() ?: return@runCatching emptyList()
                val arr = if (text.trimStart().startsWith("[")) JSONArray(text)
                else JSONObject(text).optJSONArray("tracks") ?: JSONObject(text).optJSONArray("recommendations") ?: return@runCatching emptyList()
                parseTrackArray(arr)
            }
        }.getOrDefault(emptyList())
    }

    suspend fun searchSongs(query: String): List<Track> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$BASE/api/search_category?q=${enc(query)}&type=songs"
            val req = Request.Builder().url(url).header("User-Agent", UA).build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching emptyList()
                val arr = JSONObject(res.body?.string() ?: return@runCatching emptyList()).optJSONArray("results") ?: return@runCatching emptyList()
                parseTrackArray(arr)
            }
        }.getOrDefault(emptyList())
    }

    suspend fun searchArtists(query: String): List<ArtistItem> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$BASE/api/search_category?q=${enc(query)}&type=artists"
            val req = Request.Builder().url(url).header("User-Agent", UA).build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching emptyList()
                val arr = JSONObject(res.body?.string() ?: return@runCatching emptyList()).optJSONArray("results") ?: return@runCatching emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val name = o.optString("title").trim()
                        if (name.isNotBlank()) {
                            add(ArtistItem(name = name, avatarUrl = upgradeThumb(o.optString("cover")), browseId = o.optString("browseId")))
                        }
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private val livePosterCache = object : LinkedHashMap<String, Pair<Long, String>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, String>>?): Boolean = size > 200
    }

    private fun posterKey(title: String, artist: String): String =
        "${cleanPosterTitle(title).lowercase()}||${artist.substringBefore(",").trim().lowercase()}"

    private fun cleanPosterTitle(raw: String): String = raw
        .replace(Regex("""[\(\[][^)\]]*(from|official|video|audio|lyrics|lyric|visualizer|hd|4k|feat\.?|ft\.?|explicit|remaster)[^)\]]*[\)\]]""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""\s*[-–|]\s*Topic\b""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    fun peekLivePosterUrl(title: String, artist: String): String? {
        if (title.isBlank()) return null
        val key = posterKey(title, artist)
        val entry = synchronized(livePosterCache) { livePosterCache[key] } ?: return null
        val ttlMs = if (entry.second.isNotBlank()) 6 * 60 * 60_000L else 15 * 60_000L
        return if (System.currentTimeMillis() - entry.first < ttlMs) entry.second else null
    }

    suspend fun fetchLivePosterUrl(title: String, artist: String): String = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext ""
        peekLivePosterUrl(title, artist)?.let { return@withContext it }

        val cleanTitle = cleanPosterTitle(title).ifBlank { title }
        val primaryArtist = artist.substringBefore(",").substringBefore("&").substringBefore(" feat.").trim()
        val key = posterKey(title, artist)

        fun queryPoster(t: String, a: String): String = runCatching {
            val url = "$BASE/api/live-poster?title=${enc(t)}&artist=${enc(a)}"
            val req = Request.Builder().url(url).header("User-Agent", UA).build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching ""
                val json = JSONObject(res.body?.string() ?: return@runCatching "")
                val found = run {
                    if (!json.optBoolean("found", false)) return@runCatching ""
                    json.optNonNullString("mp4_url").trim()
                }
                found
            }
        }.getOrDefault("")

        var found = queryPoster(cleanTitle, primaryArtist)
        if (found.isBlank() && (cleanTitle != title || primaryArtist != artist.trim())) {
            found = queryPoster(title, artist.substringBefore(",").trim())
        }
        synchronized(livePosterCache) {
            livePosterCache[key] = System.currentTimeMillis() to found
        }
        found
    }

    suspend fun fetchArtistTopTracks(artistName: String): Pair<String, List<Track>> = withContext(Dispatchers.IO) {
        val clean = artistName.substringBefore(",").trim()
        if (clean.isBlank()) return@withContext ("" to emptyList())
        runCatching {
            val url = "$BASE/api/artist?id=${enc(clean)}"
            val req = Request.Builder().url(url).header("User-Agent", UA).build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching (clean to emptyList())
                val root = JSONObject(res.body?.string() ?: return@runCatching (clean to emptyList()))
                val artistObj = root.optJSONObject("artist") ?: return@runCatching (clean to emptyList())
                val name = artistObj.optString("name").ifBlank { clean }
                val songsObj = artistObj.optJSONObject("songs")
                val results = songsObj?.optJSONArray("results") ?: JSONArray()
                val tracks = mutableListOf<Track>()
                for (i in 0 until results.length()) {
                    val o = results.optJSONObject(i) ?: continue
                    val vid = o.optString("videoId").trim()
                    val t = o.optString("title").trim()
                    if (vid.isBlank() || t.isBlank()) continue
                    val thumbs = o.optJSONArray("thumbnails")
                    val rawThumb = if (thumbs != null && thumbs.length() > 0) {
                        thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
                    } else ""
                    val arts = o.optJSONArray("artists")
                    val artName = buildList {
                        if (arts != null) {
                            for (k in 0 until arts.length()) {
                                arts.optJSONObject(k)?.optString("name")?.takeIf { it.isNotBlank() }?.let(::add)
                            }
                        }
                    }.joinToString(", ").ifBlank { name }
                    tracks.add(Track(id = vid, title = t, artist = artName, coverUrl = upgradeThumb(rawThumb)))
                }
                name to tracks.distinctBy { it.id }
            }
        }.getOrDefault(clean to emptyList())
    }

    suspend fun fetchAlbumForTrack(title: String, artist: String): Pair<String, List<Track>> = withContext(Dispatchers.IO) {
        val q = "$title ${artist.substringBefore(",").trim()}".trim()
        if (q.isBlank()) return@withContext ("" to emptyList())
        runCatching {
            val searchUrl = "$BASE/api/search_category?q=${enc(q)}&type=albums"
            val req = Request.Builder().url(searchUrl).header("User-Agent", UA).build()
            var browseId = ""
            var albumTitle = ""
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching ("" to emptyList())
                val arr = JSONObject(res.body?.string() ?: return@runCatching ("" to emptyList())).optJSONArray("results") ?: return@runCatching ("" to emptyList())
                val first = arr.optJSONObject(0) ?: return@runCatching ("" to emptyList())
                browseId = first.optString("browseId").ifBlank { first.optString("id") }.trim()
                albumTitle = first.optString("title").trim()
            }
            if (browseId.isBlank()) return@runCatching (albumTitle to emptyList())
            val albUrl = "$BASE/api/album?id=${enc(browseId)}"
            val albReq = Request.Builder().url(albUrl).header("User-Agent", UA).build()
            http.newCall(albReq).execute().use { res ->
                if (!res.isSuccessful) return@runCatching (albumTitle to emptyList())
                val albumObj = JSONObject(res.body?.string() ?: return@runCatching (albumTitle to emptyList())).optJSONObject("album")
                    ?: return@runCatching (albumTitle to emptyList())
                val resolvedTitle = albumObj.optString("title").ifBlank { albumTitle }
                val albThumbs = albumObj.optJSONArray("thumbnails")
                val fallbackCover = if (albThumbs != null && albThumbs.length() > 0) {
                    upgradeThumb(albThumbs.optJSONObject(albThumbs.length() - 1)?.optString("url").orEmpty())
                } else ""
                val tracksArr = albumObj.optJSONArray("tracks") ?: JSONArray()
                val tracks = mutableListOf<Track>()
                for (i in 0 until tracksArr.length()) {
                    val o = tracksArr.optJSONObject(i) ?: continue
                    val vid = o.optString("videoId").trim()
                    val t = o.optString("title").trim()
                    if (vid.isBlank() || t.isBlank()) continue
                    val arts = o.optJSONArray("artists")
                    val artName = buildList {
                        if (arts != null) {
                            for (k in 0 until arts.length()) {
                                arts.optJSONObject(k)?.optString("name")?.takeIf { it.isNotBlank() }?.let(::add)
                            }
                        }
                    }.joinToString(", ").ifBlank { artist }
                    tracks.add(Track(id = vid, title = t, artist = artName, coverUrl = fallbackCover))
                }
                resolvedTitle to tracks.distinctBy { it.id }
            }
        }.getOrDefault("" to emptyList())
    }

    private fun parseTrackArray(arr: JSONArray): List<Track> {
        val out = mutableListOf<Track>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val vid = o.optNonNullString("videoId").ifBlank { o.optNonNullString("id") }.trim()
            val title = o.optNonNullString("title").trim()
            if (vid.isBlank() || title.isBlank()) continue
            val artist = o.optNonNullString("artist").ifBlank { o.optNonNullString("artists") }.trim().ifBlank { "Unknown" }
            val cover = upgradeThumb(
                o.optNonNullString("cover").ifBlank { o.optNonNullString("thumbnail") }.ifBlank { o.optNonNullString("thumb") }
            )
            out.add(Track(id = vid, title = title, artist = artist, coverUrl = cover))
        }
        return out.distinctBy { it.id }
    }

    private fun upgradeThumb(raw: String): String {
        val clean = raw.trim()
        if (clean.isBlank() || clean == "null") return ""
        val withScheme = when {
            clean.startsWith("//") -> "https:$clean"
            clean.startsWith("/") -> "$BASE$clean"
            else -> clean
        }
        return withScheme
            .replace(Regex("""=w\d+-h\d+[^&"]*"""), "=w1200-h1200-l90-rj")
            .replace(Regex("""=s\d+[^&"]*"""), "=s1200")
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
