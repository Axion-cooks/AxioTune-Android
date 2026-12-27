package com.axiotune.app.data

import com.axiotune.app.model.AudioQuality
import com.axiotune.app.model.StreamResult
import com.axiotune.app.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
        private const val SAAVN_AUTOCOMPLETE = "https://www.jiosaavn.com/api.php?__call=autocomplete.get&_format=json&_marker=0&ctx=web6dot0&query="
        private const val SAAVN_SEARCH_RESULTS = "https://www.jiosaavn.com/api.php?__call=search.getResults&_format=json&_marker=0&ctx=web6dot0&p=1&n=10&q="
        private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Mobile Safari/537.36"

        private val VERSION_MODIFIERS = listOf(
            "instrumental", "remix", "slowed", "reverb", "lofi", "lo-fi", "acoustic",
            "karaoke", "nightcore", "sped up", "speed up", "techno", "ambient", "cover",
            "tribute", "live", "unplugged", "mashup", "radio edit", "extended", "8d",
            "bass boosted", "phonk", "flip", "reprise", "club mix", "dj mix", "eclipsa"
        )
        // Word-boundary regexes so e.g. "live" never matches "alive"/"believe" and "cover" never matches "discover"
        private val VERSION_MODIFIER_REGEXES = VERSION_MODIFIERS.associateWith { mod ->
            Regex("""\b${Regex.escape(mod)}\b""", RegexOption.IGNORE_CASE)
        }

        private fun extractVersionMods(rawLower: String): Set<String> =
            VERSION_MODIFIER_REGEXES.filterValues { it.containsMatchIn(rawLower) }.keys

        private val IMPERSONATOR_MARKERS = listOf(
            "karaoke", "tribute", "originally performed", "made famous", "instrumental version",
            "cover band", "piano version", "lullaby"
        )
    }

    private val songIdRegex = Regex("^[A-Za-z0-9_-]{3,32}$")

    private val http = NetworkClient.shared.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    // Remember recent unmatched tracks for 30 min so repeat plays/skips skip saavn.sumit.co immediately
    private val missCache = ConcurrentHashMap<String, Long>()
    private val missTtlMs = 30L * 60L * 1000L

    // Circuit breaker for Cloudflare 429 / Error 1027 or TLS/ISP blocks on saavn.sumit.co so we
    // never burn 9-10s per track retrying a broken/rate-limited proxy before falling back to YouTube Music.
    @Volatile
    private var rateLimitedUntilMs: Long = 0L

    @Volatile
    private var breakerReason: String = ""

    @Volatile
    var lastDiag: String = ""
        private set

    fun isTemporarilyUnavailable(): Boolean = System.currentTimeMillis() < rateLimitedUntilMs

    suspend fun resolveExactStream(track: Track, quality: AudioQuality): StreamResult? =
        withContext(Dispatchers.IO) {
            val nowMs = System.currentTimeMillis()
            if (nowMs < rateLimitedUntilMs) {
                val leftSec = ((rateLimitedUntilMs - nowMs) / 1000L).coerceAtLeast(1L)
                lastDiag = "${breakerReason.ifBlank { "saavn: unavailable" }} (${leftSec}s)"
                return@withContext null
            }
            val cleanTitle = stripNoiseTags(unescapeHtml(track.title))
            if (cleanTitle.isBlank()) {
                lastDiag = "saavn: blank title"
                return@withContext null
            }
            val primaryArtist = extractArtists(unescapeHtml(track.artist)).firstOrNull().orEmpty()
            val missKey = "${normalizeExact(cleanTitle)}|${normalizeExact(primaryArtist)}"
            val missedAt = missCache[missKey]
            if (missedAt != null && System.currentTimeMillis() - missedAt < missTtlMs) {
                lastDiag = "saavn: cached miss"
                return@withContext null
            }

            val query = listOf(cleanTitle, primaryArtist).filter { it.isNotBlank() }.joinToString(" ")
            val encoded = URLEncoder.encode(query, "UTF-8")
            val reqArtists = extractArtists(unescapeHtml(track.artist))
            val reqDurSec = if (track.durationMs > 0L) (track.durationMs / 1000L).toInt() else 0

            // Run autocomplete + full search IN PARALLEL with a strict 4s cap so lookup never stalls at 0:00
            val candidateIds = withTimeoutOrNull(4_000L) {
                coroutineScope {
                    val autoDef = async { fetchAutocompleteSongIds(encoded, track.title, cleanTitle, reqArtists) }
                    val searchDef = async { fetchSearchResultSongIds(encoded, track.title, cleanTitle, reqArtists) }
                    (autoDef.await() + searchDef.await()).distinct().take(6)
                }
            }.orEmpty()

            if (candidateIds.isNotEmpty()) {
                val (batchResults, batchErr) = fetchSongsByIdsDetailed(candidateIds)
                if (batchResults != null) {
                    val exact = findStrictMatch(batchResults, track.title, cleanTitle, reqArtists, reqDurSec)
                    if (exact != null) {
                        val stream = pickDownloadUrl(exact, quality)
                        if (stream != null) {
                            lastDiag = "saavn: ok ${stream.bitrateKbps}k (ids=${candidateIds.size})"
                            return@withContext stream
                        }
                    }
                    lastDiag = "saavn: strict reject (ids=${candidateIds.size})"
                } else {
                    lastDiag = "saavn: /songs $batchErr"
                    if (System.currentTimeMillis() < rateLimitedUntilMs) {
                        return@withContext null
                    }
                }
            }

            if (System.currentTimeMillis() < rateLimitedUntilMs) {
                lastDiag = "saavn: rate-limited 429"
                return@withContext null
            }
            // Fallback (for non-India IPs or rare edge queries): saavn.sumit.co search with strict 4s cap
            val url = "$BASE/api/search/songs?query=$encoded&limit=6"
            val json = withTimeoutOrNull(4_000L) {
                try {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", UA)
                        .header("Accept", "application/json")
                        .build()
                    NetworkClient.executeCancellable(http, req).use { res ->
                        if (res.code == 429) {
                            tripRateLimit(res.header("Retry-After"))
                            return@use null
                        }
                        if (!res.isSuccessful) return@use null
                        JSONObject(res.body?.string() ?: return@use null)
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (ssl: javax.net.ssl.SSLException) {
                    tripBreaker("saavn: TLS error (${ssl.javaClass.simpleName})", 600L)
                    null
                } catch (_: Throwable) {
                    null
                }
            }
            if (json == null) {
                if (lastDiag.isBlank()) lastDiag = "saavn: search timeout/net err"
                return@withContext null
            }

            val results = json.optJSONObject("data")?.optJSONArray("results")
            if (results == null) {
                recordMiss(missKey)
                lastDiag = "saavn: 0 results"
                return@withContext null
            }

            val best = findStrictMatch(results, track.title, cleanTitle, reqArtists, reqDurSec)
            if (best == null) {
                recordMiss(missKey)
                lastDiag = "saavn: no exact match"
                return@withContext null
            }
            pickDownloadUrl(best, quality)?.also {
                lastDiag = "saavn: fallback ok ${it.bitrateKbps}k"
            } ?: run {
                recordMiss(missKey)
                lastDiag = "saavn: no downloadUrl"
                null
            }
        }

    private fun fetchAutocompleteSongIds(
        encodedQuery: String,
        rawReqTitle: String,
        cleanReqTitle: String,
        reqArtists: List<String>
    ): List<String> {
        val json = runCatching {
            val req = Request.Builder()
                .url("$SAAVN_AUTOCOMPLETE$encodedQuery")
                .header("User-Agent", UA)
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching null
                JSONObject(res.body?.string() ?: return@runCatching null)
            }
        }.getOrNull() ?: return emptyList()

        val data = json.optJSONObject("songs")?.optJSONArray("data") ?: return emptyList()
        val reqRawLow = unescapeHtml(rawReqTitle).lowercase()
        val reqNorm = normalizeExact(cleanReqTitle)
        val reqMods = extractVersionMods(reqRawLow)
        val reqAllowImpersonator = IMPERSONATOR_MARKERS.any { reqRawLow.contains(it) }
        val reqArtistNorms = reqArtists.map { normalizeExact(it) }.filter { it.isNotBlank() }

        val ids = mutableListOf<String>()
        for (i in 0 until data.length()) {
            val o = data.optJSONObject(i) ?: continue
            val id = o.optNonNullString("id").trim()
            if (id.isBlank() || !songIdRegex.matches(id)) continue
            val candTitle = unescapeHtml(o.optNonNullString("title"))
            val candLow = candTitle.lowercase()
            val candArtistsRaw = unescapeHtml(o.optJSONObject("more_info")?.optNonNullString("primary_artists").orEmpty())
            val candArtistLow = candArtistsRaw.lowercase()
            if (!reqAllowImpersonator && IMPERSONATOR_MARKERS.any { candLow.contains(it) || candArtistLow.contains(it) }) continue
            if (extractVersionMods(candLow) != reqMods) continue
            if (normalizeExact(stripNoiseTags(candTitle)) != reqNorm) continue
            if (reqArtistNorms.isNotEmpty() && candArtistLow.isNotBlank()) {
                val candArtistNorms = extractArtists(candArtistsRaw).map { normalizeExact(it) }.filter { it.isNotBlank() }
                if (candArtistNorms.isNotEmpty() && !artistsMatchStrict(reqArtistNorms, candArtistNorms)) continue
            }
            ids.add(id)
            if (ids.size >= 4) break
        }
        return ids.distinct()
    }

    private fun fetchSearchResultSongIds(
        encodedQuery: String,
        rawReqTitle: String,
        cleanReqTitle: String,
        reqArtists: List<String>
    ): List<String> {
        val json = runCatching {
            val req = Request.Builder()
                .url("$SAAVN_SEARCH_RESULTS$encodedQuery")
                .header("User-Agent", UA)
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching null
                JSONObject(res.body?.string() ?: return@runCatching null)
            }
        }.getOrNull() ?: return emptyList()

        val data = json.optJSONArray("results") ?: return emptyList()
        val reqRawLow = unescapeHtml(rawReqTitle).lowercase()
        val reqNorm = normalizeExact(cleanReqTitle)
        val reqMods = extractVersionMods(reqRawLow)
        val reqAllowImpersonator = IMPERSONATOR_MARKERS.any { reqRawLow.contains(it) }
        val reqArtistNorms = reqArtists.map { normalizeExact(it) }.filter { it.isNotBlank() }

        val ids = mutableListOf<String>()
        for (i in 0 until data.length()) {
            val o = data.optJSONObject(i) ?: continue
            val id = o.optNonNullString("id").trim()
            if (id.isBlank() || !songIdRegex.matches(id)) continue
            val candTitle = unescapeHtml(o.optNonNullString("song").ifBlank { o.optNonNullString("title") })
            val candLow = candTitle.lowercase()
            val candArtistsRaw = unescapeHtml(o.optNonNullString("primary_artists"))
            val candArtistLow = candArtistsRaw.lowercase()
            if (!reqAllowImpersonator && IMPERSONATOR_MARKERS.any { candLow.contains(it) || candArtistLow.contains(it) }) continue
            if (extractVersionMods(candLow) != reqMods) continue
            if (normalizeExact(stripNoiseTags(candTitle)) != reqNorm) continue
            if (reqArtistNorms.isNotEmpty() && candArtistLow.isNotBlank()) {
                val candArtistNorms = extractArtists(candArtistsRaw).map { normalizeExact(it) }.filter { it.isNotBlank() }
                if (candArtistNorms.isNotEmpty() && !artistsMatchStrict(reqArtistNorms, candArtistNorms)) continue
            }
            ids.add(id)
            if (ids.size >= 4) break
        }
        return ids.distinct()
    }

    /**
     * Fetches full song objects from saavn.sumit.co with EXACT HTTP/exception diagnostics
     * and one fast single-ID retry (`/api/songs/{id}`) if the batched query fails.
     */
    private suspend fun fetchSongsByIdsDetailed(ids: List<String>): Pair<JSONArray?, String> {
        val safeIds = ids.map { it.trim() }.filter { songIdRegex.matches(it) }
        if (safeIds.isEmpty()) return null to "no valid ids"
        val rawJoined = safeIds.joinToString(",") { URLEncoder.encode(it, "UTF-8") }
        val batchUrl = "$BASE/api/songs?ids=$rawJoined"
        val (arr1, err1) = callSongsEndpoint(batchUrl, 5_500L)
        if (arr1 != null && arr1.length() > 0) return arr1 to "ok"
        if (System.currentTimeMillis() < rateLimitedUntilMs) return null to err1

        // Retry once with single primary candidate path (`/api/songs/{id}`) in case batch was rejected/slow
        val singleUrl = "$BASE/api/songs/${URLEncoder.encode(safeIds.first(), "UTF-8")}"
        val (arr2, err2) = callSongsEndpoint(singleUrl, 4_500L)
        if (arr2 != null && arr2.length() > 0) return arr2 to "ok_single"

        return null to "$err1 / $err2"
    }

    private suspend fun callSongsEndpoint(url: String, timeoutMs: Long): Pair<JSONArray?, String> {
        var failReason = "timeout"
        val res = withTimeoutOrNull(timeoutMs) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Accept", "application/json")
                    .build()
                NetworkClient.executeCancellable(http, req).use { resp ->
                    if (resp.code == 429) {
                        tripRateLimit(resp.header("Retry-After"))
                        failReason = "HTTP 429 (rate limited)"
                        return@use null
                    }
                    if (!resp.isSuccessful) {
                        failReason = "HTTP ${resp.code}"
                        return@use null
                    }
                    val raw = resp.body?.string()
                    if (raw.isNullOrBlank()) {
                        failReason = "empty body"
                        return@use null
                    }
                    val arr = JSONObject(raw).optJSONArray("data")
                    if (arr == null || arr.length() == 0) {
                        failReason = "empty data"
                        return@use null
                    }
                    arr
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (ssl: javax.net.ssl.SSLException) {
                failReason = "TLS ${ssl.javaClass.simpleName}"
                tripBreaker("saavn: TLS error (${ssl.javaClass.simpleName})", 600L)
                null
            } catch (e: Throwable) {
                failReason = e.javaClass.simpleName + (e.message?.let { ": ${it.take(24)}" } ?: "")
                null
            }
        }
        return res to (if (res != null) "ok" else failReason)
    }

    private fun tripRateLimit(retryAfterHeader: String?) {
        val headerSec = retryAfterHeader?.trim()?.toLongOrNull()
        val waitSec = (headerSec ?: 300L).coerceIn(60L, 600L)
        tripBreaker("saavn: rate-limited 429", waitSec)
    }

    private fun tripBreaker(reason: String, waitSec: Long) {
        breakerReason = reason
        rateLimitedUntilMs = System.currentTimeMillis() + waitSec * 1000L
        lastDiag = "$reason (${waitSec}s)"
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

        val reqMods = extractVersionMods(reqRawLow)
        val reqArtistNorms = reqArtists.map { normalizeExact(it) }.filter { it.isNotBlank() }
        val reqAllowImpersonator = IMPERSONATOR_MARKERS.any { reqRawLow.contains(it) }

        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val candRawTitle = unescapeHtml(obj.optNonNullString("name"))
            val candLow = candRawTitle.lowercase()
            val candAlbumLow = unescapeHtml(obj.optJSONObject("album")?.optNonNullString("name").orEmpty()).lowercase()
            val candArtists = collectCandidateArtists(obj)
            val candArtistLow = candArtists.joinToString(" ").lowercase()

            // 1. Reject karaoke / tribute / cover impersonators unless explicitly requested
            if (!reqAllowImpersonator && IMPERSONATOR_MARKERS.any {
                    candLow.contains(it) || candAlbumLow.contains(it) || candArtistLow.contains(it)
                }
            ) continue

            // 2. Strict version-modifier parity (never return remix/nightcore/instrumental/live for original)
            if (extractVersionMods(candLow) != reqMods) continue

            // 3. 100% exact cleaned title equality
            val candNorm = normalizeExact(stripNoiseTags(candRawTitle))
            if (candNorm != reqNorm) continue

            // 4. Verified artist match: handles initials/duos cleanly ("K.K." == "KK", "Vishal-Shekhar" == "Vishal & Shekhar")
            if (reqArtistNorms.isNotEmpty()) {
                val candArtistNorms = candArtists.map { normalizeExact(it) }.filter { it.isNotBlank() }
                if (candArtistNorms.isEmpty()) continue
                if (!artistsMatchStrict(reqArtistNorms, candArtistNorms)) continue
            }

            // 5. Duration guard when track duration is known (tolerance <= 8s for video intro/outro rounding)
            val candDurSec = obj.optInt("duration", 0)
            if (reqDurSec > 0 && candDurSec > 0 && kotlin.math.abs(candDurSec - reqDurSec) > 8) continue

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
                    val name = unescapeHtml(arr.optJSONObject(k)?.optNonNullString("name").orEmpty()).trim()
                    if (name.isNotBlank()) out.add(name)
                }
            }
        }
        if (out.isEmpty()) {
            val legacy = unescapeHtml(obj.optNonNullString("primaryArtists"))
            out.addAll(extractArtists(legacy))
        }
        return out.distinct()
    }

    private fun pickDownloadUrl(obj: JSONObject, quality: AudioQuality): StreamResult? {
        val arr = obj.optJSONArray("downloadUrl") ?: return null
        val candidates = mutableListOf<Pair<Int, String>>()
        for (i in 0 until arr.length()) {
            val entry = arr.optJSONObject(i) ?: continue
            val u = entry.optNonNullString("url").trim()
            if (!u.startsWith("https://")) continue
            val kbps = Regex("""(\d+)""").find(entry.optNonNullString("quality"))?.groupValues?.get(1)?.toIntOrNull() ?: 0
            candidates.add(kbps to u)
        }
        if (candidates.isEmpty()) return null
        val chosen = when (quality) {
            AudioQuality.LOW -> candidates.filter { it.first <= 96 }.maxByOrNull { it.first } ?: candidates.minByOrNull { it.first }
            AudioQuality.NORMAL -> candidates.filter { it.first <= 128 }.maxByOrNull { it.first } ?: candidates.minByOrNull { it.first }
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

    /**
     * Exact artist parity handling punctuation/spacing variants ("K.K." vs "KK",
     * "A.R. Rahman" vs "AR Rahman", "Vishal-Shekhar" vs "Vishal & Shekhar").
     */
    private fun artistsMatchStrict(reqNorms: List<String>, candNorms: List<String>): Boolean {
        val candFlat = candNorms.map { it.replace(" ", "") }.toSet()
        val candTokens = candNorms.flatMap { it.split(" ") }.filter { it.isNotBlank() }.toSet()
        return reqNorms.any { req ->
            val reqFlat = req.replace(" ", "")
            if (reqFlat.isBlank()) return@any false
            if (reqFlat in candFlat || candNorms.any { it == req }) return@any true
            // Duo/hyphenated match: e.g. "vishal shekhar" when candidate lists "vishal" and "shekhar"
            val parts = req.split(" ").filter { it.length >= 2 }
            parts.size >= 2 && parts.all { p -> p in candFlat || p in candTokens }
        }
    }

    private fun extractArtists(raw: String): List<String> {
        val cleaned = raw
            .replace(Regex("""\s*[-–|]\s*Topic\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*•.*$"""), "")
            .trim()
        if (cleaned.isBlank()) return emptyList()
        val ignored = setOf("unknown", "unknown artist", "song", "video", "single", "ep", "album", "track", "youtube music")
        return cleaned
            .split(Regex("""\s*(?:,|&|\bfeat\.?\b|\bft\.?\b|\band\b|\bx\b)\s*""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotBlank() && it.lowercase() !in ignored }
    }

    private fun stripNoiseTags(raw: String): String = raw
        .replace(Regex("""[\(\[][^)\]]*(?:from|official|video|audio|lyrics|lyric|visualizer|hd|4k|feat\.?|featuring|ft\.?|with\s+|explicit|remaster|original motion picture|soundtrack|ost|prod\.?)[^)\]]*[\)\]]""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""\s*[-–|]\s*from\s+.*$""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""\s*[-–|]\s*Topic\b""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""\b(?:feat\.?|featuring|ft\.?)\s+.*$""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun normalizeExact(raw: String): String = raw
        .replace('\u00A0', ' ')
        .lowercase()
        .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun unescapeHtml(raw: String): String = raw
        .replace('\u00A0', ' ')
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
}
