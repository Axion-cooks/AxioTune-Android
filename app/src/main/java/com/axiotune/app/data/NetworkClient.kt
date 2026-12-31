package com.axiotune.app.data

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Shared OkHttp client & safe helpers so all API/lyrics/download clients
 * reuse one connection pool, thread pool, and DNS cache instead of spawning 6 separate pools.
 */
object NetworkClient {
    val shared: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            // Keep callTimeout unlimited on the shared base pool so ExoPlayer audio streams
            // deriving via newBuilder() are NEVER killed mid-song! API clients set their own callTimeout.
            .callTimeout(0, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * Executes an OkHttp request in a coroutine that cancels the underlying socket immediately
     * when the coroutine or `withTimeoutOrNull` cancels.
     */
    suspend fun executeCancellable(client: OkHttpClient, request: Request): Response =
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation {
                runCatching { call.cancel() }
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    if (cont.isActive) {
                        cont.resume(response)
                    } else {
                        response.close()
                    }
                }
            })
        }

    /**
     * Converts any track/asset ID into a strict filesystem-safe filename stem,
     * preventing path traversal (`..`, `.`, `/`, `\`) or illegal characters on disk.
     */
    fun safeFileStem(raw: String): String {
        val trimmed = raw.trim()
        val cleaned = trimmed.replace(Regex("[^A-Za-z0-9._-]"), "_")
        // Keep exact lossless stem when already safe (preserves existing YT downloads without collisions)
        if (cleaned == trimmed &&
            cleaned.isNotBlank() &&
            cleaned != "." &&
            !cleaned.contains("..") &&
            cleaned.length <= 80
        ) {
            return cleaned
        }
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .take(16)
            .joinToString("") { "%02x".format(it) }
        return "id_$hash"
    }

    /**
     * Returns true if the file starts with a valid MP4/M4A (`ftyp`) or WebM/EBML audio header.
     */
    fun hasValidAudioContainerHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 16L) return false
        return runCatching {
            file.inputStream().use { input ->
                val hdr = ByteArray(12)
                val n = input.read(hdr)
                if (n < 8) return@use false
                val isMp4 = hdr[4] == 'f'.code.toByte() &&
                    hdr[5] == 't'.code.toByte() &&
                    hdr[6] == 'y'.code.toByte() &&
                    hdr[7] == 'p'.code.toByte()
                val isEbml = hdr[0] == 0x1A.toByte() &&
                    hdr[1] == 0x45.toByte() &&
                    hdr[2] == 0xDF.toByte() &&
                    hdr[3] == 0xA3.toByte()
                val isId3 = hdr[0] == 'I'.code.toByte() &&
                    hdr[1] == 'D'.code.toByte() &&
                    hdr[2] == '3'.code.toByte()
                val isMp3Sync = hdr[0] == 0xFF.toByte() && (hdr[1].toInt() and 0xE0) == 0xE0
                val isOgg = hdr[0] == 'O'.code.toByte() &&
                    hdr[1] == 'g'.code.toByte() &&
                    hdr[2] == 'g'.code.toByte() &&
                    hdr[3] == 'S'.code.toByte()
                isMp4 || isEbml || isId3 || isMp3Sync || isOgg
            }
        }.getOrDefault(false)
    }
}

/**
 * Android's `org.json.JSONObject.optString()` returns literal `"null"` for JSON `null` values.
 * This helper safely treats missing keys, JSON `null`, and literal `"null"` as [fallback].
 */
fun JSONObject.optNonNullString(key: String, fallback: String = ""): String {
    if (!has(key) || isNull(key)) return fallback
    val v = optString(key, fallback)
    return if (v == "null") fallback else v
}
