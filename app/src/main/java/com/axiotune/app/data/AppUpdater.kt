package com.axiotune.app.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.axiotune.app.BuildConfig
import com.axiotune.app.model.ReleaseInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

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
 * trusted-host enforcement, signing-certificate & versionCode verification, ABI matching,
 * Unknown-Apps permission routing, and stale-APK pruning.
 */
class AppUpdater(private val context: Context) {
    private val http = NetworkClient.shared.newBuilder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    private fun isTrustedUpdateUrl(url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase().orEmpty()
        return host == "github.com" ||
            host == "objects.githubusercontent.com" ||
            host == "release-assets.githubusercontent.com" ||
            host.endsWith(".githubusercontent.com")
    }

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val repo = BuildConfig.GITHUB_REPO
        val apiResult = checkViaApi(repo)
        if (apiResult != null) return@withContext apiResult
        checkViaWebRedirect(repo)
    }

    private fun checkViaApi(repo: String): UpdateCheckResult? = try {
        val url = "https://api.github.com/repos/$repo/releases/latest"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "AxioTuneAndroid/${BuildConfig.VERSION_NAME}")
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            val json = JSONObject(res.body?.string() ?: return null)
            val rawTag = json.optNonNullString("tag_name").trim()
            val cleanVer = normalizeVersion(rawTag)
            if (cleanVer.isBlank()) return null
            if (!isNewer(cleanVer, BuildConfig.VERSION_NAME)) {
                return UpdateCheckResult.UpToDate
            }
            val assetsJson = json.optJSONArray("assets")
            val candidates = buildList {
                if (assetsJson != null) {
                    for (i in 0 until assetsJson.length()) {
                        val a = assetsJson.optJSONObject(i) ?: continue
                        val name = a.optNonNullString("name")
                        val dl = a.optNonNullString("browser_download_url")
                        if (name.endsWith(".apk", ignoreCase = true) && isTrustedUpdateUrl(dl)) {
                            add(name to dl)
                        }
                    }
                }
            }
            val picked = pickBestApk(candidates, repo, rawTag)
            val encTag = URLEncoder.encode(rawTag, "UTF-8")
            UpdateCheckResult.Available(
                ReleaseInfo(
                    versionName = cleanVer,
                    tagName = rawTag,
                    notes = json.optNonNullString("body", "Bug fixes and performance improvements."),
                    apkUrl = picked.second,
                    apkName = picked.first,
                    htmlUrl = json.optNonNullString("html_url", "https://github.com/$repo/releases/tag/$encTag")
                )
            )
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Throwable) {
        null
    }

    private fun checkViaWebRedirect(repo: String): UpdateCheckResult {
        return try {
            val latestWebUrl = "https://github.com/$repo/releases/latest"
            val req = Request.Builder()
                .url(latestWebUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
                .build()
            val finalUrl: String
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    return UpdateCheckResult.Error("GitHub unreachable (HTTP ${res.code})")
                }
                finalUrl = res.request.url.toString()
            }
            // Only trust the HTTP redirect destination URL (not arbitrary HTML body content).
            val tagRegex = Regex("""/releases/tag/([vV]?\d+(?:\.\d+)+[^/?#"'\s]*)""")
            val rawTag = tagRegex.find(finalUrl)?.groupValues?.getOrNull(1)
                ?: return UpdateCheckResult.Error("No release tag found on GitHub")

            val cleanVer = normalizeVersion(rawTag)
            if (cleanVer.isBlank()) return UpdateCheckResult.Error("Invalid release version: $rawTag")
            if (!isNewer(cleanVer, BuildConfig.VERSION_NAME)) {
                return UpdateCheckResult.UpToDate
            }

            val assets = fetchExpandedAssets(repo, rawTag)
            val picked = pickBestApk(assets, repo, rawTag)
            val encTag = URLEncoder.encode(rawTag, "UTF-8")
            UpdateCheckResult.Available(
                ReleaseInfo(
                    versionName = cleanVer,
                    tagName = rawTag,
                    notes = "AxioTune $rawTag release on GitHub.",
                    apkUrl = picked.second,
                    apkName = picked.first,
                    htmlUrl = "https://github.com/$repo/releases/tag/$encTag"
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            UpdateCheckResult.Error("Update check failed: ${t.message ?: "network error"}")
        }
    }

    private fun fetchExpandedAssets(repo: String, rawTag: String): List<Pair<String, String>> = try {
        val encTag = URLEncoder.encode(rawTag, "UTF-8")
        val url = "https://github.com/$repo/releases/expanded_assets/$encTag"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return emptyList()
            val body = res.body?.string().orEmpty()
            val regex = Regex("""href="(/[^"]*/releases/download/[^"]+/([^"/?]+\.apk))"""")
            regex.findAll(body).mapNotNull { m ->
                val path = m.groupValues[1]
                val name = m.groupValues[2]
                val full = "https://github.com$path"
                if (isTrustedUpdateUrl(full)) name to full else null
            }.toList()
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Throwable) {
        emptyList()
    }

    private fun pickBestApk(
        candidates: List<Pair<String, String>>,
        repo: String,
        rawTag: String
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
        val encTag = URLEncoder.encode(rawTag, "UTF-8")
        return fallbackName to "https://github.com/$repo/releases/download/$encTag/$fallbackName"
    }

    suspend fun downloadAndInstall(
        release: ReleaseInfo,
        onProgress: (Float) -> Unit
    ): InstallResult = withContext(Dispatchers.IO) {
        if (!isTrustedUpdateUrl(release.apkUrl)) {
            return@withContext InstallResult.Failed("Untrusted or insecure APK URL")
        }
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeTag = NetworkClient.safeFileStem(release.tagName)
        val safeApk = NetworkClient.safeFileStem(release.apkName.ifBlank { "update.apk" })
        val safeName = "$safeTag-$safeApk"
        val apkFile = File(dir, safeName)

        if (!isValidApkFile(apkFile)) {
            if (apkFile.exists()) runCatching { apkFile.delete() }
            val partFile = File(dir, "$safeName.${System.nanoTime()}.part")
            val dlError = try {
                val req = Request.Builder()
                    .url(release.apkUrl)
                    .header("User-Agent", "AxioTuneAndroid/${BuildConfig.VERSION_NAME}")
                    .build()
                val res = NetworkClient.executeCancellable(http, req)
                res.use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext InstallResult.Failed("Download failed (HTTP ${resp.code})")
                    }
                    if (!isTrustedUpdateUrl(resp.request.url.toString())) {
                        return@withContext InstallResult.Failed("Update redirected to an untrusted host")
                    }
                    val body = resp.body ?: return@withContext InstallResult.Failed("Empty download body")
                    val total = body.contentLength()
                    var read = 0L
                    val buf = ByteArray(16 * 1024)
                    partFile.outputStream().use { out ->
                        body.byteStream().use { input ->
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = input.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                read += n
                                if (total > 0) onProgress((read.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                    if (!isValidApkFile(partFile)) {
                        runCatching { partFile.delete() }
                        return@withContext InstallResult.Failed("Downloaded APK failed integrity or signature check")
                    }
                }
                if (apkFile.exists()) runCatching { apkFile.delete() }
                if (!partFile.renameTo(apkFile)) {
                    partFile.copyTo(apkFile, overwrite = true)
                    runCatching { partFile.delete() }
                }
                // Prune older cached APKs and stale .part files
                dir.listFiles()?.forEach { f ->
                    if (f.absolutePath != apkFile.absolutePath) runCatching { f.delete() }
                }
                null
            } catch (ce: CancellationException) {
                runCatching { partFile.delete() }
                throw ce
            } catch (t: Throwable) {
                runCatching { partFile.delete() }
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
            context.startActivity(intent)
            InstallResult.Started
        } catch (_: ActivityNotFoundException) {
            InstallResult.Failed("No package installer available — use Browser download")
        } catch (t: Throwable) {
            InstallResult.Failed("Couldn't open installer: ${t.message ?: "use Browser download"}")
        }
    }

    fun openUrl(url: String): Boolean {
        val clean = url.trim()
        if (!clean.startsWith("https://") && !clean.startsWith("http://")) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, clean.toUri())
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

    @Suppress("DEPRECATION")
    private fun extractSignerSha256(pkgInfo: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
            else signingInfo.signingCertificateHistory
        } else {
            pkgInfo.signatures
        } ?: return emptySet()
        return sigs.mapNotNull { sig ->
            runCatching {
                MessageDigest.getInstance("SHA-256")
                    .digest(sig.toByteArray())
                    .joinToString("") { "%02x".format(it) }
            }.getOrNull()
        }.toSet()
    }

    @Suppress("DEPRECATION")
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
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val archiveInfo = runCatching {
            context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
        }.getOrNull() ?: return false
        if (archiveInfo.packageName != context.packageName) return false

        val archiveVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archiveInfo.longVersionCode
        } else {
            archiveInfo.versionCode.toLong()
        }
        if (archiveVersionCode < BuildConfig.VERSION_CODE.toLong()) return false

        val currentInfo = runCatching {
            context.packageManager.getPackageInfo(context.packageName, flags)
        }.getOrNull() ?: return false
        val installedSigners = extractSignerSha256(currentInfo)
        val archiveSigners = extractSignerSha256(archiveInfo)
        if (installedSigners.isEmpty() || archiveSigners.isEmpty()) return false
        return installedSigners.intersect(archiveSigners).isNotEmpty()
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
