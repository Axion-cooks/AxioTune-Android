package com.axiotune.app.data

import com.axiotune.app.model.AudioQuality
import com.axiotune.app.model.StreamResult
import com.axiotune.app.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Unofficial JioSaavn REST client (`https://saavn.sumit.co`) returning direct 320 kbps
 * AAC/MP4 CDN URLs with NO local encryption/decryption.
 *
 * Uses strict 100%-confidence track matching (exact clean title, version-modifier guard,
 * exact artist token match, karaoke/tribute rejection, and duration guard when known).
 * Any ambiguous, cover, remix, or missing match returns null so playback falls back cleanly
 * to YouTube Music InnerTube.
 */
class JioSaavnClient {
    companion object {
        private const val BASE = "https://saavn.sumit.co"
        private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Mobile Safari/537.36"

        private val VERSION_MODIFIERS = listOf(
            "instrumental", "remix", "slowed", "reverb", "lofi", "lo-fi", "acoustic",
            "karaoke", "nightcore", "sped up", "speed up", "techno", "ambient", "cover",
            "tribute", "live", "unplugged", "mashup", "radio edit", "extended", "8d",
            "bass boosted", "phonk", "flip", "reprise", "club mix", "dj mix", "eclipsa"
        )

        private val IMPERSONATOR_MARKERS = listOf(
            "karaoke", "tribute", "originally performed", "made famous", "instrumental version",
            "cover band", "piano version", "lullaby"
        )
    }

    private val http = NetworkClient.shared.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    // Remember recent unmatched tracks for 30 min so repeat plays/skips skip saavn.sumit.co immediately
    private val missCache = ConcurrentHashMap<String, Long>()
    private val missTtlMs = 30L * 60L * 1000L

    suspend fun resolveExactStream(track: Track, quality: AudioQuality): StreamResult? =
        withContext(Dispatchers.IO) {
            val cleanTitle = stripNoiseTags(unescapeHtml(track.title))
            if (cleanTitle.isBlank()) return@withContext null
            val primaryArtist = extractArtists(unescapeHtml(track.artist)).firstOrNull().orEmpty()
            val missKey = "${normalizeExact(cleanTitle)}|${normalizeExact(primaryArtist)}"
            val missedAt = missCache[missKey]
            if (missedAt != null && System.currentTimeMillis() - missedAt < missTtlMs) {
                return@withContext null
            }

            val query = listOf(cleanTitle, primaryArtist).filter { it.isNotBlank() }.joinToString(" ")
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "$BASE/api/search/songs?query=$encoded&limit=6"

            val json = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .build()
                http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@runCatching null
                    JSONObject(res.body?.string() ?: return@runCatching null)
                }
            }.getOrNull() ?: return@withContext null

            val results = json.optJSONObject("data")?.optJSONArray("results")
            if (results == null) {
                recordMiss(missKey)
                return@withContext null
            }
            val reqArtists = extractArtists(unescapeHtml(track.artist))
            val reqDurSec = if (track.durationMs > 0L) (track.durationMs / 1000L).toInt() else 0

            val best = findStrictMatch(results, track.title, cleanTitle, reqArtists, reqDurSec)
            if (best == null) {
                recordMiss(missKey)
                return@withContext null
            }
            pickDownloadUrl(best, quality) ?: run {
                recordMiss(missKey)
                null
            }
        }

    private fun recordMiss(key: String) {
        missCache[key] = System.currentTimeMillis()
        if (missCache.size > 200) {
            val oldest = missCache.entries.minByOrNull { it.value }?.key
            if (oldest != null) missCache.remove(oldest)
        }
    }

    private fun findStrictMatch(
        results: JSONArray,
        rawReqTitle: String,
        cleanReqTitle: String,
        reqArtists: List<String>,
        reqDurSec: Int
    ): JSONObject? {
        val reqRawLow = unescapeHtml(rawReqTitle).lowercase()
        val reqNorm = normalizeExact(cleanReqTitle)
        if (reqNorm.isBlank()) return null

        val reqMods = VERSION_MODIFIERS.filter { reqRawLow.contains(it) }.toSet()
        val reqArtistNorms = reqArtists.map { normalizeExact(it) }.filter { it.isNotBlank() }
        val reqAllowImpersonator = IMPERSONATOR_MARKERS.any { reqRawLow.contains(it) }

        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val candRawTitle = unescapeHtml(obj.optString("name"))
            val candLow = candRawTitle.lowercase()
            val candAlbumLow = unescapeHtml(obj.optJSONObject("album")?.optString("name").orEmpty()).lowercase()
            val candArtists = collectCandidateArtists(obj)
            val candArtistLow = candArtists.joinToString(" ").lowercase()

            // 1. Reject karaoke / tribute / cover impersonators unless explicitly requested
            if (!reqAllowImpersonator && IMPERSONATOR_MARKERS.any {
                    candLow.contains(it) || candAlbumLow.contains(it) || candArtistLow.contains(it)
                }
            ) continue

            // 2. Strict version-modifier parity (never return remix/nightcore/instrumental/live for original)
            val candMods = VERSION_MODIFIERS.filter { candLow.contains(it) }.toSet()
            if (candMods != reqMods) continue

            // 3. 100% exact cleaned title equality
            val candNorm = normalizeExact(stripNoiseTags(candRawTitle))
            if (candNorm != reqNorm) continue

            // 4. Verified artist match: at least one requested artist must match an actual candidate artist exactly
            if (reqArtistNorms.isNotEmpty()) {
                val candArtistNorms = candArtists.map { normalizeExact(it) }.filter { it.isNotBlank() }
                if (candArtistNorms.isEmpty()) continue
                val artistMatched = reqArtistNorms.any { reqA ->
                    candArtistNorms.any { candA -> candA == reqA }
                }
                if (!artistMatched) continue
            }

            // 5. Duration guard when track duration is known (tolerance <= 3s for rounding)
            val candDurSec = obj.optInt("duration", 0)
            if (reqDurSec > 0 && candDurSec > 0 && kotlin.math.abs(candDurSec - reqDurSec) > 3) continue

            return obj
        }
        return null
    }

    private fun collectCandidateArtists(obj: JSONObject): List<String> {
        val out = mutableListOf<String>()
        val artistsObj = obj.optJSONObject("artists")
        if (artistsObj != null) {
            for (bucket in listOf("primary", "featured")) {
                val arr = artistsObj.optJSONArray(bucket) ?: continue
                for (k in 0 until arr.length()) {
                    val name = unescapeHtml(arr.optJSONObject(k)?.optString("name").orEmpty()).trim()
                    if (name.isNotBlank()) out.add(name)
                }
            }
        }
        if (out.isEmpty()) {
            val legacy = unescapeHtml(obj.optString("primaryArtists"))
            out.addAll(extractArtists(legacy))
        }
        return out.distinct()
    }

    private fun pickDownloadUrl(obj: JSONObject, quality: AudioQuality): StreamResult? {
        val arr = obj.optJSONArray("downloadUrl") ?: return null
        val candidates = mutableListOf<Pair<Int, String>>()
        for (i in 0 until arr.length()) {
            val entry = arr.optJSONObject(i) ?: continue
            val u = entry.optString("url").trim()
            if (!u.startsWith("https://")) continue
            val kbps = Regex("""(\d+)""").find(entry.optString("quality"))?.groupValues?.get(1)?.toIntOrNull() ?: 0
            candidates.add(kbps to u)
        }
        if (candidates.isEmpty()) return null
        val chosen = when (quality) {
            AudioQuality.LOW -> candidates.filter { it.first <= 96 }.maxByOrNull { it.first } ?: candidates.minByOrNull { it.first }
            AudioQuality.NORMAL -> candidates.filter { it.first <= 160 }.maxByOrNull { it.first } ?: candidates.minByOrNull { it.first }
            AudioQuality.HIGH -> candidates.filter { it.first <= 160 }.maxByOrNull { it.first } ?: candidates.maxByOrNull { it.first }
            AudioQuality.MAX -> candidates.maxByOrNull { it.first }
        } ?: return null

        val kbps = chosen.first.takeIf { it > 0 } ?: 160
        return StreamResult(
            url = chosen.second,
            userAgent = UA,
            mimeType = "audio/mp4",
            bitrateKbps = kbps,
            clientName = "JIO_SAAVN:$kbps"
        )
    }

    private fun extractArtists(raw: String): List<String> {
        val cleaned = raw
            .replace(Regex("""\s*[-–|]\s*Topic\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*•.*$"""), "")
            .trim()
        if (cleaned.isBlank()) return emptyList()
        return cleaned
            .split(Regex("""\s*(?:,|&|\bfeat\.?\b|\bft\.?\b|\band\b|\bx\b)\s*""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals("unknown", true) && !it.equals("song", true) }
    }

    private fun stripNoiseTags(raw: String): String = raw
        .replace(Regex("""[\(\[][^)\]]*(?:from|official|video|audio|lyrics|lyric|visualizer|hd|4k|feat\.?|ft\.?|explicit|remaster|original motion picture)[^)\]]*[\)\]]""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""\s*[-–|]\s*Topic\b""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""\b(?:feat\.?|ft\.?)\s+.*$""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun normalizeExact(raw: String): String = raw
        .lowercase()
        .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun unescapeHtml(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
}
