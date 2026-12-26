package com.axiotune.app.data

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.axiotune.app.model.AudioQuality
import com.axiotune.app.model.StreamResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Dual-tier audio caching system:
 * 1. In-memory StreamResult URL cache (20-min TTL, keyed by `trackId_quality`) so repeats,
 *    skips & preloads avoid extra lookups without serving a lower bitrate after quality changes.
 * 2. Media3 SimpleCache (`filesDir/exo_audio_cache`, 200 MB LRU) written directly as ExoPlayer
 *    streams, PLUS a throttled background next-track pre-cache in `filesDir/audio_cache`
 *    (200 MB LRU, atomic `.part` writes, container header checks, yields when current track buffers).
 */
@OptIn(UnstableApi::class)
class AudioCache(private val context: Context) {
    private val cacheDir = File(context.filesDir, "audio_cache").apply { mkdirs() }
    private val maxBytes = 200L * 1024L * 1024L
    private val urlTtlMs = 20L * 60L * 1000L

    private data class CachedStream(
        val result: StreamResult,
        val quality: AudioQuality,
        val storedAtMs: Long
    )

    private val urlCache = ConcurrentHashMap<String, CachedStream>()
    private val fileLocks = ConcurrentHashMap<String, Mutex>()
    private val preloadHttp = NetworkClient.shared.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    companion object {
        private const val SIMPLE_CACHE_MAX_BYTES = 200L * 1024L * 1024L
        private const val INIT_RETRY_COOLDOWN_MS = 60_000L
        @Volatile private var simpleCacheInstance: SimpleCache? = null
        @Volatile private var lastInitFailureMs: Long = 0L

        fun getSimpleCache(context: Context): SimpleCache? {
            simpleCacheInstance?.let { return it }
            val now = System.currentTimeMillis()
            if (lastInitFailureMs > 0L && now - lastInitFailureMs < INIT_RETRY_COOLDOWN_MS) {
                return null
            }
            return synchronized(this) {
                simpleCacheInstance ?: run {
                    val innerNow = System.currentTimeMillis()
                    if (lastInitFailureMs > 0L && innerNow - lastInitFailureMs < INIT_RETRY_COOLDOWN_MS) {
                        return@synchronized null
                    }
                    runCatching {
                        val appCtx = context.applicationContext
                        val dir = File(appCtx.filesDir, "exo_audio_cache").apply { mkdirs() }
                        val db = StandaloneDatabaseProvider(appCtx)
                        SimpleCache(dir, LeastRecentlyUsedCacheEvictor(SIMPLE_CACHE_MAX_BYTES), db)
                    }.getOrNull()?.also {
                        simpleCacheInstance = it
                        lastInitFailureMs = 0L
                    } ?: run {
                        lastInitFailureMs = System.currentTimeMillis()
                        null
                    }
                }
            }
        }
    }

    private fun urlKey(trackId: String, quality: AudioQuality): String = "${trackId}_${quality.name}"
    private fun lockFor(trackId: String): Mutex = fileLocks.computeIfAbsent(trackId) { Mutex() }

    fun getSimpleCache(): SimpleCache? = getSimpleCache(context)

    fun isCached(trackId: String): Boolean {
        if (getCachedFile(trackId) != null) return true
        val sc = getSimpleCache() ?: return false
        return runCatching {
            val prefix = "${trackId}_"
            sc.keys.any { k ->
                (k == trackId || k.startsWith(prefix)) && sc.getCachedSpans(k).isNotEmpty()
            }
        }.getOrDefault(false)
    }

    fun getCachedStream(trackId: String, quality: AudioQuality): StreamResult? {
        val key = urlKey(trackId, quality)
        val entry = urlCache[key] ?: return null
        if (System.currentTimeMillis() - entry.storedAtMs > urlTtlMs) {
            urlCache.remove(key)
            return null
        }
        return entry.result
    }

    fun putCachedStream(trackId: String, quality: AudioQuality, result: StreamResult) {
        if (result.url.isBlank()) return
        urlCache[urlKey(trackId, quality)] = CachedStream(result, quality, System.currentTimeMillis())
        if (urlCache.size > 100) {
            val oldest = urlCache.entries.minByOrNull { it.value.storedAtMs }?.key
            if (oldest != null) urlCache.remove(oldest)
        }
    }

    fun invalidateStream(trackId: String) {
        val prefix = "${trackId}_"
        urlCache.entries.removeIf { it.key == trackId || it.key.startsWith(prefix) }
    }

    fun invalidateClientPrefix(prefix: String) {
        urlCache.entries.removeIf { it.value.result.clientName.startsWith(prefix) }
    }

    /**
     * Looks up a pre-cached audio file on disk. When [requiredQuality] is supplied, prefers an
     * exact match or higher tier so switching Low -> MAX never serves a stale low-bitrate file.
     */
    fun getCachedFile(trackId: String, requiredQuality: AudioQuality? = null): File? {
        val safe = NetworkClient.safeFileStem(trackId)
        val tiersToCheck = if (requiredQuality == null) {
            listOf("MAX", "HIGH", "NORMAL", "LOW", "")
        } else {
            val allTiers = listOf(AudioQuality.LOW, AudioQuality.NORMAL, AudioQuality.HIGH, AudioQuality.MAX)
            val eligible = allTiers.filter { it.ordinal >= requiredQuality.ordinal }.reversed().map { it.name }
            // Legacy untagged files (`$safe.m4a`) are acceptable only when user isn't strictly asking for higher than cached
            eligible + ""
        }
        for (tier in tiersToCheck) {
            val stem = if (tier.isEmpty()) safe else "${safe}_$tier"
            for (ext in listOf("m4a", "webm")) {
                val f = File(cacheDir, "$stem.$ext")
                if (f.exists() && f.length() > 16 * 1024L && NetworkClient.hasValidAudioContainerHeader(f)) {
                    runCatching { f.setLastModified(System.currentTimeMillis()) }
                    return f
                }
            }
        }
        return null
    }

    fun cacheTargetFile(trackId: String, quality: AudioQuality, mimeType: String): File {
        val safe = NetworkClient.safeFileStem(trackId)
        val ext = if (mimeType.contains("webm")) "webm" else "m4a"
        return File(cacheDir, "${safe}_${quality.name}.$ext")
    }

    /**
     * Slowly downloads the next track in queue into `audio_cache` in the background without
     * starving the currently playing song.
     *
     * - Reads 16 KB chunks and yields [chunkDelayMs] between reads (~350-450 KB/s ceiling).
     * - Pauses whenever [shouldYield] returns `true` (current track buffering or explicit offline download running).
     * - Uses per-track Mutex + unique `.part` temp file + container header check + instant cancellation.
     */
    suspend fun preloadStreamSlowly(
        trackId: String,
        quality: AudioQuality,
        stream: StreamResult,
        origin: String = "",
        chunkDelayMs: Long = 35L,
        shouldYield: () -> Boolean = { false }
    ): Boolean = withContext(Dispatchers.IO) {
        if (!stream.url.startsWith("https://")) return@withContext false
        if (getCachedFile(trackId, quality) != null) return@withContext true

        lockFor(trackId).withLock {
            if (getCachedFile(trackId, quality) != null) return@withLock true
            cacheDir.mkdirs()
            val target = cacheTargetFile(trackId, quality, stream.mimeType)
            val part = File(cacheDir, "${target.name}.${System.nanoTime()}.part")
            try {
                val reqBuilder = Request.Builder()
                    .url(stream.url)
                    .header("User-Agent", stream.userAgent)
                if (origin.isNotBlank()) {
                    reqBuilder.header("Origin", origin)
                    reqBuilder.header("Referer", "$origin/")
                }
                val res = NetworkClient.executeCancellable(preloadHttp, reqBuilder.build())
                res.use { resp ->
                    if (!resp.isSuccessful) return@withLock false
                    val body = resp.body ?: return@withLock false
                    val expected = body.contentLength()
                    if (expected > 35L * 1024L * 1024L) return@withLock false

                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    var yieldWaitCount = 0
                    part.outputStream().use { out ->
                        body.byteStream().use { input ->
                            while (true) {
                                coroutineContext.ensureActive()
                                while (shouldYield()) {
                                    coroutineContext.ensureActive()
                                    yieldWaitCount++
                                    // Abort gently if paused/buffering persists for ~25s so we don't hold a socket open
                                    if (yieldWaitCount > 100) return@withLock false
                                    delay(250L)
                                }
                                yieldWaitCount = 0
                                val n = input.read(buf)
                                if (n <= 0) break
                                total += n
                                if (total > 35L * 1024L * 1024L) return@withLock false
                                out.write(buf, 0, n)
                                if (chunkDelayMs > 0L) delay(chunkDelayMs)
                            }
                        }
                    }
                    val complete = total > 32L * 1024L &&
                        (expected <= 0L || total >= expected) &&
                        NetworkClient.hasValidAudioContainerHeader(part)
                    if (!complete) return@withLock false

                    if (target.exists()) runCatching { target.delete() }
                    val moved = part.renameTo(target) || runCatching {
                        part.copyTo(target, overwrite = true)
                        part.delete()
                        true
                    }.getOrDefault(false)
                    if (moved) trimIfNeeded()
                    moved
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                false
            } finally {
                if (part.exists()) runCatching { part.delete() }
            }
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
        invalidateStream(trackId)
        val safe = NetworkClient.safeFileStem(trackId)
        var removed = false
        val prefixFile = "${safe}_"
        cacheDir.listFiles()?.forEach { f ->
            if (f.name == "$safe.m4a" || f.name == "$safe.webm" ||
                f.name.startsWith(prefixFile) || f.name.startsWith("$safe.m4a.") || f.name.startsWith("$safe.webm.")
            ) {
                if (runCatching { f.delete() }.getOrDefault(false)) removed = true
            }
        }
        getSimpleCache()?.let { sc ->
            runCatching {
                val keyPrefix = "${trackId}_"
                sc.keys.toList()
                    .filter { it == trackId || it.startsWith(keyPrefix) }
                    .forEach { k ->
                        runCatching {
                            sc.removeResource(k)
                            removed = true
                        }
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
        val fileCount = cacheDir.listFiles()?.count { it.isFile && !it.name.endsWith(".part") && it.length() > 8 * 1024L } ?: 0
        val exo = runCatching { getSimpleCache()?.keys?.size ?: 0 }.getOrDefault(0)
        return fileCount + exo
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
