package com.axiotune.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.axiotune.app.BuildConfig
import com.axiotune.app.model.ReleaseInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * In-app updater powered by GitHub Releases (no Play Store required).
 */
class AppUpdater(private val context: Context) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun checkForUpdate(): ReleaseInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "AxioTuneAndroid/${BuildConfig.VERSION_NAME}")
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching null
                val json = JSONObject(res.body?.string() ?: return@runCatching null)
                val tag = json.optString("tag_name").removePrefix("v").trim()
                if (tag.isBlank() || !isNewer(tag, BuildConfig.VERSION_NAME)) return@runCatching null
                val assets = json.optJSONArray("assets")
                var apkUrl = ""
                var apkName = "AxioTune-$tag.apk"
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val name = a.optString("name")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = a.optString("browser_download_url")
                            apkName = name
                            if (name.contains("arm64", ignoreCase = true)) break
                        }
                    }
                }
                ReleaseInfo(
                    versionName = tag,
                    tagName = json.optString("tag_name"),
                    notes = json.optString("body", "Bug fixes and performance improvements."),
                    apkUrl = apkUrl,
                    apkName = apkName,
                    htmlUrl = json.optString("html_url")
                )
            }
        }.getOrNull()
    }

    suspend fun downloadAndInstall(
        release: ReleaseInfo,
        onProgress: (Float) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        if (release.apkUrl.isBlank()) return@withContext false
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val apkFile = File(dir, release.apkName)
        val ok = runCatching {
            val req = Request.Builder().url(release.apkUrl).build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching false
                val body = res.body ?: return@runCatching false
                val total = body.contentLength()
                var read = 0L
                val buf = ByteArray(16 * 1024)
                apkFile.outputStream().use { out ->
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
                true
            }
        }.getOrDefault(false)
        if (ok) {
            withContext(Dispatchers.Main) { launchInstaller(apkFile) }
        }
        ok
    }

    private fun launchInstaller(apkFile: File) {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun isNewer(remote: String, current: String): Boolean {
        val r = remote.split(".").mapNotNull { it.toIntOrNull() }
        val c = current.split(".").mapNotNull { it.toIntOrNull() }
        val max = maxOf(r.size, c.size)
        for (i in 0 until max) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }
}
