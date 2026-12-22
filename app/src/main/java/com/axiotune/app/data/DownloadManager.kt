package com.axiotune.app.data

import android.content.Context
import com.axiotune.app.model.DownloadRecord
import com.axiotune.app.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

class OfflineDownloadManager(
    context: Context,
    private val store: AppStore,
    private val innerTube: InnerTubeClient,
    private val lyricsClient: LyricsClient
) {
    private val dir = File(context.filesDir, "downloads").apply { mkdirs() }
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun getLocalFile(trackId: String): File? {
        val record = store.getDownloads().firstOrNull { it.track.id == trackId } ?: return null
        val f = File(record.filePath)
        return f.takeIf { it.exists() && it.length() > 1024L }
    }

    suspend fun downloadTrack(
        track: Track,
        onProgress: (Float) -> Unit
    ): DownloadRecord? = withContext(Dispatchers.IO) {
        val existing = getLocalFile(track.id)
        if (existing != null) {
            return@withContext store.getDownloads().firstOrNull { it.track.id == track.id }
        }
        val stream = innerTube.resolveStream(track.id) ?: return@withContext null
        val ext = if (stream.mimeType.contains("webm")) "webm" else "m4a"
        val outFile = File(dir, "${track.id}.$ext")
        val ok = runCatching {
            val req = Request.Builder()
                .url(stream.url)
                .header("User-Agent", stream.userAgent)
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching false
                val body = res.body ?: return@runCatching false
                val total = body.contentLength()
                var read = 0L
                val buf = ByteArray(16 * 1024)
                outFile.outputStream().use { out ->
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
                outFile.length() > 1024L
            }
        }.getOrDefault(false)

        if (!ok) {
            runCatching { outFile.delete() }
            return@withContext null
        }

        // Cache lyrics offline alongside audio
        runCatching { lyricsClient.fetchSources(track) }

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

    fun deleteDownload(trackId: String): List<DownloadRecord> {
        val current = store.getDownloads()
        current.firstOrNull { it.track.id == trackId }?.let {
            runCatching { File(it.filePath).delete() }
        }
        val next = current.filterNot { it.track.id == trackId }
        store.saveDownloads(next)
        return next
    }
}
