package com.axiotune.app.model

enum class AppTab(val label: String) {
    HOME("Home"),
    EXPLORE("Explore"),
    LIBRARY("Library"),
    SEARCH("Search")
}

enum class PlayerStyle(val label: String, val subtitle: String) {
    CLASSIC("Classic", "BitChord ambient seamless"),
    POSTER("Poster", "Bold editorial typography")
}

enum class RepeatMode { OFF, ALL, ONE }

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val coverUrl: String,
    val durationMs: Long = 0L,
    val isOffline: Boolean = false
)

data class LyricWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val spaceAfter: Boolean = true
)

data class LyricLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val isInstrumental: Boolean = false
)

data class LyricSource(
    val name: String,
    val type: String, // word_synced | line_synced | plain_text
    val lines: List<LyricLine> = emptyList(),
    val plainText: String = ""
)

data class StreamResult(
    val url: String,
    val userAgent: String,
    val mimeType: String,
    val bitrateKbps: Int
)

data class DownloadRecord(
    val track: Track,
    val filePath: String,
    val sizeBytes: Long,
    val downloadedAtMs: Long
)

data class ReleaseInfo(
    val versionName: String,
    val tagName: String,
    val notes: String,
    val apkUrl: String,
    val apkName: String,
    val htmlUrl: String
)

data class MoodTile(
    val name: String,
    val query: String,
    val colorHex: Long
)
