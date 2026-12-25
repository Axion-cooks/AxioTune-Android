package com.axiotune.app.data

import okhttp3.OkHttpClient
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttp client & safe cache-key helpers so all API/lyrics/download clients
 * reuse one connection pool, thread pool, and DNS cache instead of spawning 6 separate pools.
 */
object NetworkClient {
    val shared: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * Converts any track/asset ID into a strict filesystem-safe filename stem,
     * preventing path traversal (`..`, `/`, `\`) or illegal characters on disk.
     */
    fun safeFileStem(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^A-Za-z0-9._-]"), "_")
        if (cleaned.isNotBlank() && !cleaned.contains("..") && cleaned.length <= 80) {
            return cleaned
        }
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .take(16)
            .joinToString("") { "%02x".format(it) }
        return "id_$hash"
    }
}
