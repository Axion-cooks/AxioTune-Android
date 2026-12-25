package com.axiotune.app.data

import android.content.Context
import com.axiotune.app.model.StreamResult
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Dual-tier audio caching system:
 * 1. In-memory StreamResult URL cache (20-minute TTL) so repeats & skips avoid network round-trips.
 * 2. Persistent LRU on-disk cache (`filesDir/audio_cache`, capped at 200 MB) for instant offline replays.
 */
class AudioCache(context: Context) {
    private val cacheDir = File(context.filesDir, "audio_cache").apply { mkdirs() }
    private val maxBytes = 200L * 1024L * 1024L
    private val urlTtlMs = 20L * 60L * 1000L

    private data class CachedStream(val result: StreamResult, val storedAtMs: Long)
    private val urlCache = ConcurrentHashMap<String, CachedStream>()

    fun getCachedStream(trackId: String): StreamResult? {
        val entry = urlCache[trackId] ?: return null
        if (System.currentTimeMillis() - entry.storedAtMs > urlTtlMs) {
            urlCache.remove(trackId)
            return null
        }
        return entry.result
    }

    fun putCachedStream(trackId: String, result: StreamResult) {
        if (result.url.isBlank()) return
        urlCache[trackId] = CachedStream(result, System.currentTimeMillis())
        if (urlCache.size > 80) {
            val oldest = urlCache.entries.minByOrNull { it.value.storedAtMs }?.key
            if (oldest != null) urlCache.remove(oldest)
        }
    }

    fun invalidateStream(trackId: String) {
        urlCache.remove(trackId)
    }

    fun getCachedFile(trackId: String): File? {
        val candidates = listOf(File(cacheDir, "$trackId.m4a"), File(cacheDir, "$trackId.webm"))
        val found = candidates.firstOrNull { it.exists() && it.length() > 8 * 1024L } ?: return null
        runCatching { found.setLastModified(System.currentTimeMillis()) }
        return found
    }

    fun cacheTargetFile(trackId: String, mimeType: String): File {
        val ext = if (mimeType.contains("webm")) "webm" else "m4a"
        return File(cacheDir, "$trackId.$ext")
    }

    fun trimIfNeeded() {
        val files = cacheDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        val sorted = files.sortedBy { it.lastModified() }
        for (f in sorted) {
            if (total <= (maxBytes * 0.80).toLong()) break
            val len = f.length()
            if (runCatching { f.delete() }.getOrDefault(false)) {
                total -= len
            }
        }
    }

    fun removeFile(trackId: String): Boolean {
        urlCache.remove(trackId)
        var removed = false
        for (ext in listOf("m4a", "webm", "m4a.part", "webm.part")) {
            val f = File(cacheDir, "$trackId.$ext")
            if (f.exists() && runCatching { f.delete() }.getOrDefault(false)) removed = true
        }
        return removed
    }

    fun totalCachedBytes(): Long =
        cacheDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }?.sumOf { it.length() } ?: 0L

    fun cachedCount(): Int =
        cacheDir.listFiles()?.count { it.isFile && !it.name.endsWith(".part") && it.length() > 8 * 1024L } ?: 0

    fun clearAll() {
        urlCache.clear()
        cacheDir.listFiles()?.forEach { runCatching { it.delete() } }
    }
}
