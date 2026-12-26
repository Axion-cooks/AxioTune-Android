package com.axiotune.app.data

import android.content.Context
import com.axiotune.app.model.DownloadRecord
import com.axiotune.app.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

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
    private val http = NetworkClient.shared.newBuilder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    fun getLocalFile(trackId: String): File? {
        val record = store.getDownloads().firstOrNull { it.track.id == trackId }
        if (record != null) {
            val f = File(record.filePath)
            if (f.exists() && f.length() > 8 * 1024L) return f
        }
        return audioCache.getCachedFile(trackId)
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
        dir.mkdirs()
        val existingRecord = store.getDownloads().firstOrNull { it.track.id == track.id }
        if (existingRecord != null && File(existingRecord.filePath).let { it.exists() && it.length() > 8 * 1024L }) {
            return@withContext DownloadOutcome(existingRecord)
        }

        // Instant promote if already cached in AudioCache
        val safeId = NetworkClient.safeFileStem(track.id)
        val cachedFile = audioCache.getCachedFile(track.id)
        if (cachedFile != null) {
            val ext = cachedFile.extension.ifBlank { "m4a" }
            val outFile = File(dir, "$safeId.$ext")
            val copied = runCatching {
                cachedFile.copyTo(outFile, overwrite = true)
                outFile.length() > 8 * 1024L
            }.getOrDefault(false)
            if (copied) {
                val len = outFile.length()
                onProgress(1f, len, len)
                return@withContext DownloadOutcome(saveRecord(track, outFile))
            }
        }

        onProgress(0.01f, 0L, 0L)
        val settings = store.getSettings()
        val quality = settings.audioQuality

        // Reuse already-resolved stream URL first; otherwise resolve JioSaavn 320 kbps primary
        // (matching playback!) before falling back to YouTube Music InnerTube.
        var usedCachedStream = false
        var stream = audioCache.getCachedStream(track.id)?.takeIf {
            settings.useJioSaavnPrimary || !it.clientName.startsWith("JIO_SAAVN")
        }?.also { usedCachedStream = true }

        var lastResolveErr = ""
        if (stream == null) {
            stream = resolveFreshStream(track, settings.useJioSaavnPrimary, quality) { lastResolveErr = it }
        }
        if (stream == null) {
            return@withContext DownloadOutcome(null, lastResolveErr.ifBlank { "No downloadable stream found" })
        }

        val failedClients = mutableSetOf<String>()
        var lastErr = "Download interrupted"
        for (attempt in 1..2) {
            val activeStream = stream ?: break
            val ext = if (activeStream.mimeType.contains("webm")) "webm" else "m4a"
            val tempFile = File(dir, "$safeId.$ext.part")
            val outFile = File(dir, "$safeId.$ext")
            val origin = when {
                activeStream.clientName.startsWith("WEB_REMIX") -> "https://music.youtube.com"
                activeStream.clientName.startsWith("TVHTML5") -> "https://www.youtube.com"
                else -> ""
            }
            var httpStatus = 0
            val ok = runCatching {
                val reqBuilder = Request.Builder()
                    .url(activeStream.url)
                    .header("User-Agent", activeStream.userAgent)
                if (origin.isNotBlank()) {
                    reqBuilder.header("Origin", origin).header("Referer", "$origin/")
                }
                http.newCall(reqBuilder.build()).execute().use { res ->
                    if (!res.isSuccessful) {
                        httpStatus = res.code
                        lastErr = "HTTP ${res.code} from audio host"
                        return@use false
                    }
                    val body = res.body ?: return@use false
                    val total = body.contentLength()
                    var read = 0L
                    var lastReport = 0L
                    val buf = ByteArray(16 * 1024)
                    tempFile.outputStream().use { out ->
                        body.byteStream().use { input ->
                            while (true) {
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
                    val complete = total <= 0L || read >= total
                    if (!complete) {
                        lastErr = "Incomplete download — try again"
                        return@use false
                    }
                    tempFile.length() > 8 * 1024L
                }
            }.getOrElse { e ->
                lastErr = e.message?.take(48) ?: "Network error"
                false
            }
            if (ok) {
                if (outFile.exists()) runCatching { outFile.delete() }
                val moved = tempFile.renameTo(outFile) || runCatching {
                    tempFile.copyTo(outFile, overwrite = true)
                    tempFile.delete()
                    true
                }.getOrDefault(false)
                if (moved) {
                    val len = outFile.length()
                    onProgress(1f, len, len)
                    runCatching { lyricsClient.fetchSources(track) }
                    return@withContext DownloadOutcome(saveRecord(track, outFile))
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

    private suspend fun resolveFreshStream(
        track: Track,
        useJioSaavn: Boolean,
        quality: com.axiotune.app.model.AudioQuality,
        excludeClients: Set<String> = emptySet(),
        onError: (String) -> Unit
    ): com.axiotune.app.model.StreamResult? {
        if (useJioSaavn) {
            val saavn = runCatching { jioSaavn.resolveExactStream(track, quality) }.getOrNull()
            if (saavn != null) {
                audioCache.putCachedStream(track.id, saavn)
                return saavn
            }
        }
        val lookup = innerTube.resolveStreamDiagnostic(track.id, quality, excludeClients)
        val resolved = lookup.result
        if (resolved != null) {
            audioCache.putCachedStream(track.id, resolved)
            return resolved
        }
        onError(lookup.reason)
        return null
    }

    private fun saveRecord(track: Track, outFile: File): DownloadRecord = synchronized(downloadsLock) {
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
        val current = store.getDownloads()
        current.firstOrNull { it.track.id == trackId }?.let {
            runCatching { File(it.filePath).delete() }
        }
        val next = current.filterNot { it.track.id == trackId }
        store.saveDownloads(next)
        next
    }
}
