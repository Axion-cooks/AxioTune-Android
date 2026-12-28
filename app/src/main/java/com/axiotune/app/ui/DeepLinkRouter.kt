package com.axiotune.app.ui

import android.net.Uri

sealed class DeepLinkTarget {
    data class Song(val videoId: String) : DeepLinkTarget()
    data class Playlist(val playlistId: String) : DeepLinkTarget()
    data class Album(val browseId: String) : DeepLinkTarget()
    data class Artist(val browseId: String) : DeepLinkTarget()
}

object DeepLinkRouter {
    private val VIDEO_ID_RE = Regex("^[A-Za-z0-9_-]{11}$")
    private val ALLOWED_HOSTS = setOf(
        "music.youtube.com",
        "www.youtube.com",
        "youtube.com",
        "m.youtube.com",
        "youtu.be"
    )

    fun parse(uri: Uri?): DeepLinkTarget? {
        if (uri == null) return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null
        val host = uri.host?.lowercase() ?: return null
        if (host !in ALLOWED_HOSTS) return null

        val path = uri.path.orEmpty()
        if (host == "youtu.be") {
            val id = path.trim('/').substringBefore('/').trim()
            return if (VIDEO_ID_RE.matches(id)) DeepLinkTarget.Song(id) else null
        }

        val vParam = uri.getQueryParameter("v")?.trim().orEmpty()
        if (VIDEO_ID_RE.matches(vParam)) return DeepLinkTarget.Song(vParam)

        val listParam = uri.getQueryParameter("list")?.trim().orEmpty()
        if (path.startsWith("/playlist") && listParam.isNotBlank()) {
            val normalized = if (listParam.startsWith("VL")) listParam else "VL$listParam"
            return DeepLinkTarget.Playlist(normalized)
        }

        if (path.startsWith("/browse/")) {
            val browseId = path.removePrefix("/browse/").substringBefore('/').trim()
            if (browseId.startsWith("MPREb_")) return DeepLinkTarget.Album(browseId)
            if (browseId.startsWith("UC")) return DeepLinkTarget.Artist(browseId)
            if (browseId.startsWith("VL")) return DeepLinkTarget.Playlist(browseId)
        }

        if (path.startsWith("/channel/")) {
            val channelId = path.removePrefix("/channel/").substringBefore('/').trim()
            if (channelId.startsWith("UC")) return DeepLinkTarget.Artist(channelId)
        }

        if (path.startsWith("/shorts/")) {
            val id = path.removePrefix("/shorts/").substringBefore('/').trim()
            if (VIDEO_ID_RE.matches(id)) return DeepLinkTarget.Song(id)
        }

        return null
    }
}
