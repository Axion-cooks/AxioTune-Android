package com.axiotune.app.data

import com.axiotune.app.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger

enum class ImportPlatform(val label: String) {
    YOUTUBE("YouTube Music"),
    SPOTIFY("Spotify"),
    APPLE_MUSIC("Apple Music"),
    SOUNDCLOUD("SoundCloud"),
    UNKNOWN("Playlist")
}

data class ExternalTrackRef(
    val title: String,
    val artist: String
)

data class ExtractedPlaylist(
    val platform: ImportPlatform,
    val title: String,
    val coverUrl: String,
    val tracks: List<ExternalTrackRef>
)

/**
 * On-device public playlist & CSV library importer for Spotify, Apple Music, and SoundCloud.
 * Uses only public embed/page metadata and matches songs locally via InnerTube search.
 */
object PlaylistImporter {
    private const val MAX_TRACKS = 100
    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val httpClient by lazy {
        NetworkClient.shared.newBuilder()
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun detectPlatform(rawUrl: String): ImportPlatform {
        val low = rawUrl.trim().lowercase()
        return when {
            "youtube.com" in low || "youtu.be" in low || "music.youtube.com" in low -> ImportPlatform.YOUTUBE
            "spotify.com" in low || "spotify.link" in low || "spoti.fi" in low || low.startsWith("spotify:") -> ImportPlatform.SPOTIFY
            "music.apple.com" in low -> ImportPlatform.APPLE_MUSIC
            "soundcloud.com" in low -> ImportPlatform.SOUNDCLOUD
            else -> ImportPlatform.UNKNOWN
        }
    }

    suspend fun extractExternalPlaylist(rawUrl: String): ExtractedPlaylist? = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        when (detectPlatform(trimmed)) {
            ImportPlatform.SPOTIFY -> extractSpotify(trimmed)
            ImportPlatform.APPLE_MUSIC -> extractAppleMusic(trimmed)
            ImportPlatform.SOUNDCLOUD -> extractSoundCloud(trimmed)
            else -> null
        }
    }

    fun parseCsvOrTextList(rawText: String, fallbackTitle: String): ExtractedPlaylist {
        val lines = rawText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toList()
        if (lines.isEmpty()) {
            return ExtractedPlaylist(ImportPlatform.UNKNOWN, fallbackTitle, "", emptyList())
        }
        val tracks = mutableListOf<ExternalTrackRef>()
        val firstCols = parseCsvLine(lines.first()).map { it.lowercase().trim() }
        val titleIdx = firstCols.indexOfFirst { it in setOf("track name", "title", "name", "song", "track") }
        val artistIdx = firstCols.indexOfFirst { it in setOf("artist name(s)", "artist names", "artist", "artists", "artist name", "performer") }

        if (titleIdx >= 0 && lines.size > 1) {
            for (line in lines.drop(1)) {
                if (tracks.size >= MAX_TRACKS) break
                val cols = parseCsvLine(line)
                val title = cols.getOrNull(titleIdx)?.trim().orEmpty()
                if (title.isBlank()) continue
                val artist = if (artistIdx >= 0) cols.getOrNull(artistIdx)?.replace(";", ", ")?.trim().orEmpty() else ""
                tracks.add(ExternalTrackRef(title = title, artist = artist.ifBlank { "Unknown Artist" }))
            }
        } else {
            for (line in lines) {
                if (tracks.size >= MAX_TRACKS) break
                val cleaned = line.removePrefix("- ").removePrefix("* ").trim()
                val sep = when {
                    " — " in cleaned -> " — "
                    " – " in cleaned -> " – "
                    " - " in cleaned -> " - "
                    else -> null
                }
                if (sep != null) {
                    val left = cleaned.substringBefore(sep).trim()
                    val right = cleaned.substringAfter(sep).trim()
                    if (left.isNotBlank()) tracks.add(ExternalTrackRef(left, right.ifBlank { "Unknown Artist" }))
                } else if (cleaned.length >= 2) {
                    tracks.add(ExternalTrackRef(cleaned, ""))
                }
            }
        }
        return ExtractedPlaylist(ImportPlatform.UNKNOWN, fallbackTitle, "", tracks)
    }

    suspend fun matchTracksToYouTube(
        refs: List<ExternalTrackRef>,
        innerTube: InnerTubeClient,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): List<Track> = coroutineScope {
        val limited = refs.take(MAX_TRACKS)
        val total = limited.size
        if (total == 0) return@coroutineScope emptyList()
        val semaphore = Semaphore(4)
        val doneCount = AtomicInteger(0)
        val results = limited.map { ref ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val q = if (ref.artist.isNotBlank() && !ref.artist.equals("Unknown Artist", true)) {
                        "${ref.title} ${ref.artist}"
                    } else ref.title
                    val candidates = runCatching { innerTube.searchSongs(q) }.getOrDefault(emptyList())
                    val best = pickBestMatch(ref, candidates)
                    val cur = doneCount.incrementAndGet()
                    if (cur == total || cur % 3 == 0) onProgress(cur, total)
                    best
                }
            }
        }.awaitAll()
        results.filterNotNull().distinctBy { it.id }
    }

    private fun pickBestMatch(ref: ExternalTrackRef, candidates: List<Track>): Track? {
        if (candidates.isEmpty()) return null
        val targetTitle = norm(ref.title)
        val targetArtists = tokenize(ref.artist)
        return candidates.maxByOrNull { c ->
            val ct = norm(c.title)
            val ca = tokenize(c.artist)
            var score = 0
            if (ct == targetTitle) score += 60
            else if (ct.contains(targetTitle) || targetTitle.contains(ct)) score += 35
            else {
                val overlap = tokenize(ref.title).intersect(tokenize(c.title)).size
                score += overlap * 10
            }
            if (targetArtists.isNotEmpty()) {
                val artistOverlap = targetArtists.intersect(ca).size
                score += artistOverlap * 20
            }
            if (c.title.contains("remix", true) && !ref.title.contains("remix", true)) score -= 18
            if (c.title.contains("slowed", true) && !ref.title.contains("slowed", true)) score -= 20
            if (c.title.contains("live", true) && !ref.title.contains("live", true)) score -= 12
            score
        } ?: candidates.first()
    }

    private fun extractSpotify(rawUrl: String): ExtractedPlaylist? {
        val url = if ("spotify.link" in rawUrl.lowercase() || "spoti.fi" in rawUrl.lowercase()) {
            resolveFinalUrl(rawUrl)
        } else rawUrl
        val m = Regex("""spotify\.com/(?:intl-[a-z]{2}/)?(playlist|album)/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
            .find(url)
            ?: Regex("""spotify:(playlist|album):([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE).find(url)
            ?: return null
        val kind = m.groupValues[1].lowercase()
        val id = m.groupValues[2]
        val html = fetchText("https://open.spotify.com/embed/$kind/$id") ?: return null
        val nextMatch = Regex("""<script[^>]*id="__NEXT_DATA__"[^>]*>(.*?)</script>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(html) ?: return null
        return runCatching {
            val entity = JSONObject(nextMatch.groupValues[1])
                .optJSONObject("props")
                ?.optJSONObject("pageProps")
                ?.optJSONObject("state")
                ?.optJSONObject("data")
                ?.optJSONObject("entity")
                ?: return@runCatching null
            val title = entity.optString("name").ifBlank { entity.optString("title") }
                .ifBlank { "Spotify Playlist" }
            val cover = entity.optJSONObject("visualIdentity")
                ?.optJSONArray("image")?.optJSONObject(0)?.optString("url").orEmpty()
                .ifBlank { entity.optString("coverArt") }
                .ifBlank { extractMetaImage(html) }
            val rawList = entity.optJSONArray("trackList") ?: JSONArray()
            val tracks = buildList {
                for (i in 0 until minOf(rawList.length(), MAX_TRACKS)) {
                    val item = rawList.optJSONObject(i) ?: continue
                    val t = item.optString("title").trim()
                    val a = item.optString("subtitle").replace('\u00A0', ' ').trim()
                    if (t.isNotBlank() && t != "null") add(ExternalTrackRef(t, a.ifBlank { "Unknown Artist" }))
                }
            }
            if (tracks.isEmpty()) null else ExtractedPlaylist(ImportPlatform.SPOTIFY, title, cover, tracks)
        }.getOrNull()
    }

    private fun extractAppleMusic(rawUrl: String): ExtractedPlaylist? {
        val html = fetchText(rawUrl) ?: return null
        val cover = extractMetaImage(html)
        val fromJsonLd = extractJsonLd(html, ImportPlatform.APPLE_MUSIC, "Apple Music Playlist", cover)
        if (fromJsonLd != null && fromJsonLd.tracks.isNotEmpty()) return fromJsonLd
        return null
    }

    private fun extractSoundCloud(rawUrl: String): ExtractedPlaylist? {
        val url = if ("on.soundcloud.com" in rawUrl.lowercase()) resolveFinalUrl(rawUrl) else rawUrl
        val html = fetchText(url) ?: return null
        val cover = extractMetaImage(html)
        val hydMatch = Regex("""window\.__sc_hydration\s*=\s*(\[.*?\]);\s*</script>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(html)
        if (hydMatch != null) {
            val parsed = runCatching {
                val arr = JSONArray(hydMatch.groupValues[1])
                for (i in 0 until arr.length()) {
                    val blk = arr.optJSONObject(i) ?: continue
                    if (blk.optString("hydratable") == "playlist") {
                        val pdata = blk.optJSONObject("data") ?: continue
                        val title = pdata.optString("title").ifBlank { "SoundCloud Set" }
                        val art = pdata.optString("artwork_url").replace("-large.", "-t500x500.").ifBlank { cover }
                        val rawTracks = pdata.optJSONArray("tracks") ?: JSONArray()
                        val tracks = buildList {
                            for (j in 0 until minOf(rawTracks.length(), MAX_TRACKS)) {
                                val tr = rawTracks.optJSONObject(j) ?: continue
                                val t = tr.optString("title").trim()
                                val a = tr.optJSONObject("user")?.optString("username")?.trim().orEmpty()
                                if (t.isNotBlank() && t != "null") add(ExternalTrackRef(t, a.ifBlank { "SoundCloud Artist" }))
                            }
                        }
                        if (tracks.isNotEmpty()) {
                            return@runCatching ExtractedPlaylist(ImportPlatform.SOUNDCLOUD, title, art, tracks)
                        }
                    }
                }
                null
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return extractJsonLd(html, ImportPlatform.SOUNDCLOUD, "SoundCloud Set", cover)
    }

    private fun extractJsonLd(
        html: String,
        platform: ImportPlatform,
        fallbackTitle: String,
        fallbackCover: String
    ): ExtractedPlaylist? {
        val pattern = Regex("""<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        var plTitle = fallbackTitle
        val tracks = mutableListOf<ExternalTrackRef>()
        for (m in pattern.findAll(html)) {
            val raw = m.groupValues[1].trim()
            val nodes = runCatching {
                if (raw.startsWith("[")) JSONArray(raw) else JSONArray().put(JSONObject(raw))
            }.getOrNull() ?: continue
            for (i in 0 until nodes.length()) {
                val node = nodes.optJSONObject(i) ?: continue
                val n = node.optString("name").trim()
                if (n.isNotBlank() && n != "null" && plTitle == fallbackTitle) plTitle = unescapeHtml(n)
                val rawItems = node.optJSONArray("track")
                    ?: node.optJSONArray("tracks")
                    ?: node.optJSONArray("itemListElement")
                    ?: node.optJSONObject("track")?.optJSONArray("itemListElement")
                    ?: continue
                for (j in 0 until minOf(rawItems.length(), MAX_TRACKS)) {
                    val entry = rawItems.optJSONObject(j) ?: continue
                    val item = entry.optJSONObject("item") ?: entry
                    val title = unescapeHtml(item.optString("name").trim())
                    if (title.isBlank() || title == "null") continue
                    val artist = when (val ba = item.opt("byArtist") ?: item.opt("author")) {
                        is JSONObject -> ba.optString("name")
                        is JSONArray -> ba.optJSONObject(0)?.optString("name").orEmpty()
                        is String -> ba
                        else -> ""
                    }.let(::unescapeHtml).trim()
                    tracks.add(ExternalTrackRef(title, artist.ifBlank { "Unknown Artist" }))
                }
                if (tracks.isNotEmpty()) return ExtractedPlaylist(platform, plTitle, fallbackCover, tracks)
            }
        }
        return null
    }

    private fun extractMetaImage(html: String): String {
        val m = Regex("""<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(html)
            ?: Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+property=["']og:image["']""", RegexOption.IGNORE_CASE).find(html)
        return m?.groupValues?.get(1)?.trim().orEmpty()
    }

    private fun resolveFinalUrl(url: String): String = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", DESKTOP_UA).build()
        httpClient.newCall(req).execute().use { res -> res.request.url.toString() }
    }.getOrDefault(url)

    private fun fetchText(url: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_UA)
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@use null
            res.body?.string()
        }
    }.getOrNull()

    private fun parseCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    cur.append('"'); i++
                }
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    out.add(cur.toString()); cur.clear()
                }
                else -> cur.append(ch)
            }
            i++
        }
        out.add(cur.toString())
        return out
    }

    private fun norm(s: String): String =
        s.lowercase().replace(Regex("""\([^)]*\)|\[[^\]]*]"""), " ").replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun tokenize(s: String): Set<String> =
        norm(s).split(" ").filter { it.length >= 2 }.toSet()

    private fun unescapeHtml(s: String): String =
        android.text.Html.fromHtml(s, android.text.Html.FROM_HTML_MODE_LEGACY).toString()
}
