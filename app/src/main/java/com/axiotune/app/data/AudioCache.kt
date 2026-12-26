package com.axiotune.app.data

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.axiotune.app.model.StreamResult
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Dual-tier audio caching system:
 * 1. In-memory StreamResult URL cache (20-minute TTL) so repeats, skips & preloads avoid extra lookups.
 * 2. Media3 SimpleCache (`filesDir/exo_audio_cache`, 200 MB LRU) written directly as ExoPlayer streams
 *    so playback never triggers a duplicate full-file HTTP download. Legacy `audio_cache` files stay
 *    readable for instant offline replay/download promotion until cleared.
 */
@OptIn(UnstableApi::class)
class AudioCache(private val context: Context) {
    private val cacheDir = File(context.filesDir, "audio_cache").apply { mkdirs() }
    private val maxBytes = 200L * 1024L * 1024L
    private val urlTtlMs = 20L * 60L * 1000L

    private data class CachedStream(val result: StreamResult, val storedAtMs: Long)
    private val urlCache = ConcurrentHashMap<String, CachedStream>()

    companion object {
        private const val SIMPLE_CACHE_MAX_BYTES = 200L * 1024L * 1024L
        @Volatile private var simpleCacheInstance: SimpleCache? = null

        fun getSimpleCache(context: Context): SimpleCache? {
            simpleCacheInstance?.let { return it }
            return synchronized(this) {
                simpleCacheInstance ?: runCatching {
                    val appCtx = context.applicationContext
                    val dir = File(appCtx.filesDir, "exo_audio_cache").apply { mkdirs() }
                    val db = StandaloneDatabaseProvider(appCtx)
                    SimpleCache(dir, LeastRecentlyUsedCacheEvictor(SIMPLE_CACHE_MAX_BYTES), db)
                }.getOrNull()?.also { simpleCacheInstance = it }
            }
        }
    }

    fun getSimpleCache(): SimpleCache? = getSimpleCache(context)

    fun isCached(trackId: String): Boolean {
        if (getCachedFile(trackId) != null) return true
        val sc = getSimpleCache() ?: return false
        return runCatching {
            sc.getCachedSpans(trackId).isNotEmpty()
        }.getOrDefault(false)
    }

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

    fun invalidateClientPrefix(prefix: String) {
        urlCache.entries.removeIf { it.value.result.clientName.startsWith(prefix) }
    }

    fun getCachedFile(trackId: String): File? {
        val safe = NetworkClient.safeFileStem(trackId)
        val candidates = listOf(File(cacheDir, "$safe.m4a"), File(cacheDir, "$safe.webm"))
        val found = candidates.firstOrNull { it.exists() && it.length() > 8 * 1024L } ?: return null
        runCatching { found.setLastModified(System.currentTimeMillis()) }
        return found
    }

    fun cacheTargetFile(trackId: String, mimeType: String): File {
        val safe = NetworkClient.safeFileStem(trackId)
        val ext = if (mimeType.contains("webm")) "webm" else "m4a"
        return File(cacheDir, "$safe.$ext")
    }

    /**
     * Atomically writes stream bytes into the 200 MB LRU disk cache via a `.part` temp file.
     * Silently cleans up on failure so partial/rejected streams never corrupt offline replay.
     */
    fun cacheStreamBlocking(trackId: String, stream: StreamResult, origin: String = ""): Boolean {
        if (!stream.url.startsWith("https://")) return false
        if (getCachedFile(trackId) != null) return true
        val target = cacheTargetFile(trackId, stream.mimeType)
        val part = File(cacheDir, "${target.name}.part")
        val client = NetworkClient.shared.newBuilder()
            .connectTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        return runCatching {
            val reqBuilder = okhttp3.Request.Builder()
                .url(stream.url)
                .header("User-Agent", stream.userAgent)
            if (origin.isNotBlank()) {
                reqBuilder.header("Origin", origin)
                reqBuilder.header("Referer", "$origin/")
            }
            val req = reqBuilder.build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use false
                val body = res.body ?: return@use false
                val buf = ByteArray(16 * 1024)
                var total = 0L
                part.outputStream().use { out ->
                    body.byteStream().use { input ->
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > 35L * 1024L * 1024L) return@use false
                            out.write(buf, 0, n)
                        }
                    }
                }
                val expected = body.contentLength()
                if (total <= 8 * 1024L || (expected > 0L && total < expected)) {
                    return@use false
                }
                if (target.exists()) target.delete()
                val moved = part.renameTo(target) || runCatching {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                    true
                }.getOrDefault(false)
                if (moved) trimIfNeeded()
                moved
            }
        }.getOrDefault(false).also { ok ->
            if (!ok) runCatching { part.delete() }
        }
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
        val safe = NetworkClient.safeFileStem(trackId)
        var removed = false
        for (ext in listOf("m4a", "webm", "m4a.part", "webm.part")) {
            val f = File(cacheDir, "$safe.$ext")
            if (f.exists() && runCatching { f.delete() }.getOrDefault(false)) removed = true
        }
        getSimpleCache()?.let { sc ->
            runCatching {
                if (sc.getCachedSpans(trackId).isNotEmpty()) {
                    sc.removeResource(trackId)
                    removed = true
                }
            }
        }
        return removed
    }

    fun totalCachedBytes(): Long {
        val legacy = cacheDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }?.sumOf { it.length() } ?: 0L
        val exo = runCatching { getSimpleCache()?.cacheSpace ?: 0L }.getOrDefault(0L)
        return legacy + exo
    }

    fun cachedCount(): Int {
        val legacy = cacheDir.listFiles()?.count { it.isFile && !it.name.endsWith(".part") && it.length() > 8 * 1024L } ?: 0
        val exo = runCatching { getSimpleCache()?.keys?.size ?: 0 }.getOrDefault(0)
        return legacy + exo
    }

    fun clearAll() {
        urlCache.clear()
        cacheDir.listFiles()?.forEach { runCatching { it.delete() } }
        getSimpleCache()?.let { sc ->
            runCatching {
                sc.keys.toList().forEach { k -> runCatching { sc.removeResource(k) } }
            }
        }
    }
}
