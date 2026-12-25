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
        onProgress: (Float) -> Unit
    ): DownloadOutcome = withContext(Dispatchers.IO) {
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
                onProgress(1f)
                return@withContext DownloadOutcome(saveRecord(track, outFile))
            }
        }

        val lookup = innerTube.resolveStreamDiagnostic(track.id)
        val stream = lookup.result ?: return@withContext DownloadOutcome(null, lookup.reason)
        val ext = if (stream.mimeType.contains("webm")) "webm" else "m4a"
        val tempFile = File(dir, "$safeId.$ext.part")
        val outFile = File(dir, "$safeId.$ext")

        var lastErr = "Download interrupted"
        for (attempt in 1..2) {
            val ok = runCatching {
                val req = Request.Builder()
                    .url(stream.url)
                    .header("User-Agent", stream.userAgent)
                    .build()
                http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) {
                        lastErr = "HTTP ${res.code} from audio host"
                        return@use false
                    }
                    val body = res.body ?: return@use false
                    val total = body.contentLength()
                    var read = 0L
                    val buf = ByteArray(16 * 1024)
                    tempFile.outputStream().use { out ->
                        body.byteStream().use { input ->
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                read += n
                                if (total > 0) onProgress((read.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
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
                    runCatching { lyricsClient.fetchSources(track) }
                    return@withContext DownloadOutcome(saveRecord(track, outFile))
                }
                lastErr = "Failed to save downloaded file"
            }
            runCatching { tempFile.delete() }
        }
        DownloadOutcome(null, lastErr)
    }

    private fun saveRecord(track: Track, outFile: File): DownloadRecord = synchronized(downloadsLock) {
        val record = DownloadRecord(
            track = track.copy(isOffline = true),
            filePath = outFile.absolutePath,
            sizeBytes = outFile.length(),
            downloadedAtMs = System.currentTimeMillis()
        )
        val updated = store.getDownloads().filterNot { it.track.id == track.id } + record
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
