package com.axiotune.app.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.axiotune.app.BuildConfig
import com.axiotune.app.model.ReleaseInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

sealed interface UpdateCheckResult {
    data class Available(val release: ReleaseInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Error(val reason: String) : UpdateCheckResult
}

sealed interface InstallResult {
    data object Started : InstallResult
    data object PermissionRequired : InstallResult
    data class Failed(val reason: String) : InstallResult
}

/**
 * In-app updater powered by GitHub Releases with zero-rate-limit web redirect fallback,
 * ABI matching, Unknown-Apps permission routing, and cached APK reuse.
 */
class AppUpdater(private val context: Context) {
    private val http = NetworkClient.shared.newBuilder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val repo = BuildConfig.GITHUB_REPO
        val apiResult = checkViaApi(repo)
        if (apiResult != null) return@withContext apiResult
        checkViaWebRedirect(repo)
    }

    private fun checkViaApi(repo: String): UpdateCheckResult? = runCatching {
        val url = "https://api.github.com/repos/$repo/releases/latest"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "AxioTuneAndroid/${BuildConfig.VERSION_NAME}")
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@runCatching null
            val json = JSONObject(res.body?.string() ?: return@runCatching null)
            val rawTag = json.optString("tag_name").trim()
            val cleanVer = normalizeVersion(rawTag)
            if (cleanVer.isBlank()) return@runCatching null
            if (!isNewer(cleanVer, BuildConfig.VERSION_NAME)) {
                return@runCatching UpdateCheckResult.UpToDate
            }
            val assetsJson = json.optJSONArray("assets")
            val candidates = buildList {
                if (assetsJson != null) {
                    for (i in 0 until assetsJson.length()) {
                        val a = assetsJson.optJSONObject(i) ?: continue
                        val name = a.optString("name")
                        val dl = a.optString("browser_download_url")
                        if (name.endsWith(".apk", ignoreCase = true) && dl.isNotBlank()) {
                            add(name to dl)
                        }
                    }
                }
            }
            val picked = pickBestApk(candidates, repo, rawTag, cleanVer)
            UpdateCheckResult.Available(
                ReleaseInfo(
                    versionName = cleanVer,
                    tagName = rawTag,
                    notes = json.optString("body", "Bug fixes and performance improvements."),
                    apkUrl = picked.second,
                    apkName = picked.first,
                    htmlUrl = json.optString("html_url", "https://github.com/$repo/releases/tag/$rawTag")
                )
            )
        }
    }.getOrNull()

    private fun checkViaWebRedirect(repo: String): UpdateCheckResult {
        return try {
            val latestWebUrl = "https://github.com/$repo/releases/latest"
            val req = Request.Builder()
                .url(latestWebUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
                .build()
            var finalUrl = ""
            var htmlBody = ""
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    return UpdateCheckResult.Error("GitHub unreachable (HTTP ${res.code})")
                }
                finalUrl = res.request.url.toString()
                htmlBody = res.body?.string().orEmpty()
            }
            val tagRegex = Regex("""/releases/tag/([vV]?\d+(?:\.\d+)+[^/?#"'\s]*)""")
            val rawTag = tagRegex.find(finalUrl)?.groupValues?.getOrNull(1)
                ?: tagRegex.find(htmlBody)?.groupValues?.getOrNull(1)
                ?: return UpdateCheckResult.Error("No release tag found on GitHub")

            val cleanVer = normalizeVersion(rawTag)
            if (cleanVer.isBlank()) return UpdateCheckResult.Error("Invalid release version: $rawTag")
            if (!isNewer(cleanVer, BuildConfig.VERSION_NAME)) {
                return UpdateCheckResult.UpToDate
            }

            val assets = fetchExpandedAssets(repo, rawTag)
            val picked = pickBestApk(assets, repo, rawTag, cleanVer)
            UpdateCheckResult.Available(
                ReleaseInfo(
                    versionName = cleanVer,
                    tagName = rawTag,
                    notes = "AxioTune $rawTag release on GitHub.",
                    apkUrl = picked.second,
                    apkName = picked.first,
                    htmlUrl = "https://github.com/$repo/releases/tag/$rawTag"
                )
            )
        } catch (t: Throwable) {
            UpdateCheckResult.Error("Update check failed: ${t.message ?: "network error"}")
        }
    }

    private fun fetchExpandedAssets(repo: String, rawTag: String): List<Pair<String, String>> = runCatching {
        val url = "https://github.com/$repo/releases/expanded_assets/$rawTag"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@runCatching emptyList()
            val body = res.body?.string().orEmpty()
            val regex = Regex("""href="(/[^"]*/releases/download/[^"]+/([^"/?]+\.apk))"""")
            regex.findAll(body).map { m ->
                val path = m.groupValues[1]
                val name = m.groupValues[2]
                name to "https://github.com$path"
            }.toList()
        }
    }.getOrDefault(emptyList())

    private fun pickBestApk(
        candidates: List<Pair<String, String>>,
        repo: String,
        rawTag: String,
        cleanVer: String
    ): Pair<String, String> {
        val abis = Build.SUPPORTED_ABIS.map { it.lowercase() }
        val preferArm64 = abis.any { it.contains("arm64") }
        val preferArm32 = abis.any { it == "armeabi-v7a" || it == "armeabi" }

        if (candidates.isNotEmpty()) {
            val matched = when {
                preferArm64 -> candidates.firstOrNull { it.first.contains("arm64", ignoreCase = true) }
                preferArm32 -> candidates.firstOrNull { it.first.contains("armeabi-v7a", ignoreCase = true) }
                else -> null
            }
                ?: candidates.firstOrNull { it.first.contains("universal", ignoreCase = true) }
                ?: candidates.firstOrNull()
            if (matched != null) return matched
        }

        val fallbackName = when {
            preferArm64 -> "app-arm64-v8a-release.apk"
            preferArm32 -> "app-armeabi-v7a-release.apk"
            else -> "app-universal-release.apk"
        }
        return fallbackName to "https://github.com/$repo/releases/download/$rawTag/$fallbackName"
    }

    suspend fun downloadAndInstall(
        release: ReleaseInfo,
        onProgress: (Float) -> Unit
    ): InstallResult = withContext(Dispatchers.IO) {
        if (!release.apkUrl.startsWith("https://")) {
            return@withContext InstallResult.Failed("Insecure or missing APK URL")
        }
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeTag = NetworkClient.safeFileStem(release.tagName)
        val safeApk = NetworkClient.safeFileStem(release.apkName.ifBlank { "update.apk" })
        val safeName = "$safeTag-$safeApk"
        val apkFile = File(dir, safeName)

        if (!isValidApkFile(apkFile)) {
            if (apkFile.exists()) runCatching { apkFile.delete() }
            val partFile = File(dir, "$safeName.part")
            val dlError = try {
                val req = Request.Builder()
                    .url(release.apkUrl)
                    .header("User-Agent", "AxioTuneAndroid/${BuildConfig.VERSION_NAME}")
                    .build()
                http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@withContext InstallResult.Failed("Download failed (HTTP ${res.code})")
                    val body = res.body ?: return@withContext InstallResult.Failed("Empty download body")
                    val total = body.contentLength()
                    var read = 0L
                    val buf = ByteArray(16 * 1024)
                    partFile.outputStream().use { out ->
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
                    if (!isValidApkFile(partFile)) {
                        partFile.delete()
                        return@withContext InstallResult.Failed("Downloaded APK was incomplete or corrupted")
                    }
                }
                if (apkFile.exists()) apkFile.delete()
                if (!partFile.renameTo(apkFile)) {
                    partFile.copyTo(apkFile, overwrite = true)
                    partFile.delete()
                }
                null
            } catch (t: Throwable) {
                partFile.delete()
                t.message ?: "Download failed"
            }
            if (dlError != null) return@withContext InstallResult.Failed(dlError)
        } else {
            onProgress(1f)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            withContext(Dispatchers.Main) {
                runCatching {
                    val permIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        "package:${context.packageName}".toUri()
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(permIntent)
                }
            }
            return@withContext InstallResult.PermissionRequired
        }

        withContext(Dispatchers.Main) { launchInstaller(apkFile) }
    }

    private fun launchInstaller(apkFile: File): InstallResult {
        return try {
            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                val installIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                    data = uri
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                }
                context.startActivity(installIntent)
            }
            InstallResult.Started
        } catch (t: Throwable) {
            InstallResult.Failed("Couldn't open installer: ${t.message ?: "use Browser download"}")
        }
    }

    fun openUrl(url: String): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, url.toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openReleasesPage(): Boolean {
        return openUrl("https://github.com/${BuildConfig.GITHUB_REPO}/releases/latest")
    }

    private fun normalizeVersion(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V").substringBefore("-")
    }

    private fun isValidApkFile(file: File): Boolean {
        if (!file.exists() || file.length() < 500_000L) return false
        val headerOk = runCatching {
            file.inputStream().use { input ->
                val sig = ByteArray(4)
                input.read(sig) == 4 &&
                    sig[0] == 0x50.toByte() &&
                    sig[1] == 0x4B.toByte() &&
                    sig[2] == 0x03.toByte() &&
                    sig[3] == 0x04.toByte()
            }
        }.getOrDefault(false)
        if (!headerOk) return false
        val info = runCatching {
            context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        }.getOrNull() ?: return false
        return info.packageName == context.packageName
    }

    private fun isNewer(remote: String, current: String): Boolean {
        val r = normalizeVersion(remote).split(".").mapNotNull { it.toIntOrNull() }
        val c = normalizeVersion(current).split(".").mapNotNull { it.toIntOrNull() }
        val max = maxOf(r.size, c.size)
        for (i in 0 until max) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }
}
