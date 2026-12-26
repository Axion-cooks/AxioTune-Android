package com.axiotune.app.data

import android.content.Context
import com.axiotune.app.model.LyricLine
import com.axiotune.app.model.LyricSource
import com.axiotune.app.model.LyricWord
import com.axiotune.app.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Multi-provider word-by-word lyrics client with bounded local disk cache for offline playback.
 */
class LyricsClient(context: Context) {
    private val cacheDir = File(context.filesDir, "lyrics_cache").apply { mkdirs() }
    private val maxCacheFiles = 250
    private val http = NetworkClient.shared.newBuilder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(28, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .build()

    fun cacheFileFor(trackId: String): File =
        File(cacheDir, "${NetworkClient.safeFileStem(trackId)}.json")

    suspend fun fetchSources(track: Track): List<LyricSource> = withContext(Dispatchers.IO) {
        val cacheFile = cacheFileFor(track.id)
        if (cacheFile.exists()) {
            val cached = runCatching { parseCacheJson(cacheFile.readText()) }.getOrNull()
            if (!cached.isNullOrEmpty()) {
                runCatching { cacheFile.setLastModified(System.currentTimeMillis()) }
                return@withContext cached
            }
        }

        val sources = mutableListOf<LyricSource>()
        // 1. AxioTune /api/lyrics (lrc.red, Musixmatch, LyricsPlus, BetterLyrics, Unison, PaxSenix, SimpMusic, KuGou, LRCLIB, YT Music)
        fetchAxioMultiApi(track)?.let { sources.addAll(it) }
        // 2. Direct LRCLib fallback only if AxioTune API is unreachable/empty
        if (sources.isEmpty()) {
            fetchLrcLibDirect(track)?.let { sources.add(it) }
        }
        if (sources.isNotEmpty()) {
            runCatching {
                val tmp = File(cacheDir, "${cacheFile.name}.${System.nanoTime()}.part")
                tmp.writeText(toCacheJson(sources))
                if (!tmp.renameTo(cacheFile)) {
                    tmp.copyTo(cacheFile, overwrite = true)
                    tmp.delete()
                }
                trimCacheIfNeeded()
            }
        }
        sources
    }

    private fun cleanTitleForLyrics(raw: String): String {
        val stripped = raw.substringBefore("(").substringBefore("[").trim()
        return stripped.ifBlank { raw.trim() }
    }

    private fun trimCacheIfNeeded() {
        val files = cacheDir.listFiles()?.filter { it.isFile } ?: return
        if (files.size <= maxCacheFiles) return
        files.sortedBy { it.lastModified() }
            .take(files.size - (maxCacheFiles * 4 / 5))
            .forEach { runCatching { it.delete() } }
    }

    private fun fetchAxioMultiApi(track: Track): List<LyricSource>? {
        val cleanTitle = cleanTitleForLyrics(track.title)
        val cleanArtist = track.artist.substringBefore(",").trim()
        val durSec = (track.durationMs / 1000.0).coerceAtLeast(0.0)
        val url = "https://axiotune.onrender.com/api/lyrics" +
            "?videoId=${enc(track.id)}" +
            "&title=${enc(cleanTitle)}" +
            "&artist=${enc(cleanArtist)}" +
            "&duration=$durSec" +
            "&order=${enc("lrcred,musixmatch,lyricsplus,betterlyrics,unison,paxsenix,simpmusic,kugou,lrclib")}" +
            "&prioritize_syllable=true"
        val json = getJson(url) ?: return null
        val out = mutableListOf<LyricSource>()
        val activeName = json.optNonNullString("source")
        val topType = json.optNonNullString("type", "line_synced")
        val topLines = parseApiLines(json.optJSONArray("lines"), topType == "word_synced")
        val topPlain = json.optNonNullString("lyrics")
        if (topLines.isNotEmpty() || topPlain.isNotBlank()) {
            val topLabel = activeName.ifBlank { json.optNonNullString("provider", "AxioTune") }
            out.add(LyricSource(name = topLabel, type = topType, lines = topLines, plainText = topPlain))
        }
        val rawSources = json.optJSONArray("sources")
        if (rawSources != null && rawSources.length() > 0) {
            for (i in 0 until rawSources.length()) {
                val s = rawSources.optJSONObject(i) ?: continue
                val name = s.optNonNullString("name", s.optNonNullString("provider", "Lyrics"))
                if (out.any { it.name.equals(name, ignoreCase = true) }) continue
                val type = s.optNonNullString("type", "line_synced")
                val lines = parseApiLines(s.optJSONArray("lines"), type == "word_synced")
                val plain = s.optNonNullString("lyrics")
                if (lines.isNotEmpty() || plain.isNotBlank()) {
                    out.add(LyricSource(name = name, type = type, lines = lines, plainText = plain))
                }
            }
        }
        return out.takeIf { it.isNotEmpty() }
    }

    private fun fetchLrcLibDirect(track: Track): LyricSource? {
        val cleanTitle = cleanTitleForLyrics(track.title)
        val cleanArtist = track.artist.substringBefore(",").trim()
        val url = "https://lrclib.net/api/get?track_name=${enc(cleanTitle)}&artist_name=${enc(cleanArtist)}"
        val json = getJson(url) ?: return null
        val synced = json.optNonNullString("syncedLyrics")
        if (synced.isNotBlank()) {
            val lines = runCatching { parseLrc(synced) }.getOrDefault(emptyList())
            if (lines.isNotEmpty()) return LyricSource("LRCLib", "line_synced", lines = lines)
        }
        val plain = json.optNonNullString("plainLyrics")
        return plain.takeIf { it.isNotBlank() }?.let {
            LyricSource("LRCLib (Plain)", "plain_text", plainText = it)
        }
    }

    private fun parseApiLines(arr: JSONArray?, isWord: Boolean): List<LyricLine> {
        if (arr == null || arr.length() == 0) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val rawStart = o.optDouble("time", o.optDouble("start", 0.0))
                val startS = if (rawStart.isFinite() && rawStart >= 0.0) rawStart else 0.0
                val rawNext = if (i + 1 < arr.length()) {
                    arr.optJSONObject(i + 1)?.optDouble("time", startS + 3.5) ?: (startS + 3.5)
                } else startS + 4.0
                val nextStartS = if (rawNext.isFinite() && rawNext > startS) rawNext else (startS + 3.5)
                val rawEnd = o.optDouble("end", nextStartS)
                val endS = (if (rawEnd.isFinite()) rawEnd else nextStartS).coerceAtLeast(startS + 0.25)
                val text = o.optNonNullString("text")
                val wordsArr = o.optJSONArray("words")
                val words = if (isWord && wordsArr != null && wordsArr.length() > 0) {
                    buildList {
                        for (w in 0 until wordsArr.length()) {
                            val wo = wordsArr.optJSONObject(w) ?: continue
                            val rawWs = wo.optDouble("time", wo.optDouble("start", startS))
                            val ws = if (rawWs.isFinite() && rawWs >= 0.0) rawWs else startS
                            val rawExplicitEnd = wo.optDouble("end", -1.0)
                            val explicitEnd = if (rawExplicitEnd.isFinite()) rawExplicitEnd else -1.0
                            val rawNextWs = if (w + 1 < wordsArr.length()) {
                                wordsArr.optJSONObject(w + 1)?.optDouble("time", ws + 0.45) ?: (ws + 0.45)
                            } else endS
                            val nextWs = if (rawNextWs.isFinite()) rawNextWs else (ws + 0.45)
                            val we = if (explicitEnd > ws) explicitEnd else minOf(nextWs.coerceAtLeast(ws + 0.12), ws + 0.60)
                            add(
                                LyricWord(
                                    text = wo.optNonNullString("word", wo.optNonNullString("text")),
                                    startMs = (ws * 1000).toLong(),
                                    endMs = (we * 1000).toLong(),
                                    spaceAfter = wo.optBoolean("spaceAfter", true)
                                )
                            )
                        }
                    }
                } else emptyList()
                add(
                    LyricLine(
                        startMs = (startS * 1000).toLong(),
                        endMs = (endS * 1000).toLong(),
                        text = text,
                        words = words,
                        isInstrumental = o.optBoolean("isInstrumental", false)
                    )
                )
            }
        }
    }

    private fun parseLrc(lrc: String): List<LyricLine> {
        val regex = Regex("\\[(\\d+):(\\d+(?:\\.\\d+)?)](.*)")
        val raw = lrc.lines().mapNotNull { line ->
            val m = regex.find(line) ?: return@mapNotNull null
            val min = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val sec = m.groupValues[2].toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: return@mapNotNull null
            val ms = (min * 60_000L) + (sec * 1000.0).toLong()
            val text = m.groupValues[3].trim()
            if (text.isBlank()) null else ms to text
        }
        return raw.mapIndexed { idx, (start, text) ->
            val end = if (idx + 1 < raw.size) raw[idx + 1].first else start + 4000L
            LyricLine(startMs = start, endMs = end.coerceAtLeast(start + 400L), text = text)
        }
    }

    private fun getJson(url: String): JSONObject? = try {
        val req = Request.Builder().url(url).header("User-Agent", "AxioTuneAndroid/1.0").build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            JSONObject(res.body?.string() ?: return null)
        }
    } catch (ce: kotlinx.coroutines.CancellationException) {
        throw ce
    } catch (_: Throwable) {
        null
    }

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    private fun toCacheJson(sources: List<LyricSource>): String {
        val arr = JSONArray()
        sources.forEach { s ->
            val linesArr = JSONArray()
            s.lines.forEach { l ->
                val wa = JSONArray()
                l.words.forEach { w ->
                    wa.put(JSONObject().put("t", w.text).put("s", w.startMs).put("e", w.endMs).put("sp", w.spaceAfter))
                }
                linesArr.put(
                    JSONObject().put("s", l.startMs).put("e", l.endMs).put("t", l.text)
                        .put("inst", l.isInstrumental).put("w", wa)
                )
            }
            arr.put(JSONObject().put("n", s.name).put("ty", s.type).put("p", s.plainText).put("l", linesArr))
        }
        return arr.toString()
    }

    private fun parseCacheJson(raw: String): List<LyricSource> {
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val s = arr.getJSONObject(i)
                val la = s.optJSONArray("l") ?: JSONArray()
                val lines = buildList {
                    for (j in 0 until la.length()) {
                        val l = la.getJSONObject(j)
                        val wa = l.optJSONArray("w") ?: JSONArray()
                        val words = buildList {
                            for (k in 0 until wa.length()) {
                                val w = wa.getJSONObject(k)
                                add(LyricWord(w.getString("t"), w.getLong("s"), w.getLong("e"), w.optBoolean("sp", true)))
                            }
                        }
                        add(LyricLine(l.getLong("s"), l.getLong("e"), l.getString("t"), words, l.optBoolean("inst", false)))
                    }
                }
                add(LyricSource(s.getString("n"), s.getString("ty"), lines, s.optString("p")))
            }
        }
    }
}
