package com.axiotune.app.data

import android.content.Context
import com.axiotune.app.model.AudioQuality
import com.axiotune.app.model.DownloadRecord
import com.axiotune.app.model.StreamResult
import com.axiotune.app.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

data class DownloadOutcome(
    val record: DownloadRecord?,
    val error: String = ""
)

class OfflineDownloadManager(
    context: Context,
    private val store: AppStore,
    private val innerTube: InnerTubeClient,
    private val jioSaavn: JioSaavnClient,
    private val lyricsClient: LyricsClient,
    private val audioCache: AudioCache
) {
    private val dir = File(context.filesDir, "downloads").apply { mkdirs() }
    private val downloadsLock = Any()
    private val trackMutexes = ConcurrentHashMap<String, Mutex>()
    // Tracks delete generation per trackId so an in-flight download deleted mid-write cannot resurrect itself
    private val deleteGenerations = ConcurrentHashMap<String, Long>()
    private val lyricsPrefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val http = NetworkClient.shared.newBuilder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(180, TimeUnit.SECONDS)
        .build()

    private fun mutexFor(trackId: String): Mutex = trackMutexes.computeIfAbsent(trackId) { Mutex() }

    fun getLocalFile(trackId: String, requiredQuality: AudioQuality? = null): File? {
        val record = store.getDownloads().firstOrNull { it.track.id == trackId }
        if (record != null) {
            val f = File(record.filePath)
            if (f.exists() && f.length() > 8 * 1024L) return f
        }
        return audioCache.getCachedFile(trackId, requiredQuality)
    }

    fun isPermanentDownload(trackId: String): Boolean {
        val record = store.getDownloads().firstOrNull { it.track.id == trackId } ?: return false
        val f = File(record.filePath)
        return f.exists() && f.length() > 8 * 1024L
    }

    suspend fun downloadTrack(
        track: Track,
        onProgress: (progress: Float, bytesRead: Long, totalBytes: Long) -> Unit
    ): DownloadOutcome = withContext(Dispatchers.IO) {
        val startGen = deleteGenerations[track.id] ?: 0L
        mutexFor(track.id).withLock {
            if ((deleteGenerations[track.id] ?: 0L) != startGen) {
                return@withLock DownloadOutcome(null, "Download cancelled")
            }
            dir.mkdirs()
            val existingRecord = store.getDownloads().firstOrNull { it.track.id == track.id }
            if (existingRecord != null && File(existingRecord.filePath).let { it.exists() && it.length() > 8 * 1024L }) {
                return@withLock DownloadOutcome(existingRecord)
            }

            val settings = store.getSettings()
            val quality = settings.audioQuality

            // Instant promote if already cached in AudioCache at the requested (or higher) quality
            val safeId = NetworkClient.safeFileStem(track.id)
            val cachedFile = audioCache.getCachedFile(track.id, quality)
            if (cachedFile != null) {
                val ext = cachedFile.extension.ifBlank { "m4a" }
                val outFile = File(dir, "$safeId.$ext")
                val copied = runCatching {
                    cachedFile.copyTo(outFile, overwrite = true)
                    outFile.length() > 8 * 1024L && NetworkClient.hasValidAudioContainerHeader(outFile)
                }.getOrDefault(false)
                if (copied) {
                    val saved = saveRecordIfCurrent(track, outFile, startGen)
                    if (saved == null) {
                        runCatching { outFile.delete() }
                        return@withLock DownloadOutcome(null, "Download cancelled")
                    }
                    val len = outFile.length()
                    onProgress(1f, len, len)
                    prefetchLyricsAsync(track)
                    return@withLock DownloadOutcome(saved)
                }
            }

            onProgress(0.01f, 0L, 0L)

            // Reuse already-resolved stream URL for the SAME quality first
            var usedCachedStream = false
            var stream = audioCache.getCachedStream(track.id, quality)?.takeIf {
                settings.useJioSaavnPrimary || !it.clientName.startsWith("JIO_SAAVN")
            }?.also { usedCachedStream = true }

            var lastResolveErr = ""
            if (stream == null) {
                stream = resolveFreshStream(track, settings.useJioSaavnPrimary, quality) { lastResolveErr = it }
            }
            if (stream == null) {
                return@withLock DownloadOutcome(null, lastResolveErr.ifBlank { "No downloadable stream found" })
            }

            val failedClients = mutableSetOf<String>()
            var lastErr = "Download interrupted"
            for (attempt in 1..2) {
                coroutineContext.ensureActive()
                val activeStream = stream ?: break
                val ext = if (activeStream.mimeType.contains("webm")) "webm" else "m4a"
                val tempFile = File(dir, "$safeId.${System.nanoTime()}.$ext.part")
                val outFile = File(dir, "$safeId.$ext")
                val origin = when {
                    activeStream.clientName.startsWith("WEB_REMIX") -> "https://music.youtube.com"
                    activeStream.clientName.startsWith("TVHTML5") -> "https://www.youtube.com"
                    else -> ""
                }
                var httpStatus = 0
                val ok = try {
                    val reqBuilder = Request.Builder()
                        .url(activeStream.url)
                        .header("User-Agent", activeStream.userAgent)
                    if (origin.isNotBlank()) {
                        reqBuilder.header("Origin", origin).header("Referer", "$origin/")
                    }
                    val res = NetworkClient.executeCancellable(http, reqBuilder.build())
                    res.use { resp ->
                        if (!resp.isSuccessful) {
                            httpStatus = resp.code
                            lastErr = "HTTP ${resp.code} from audio host"
                            return@use false
                        }
                        val body = resp.body ?: return@use false
                        val total = body.contentLength()
                        var read = 0L
                        var lastReport = 0L
                        val buf = ByteArray(16 * 1024)
                        tempFile.outputStream().use { out ->
                            body.byteStream().use { input ->
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val n = input.read(buf)
                                    if (n <= 0) break
                                    out.write(buf, 0, n)
                                    read += n
                                    if (total > 0L) {
                                        val now = System.currentTimeMillis()
                                        if (now - lastReport >= 100L || read == total) {
                                            lastReport = now
                                            onProgress((read.toFloat() / total).coerceIn(0.01f, 1f), read, total)
                                        }
                                    } else {
                                        val now = System.currentTimeMillis()
                                        if (now - lastReport >= 150L) {
                                            lastReport = now
                                            onProgress(0.15f, read, 0L)
                                        }
                                    }
                                }
                            }
                        }
                        val minBytes = if (total <= 0L) 32L * 1024L else 8L * 1024L
                        val complete = read >= minBytes &&
                            (total <= 0L || read >= total) &&
                            NetworkClient.hasValidAudioContainerHeader(tempFile)
                        if (!complete) {
                            lastErr = if (total > 0L && read < total) {
                                "Incomplete download — try again"
                            } else {
                                "Invalid audio file received"
                            }
                            return@use false
                        }
                        true
                    }
                } catch (ce: CancellationException) {
                    runCatching { tempFile.delete() }
                    throw ce
                } catch (e: Throwable) {
                    lastErr = e.message?.take(48) ?: "Network error"
                    false
                }

                if (ok) {
                    if ((deleteGenerations[track.id] ?: 0L) != startGen) {
                        runCatching { tempFile.delete() }
                        return@withLock DownloadOutcome(null, "Download cancelled")
                    }
                    if (outFile.exists()) runCatching { outFile.delete() }
                    val moved = tempFile.renameTo(outFile) || runCatching {
                        tempFile.copyTo(outFile, overwrite = true)
                        tempFile.delete()
                        true
                    }.getOrDefault(false)
                    if (moved) {
                        val saved = saveRecordIfCurrent(track, outFile, startGen)
                        if (saved == null) {
                            runCatching { outFile.delete() }
                            return@withLock DownloadOutcome(null, "Download cancelled")
                        }
                        val len = outFile.length()
                        onProgress(1f, len, len)
                        // Prefetch lyrics in background so slow lyrics servers never stall download completion!
                        prefetchLyricsAsync(track)
                        return@withLock DownloadOutcome(saved)
                    }
                    lastErr = "Failed to save downloaded file"
                }
                runCatching { tempFile.delete() }

                // On terminal HTTP status (401/403/404/410), invalidate stale URL & try fresh fallback once
                if (httpStatus in intArrayOf(401, 403, 404, 410) && attempt == 1) {
                    if (usedCachedStream) audioCache.invalidateStream(track.id)
                    failedClients.add(activeStream.clientName)
                    usedCachedStream = false
                    stream = resolveFreshStream(
                        track = track,
                        useJioSaavn = settings.useJioSaavnPrimary && failedClients.none { it.startsWith("JIO_SAAVN") },
                        quality = quality,
                        excludeClients = failedClients
                    ) { lastErr = it }
                    if (stream == null) break
                } else if (httpStatus in intArrayOf(401, 403, 404, 410)) {
                    break
                }
            }
            DownloadOutcome(null, lastErr)
        }
    }

    private fun prefetchLyricsAsync(track: Track) {
        lyricsPrefetchScope.launch {
            runCatching { lyricsClient.fetchSources(track) }
        }
    }

    private suspend fun resolveFreshStream(
        track: Track,
        useJioSaavn: Boolean,
        quality: AudioQuality,
        excludeClients: Set<String> = emptySet(),
        onError: (String) -> Unit
    ): StreamResult? {
        if (useJioSaavn) {
            val saavn = runCatching { jioSaavn.resolveExactStream(track, quality) }.getOrNull()
            if (saavn != null) {
                audioCache.putCachedStream(track.id, quality, saavn)
                return saavn
            }
        }
        val lookup = innerTube.resolveStreamDiagnostic(track.id, quality, excludeClients)
        val resolved = lookup.result
        if (resolved != null) {
            audioCache.putCachedStream(track.id, quality, resolved)
            return resolved
        }
        onError(lookup.reason)
        return null
    }

    private fun saveRecordIfCurrent(track: Track, outFile: File, expectedGen: Long): DownloadRecord? =
        synchronized(downloadsLock) {
            if ((deleteGenerations[track.id] ?: 0L) != expectedGen) return@synchronized null
            val record = DownloadRecord(
                track = track.copy(isOffline = true),
                filePath = outFile.absolutePath,
                sizeBytes = outFile.length(),
                downloadedAtMs = System.currentTimeMillis()
            )
            // Put newest download at the TOP of Library -> Offline
            val updated = listOf(record) + store.getDownloads().filterNot { it.track.id == track.id }
            store.saveDownloads(updated)
            record
        }

    fun deleteDownload(trackId: String): List<DownloadRecord> = synchronized(downloadsLock) {
        deleteGenerations[trackId] = (deleteGenerations[trackId] ?: 0L) + 1L
        val current = store.getDownloads()
        current.firstOrNull { it.track.id == trackId }?.let {
            runCatching { File(it.filePath).delete() }
        }
        val next = current.filterNot { it.track.id == trackId }
        store.saveDownloads(next)
        next
    }
}
