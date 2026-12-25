package com.axiotune.app.model

enum class AppTab(val label: String) {
    HOME("Home"),
    EXPLORE("Explore"),
    LIBRARY("Library"),
    SEARCH("Search")
}

/**
 * All requested player themes (Deck intentionally excluded per user request).
 */
enum class PlayerStyle(val label: String, val subtitle: String) {
    MAIN("AxioTune", "3D cover flow, glass dock & synced lyrics"),
    APPLE_MUSIC("Apple Music Player", "Ambient cover & Apple Music layout"),
    DOTS("Dots", "Interactive 3D dot-matrix cover"),
    POSTER("Poster", "Bold printed poster, 2-color palette"),
    LYRICS_POSTER("Lyrics Poster", "Poster theme with big word-by-word lyrics"),
    HORIZON("Horizon", "Sunset waveform horizon scrubber"),
    STAGE_3D("3D Stage", "Tilting cover, spinning vinyl & drum lyrics")
}

enum class AudioQuality(val label: String, val maxBitrateBps: Int) {
    LOW("Low (64 kbps)", 80_000),
    NORMAL("Normal (128 kbps)", 140_000),
    HIGH("High (160 kbps)", 200_000),
    MAX("Best Available", Int.MAX_VALUE)
}

enum class RepeatMode { OFF, ALL, ONE }

/** Glass style presets adapted from ArtefactApp/Artefact (`Style.kt`). */
enum class GlassPreset(
    val label: String,
    val blur: Float,
    val tint: Float,
    val saturation: Float,
    val highlight: Float
) {
    DEFAULT("Default", blur = 1.0f, tint = 1.0f, saturation = 1.55f, highlight = 1.0f),
    FROSTED("Frosted", blur = 2.4f, tint = 1.65f, saturation = 1.35f, highlight = 1.15f),
    CRYSTAL("Crystal", blur = 0.45f, tint = 0.68f, saturation = 1.85f, highlight = 1.45f),
    SIMPLE("Simple", blur = 0f, tint = 1.45f, saturation = 1.0f, highlight = 0.55f)
}

/** Spring/animation presets adapted from ArtefactApp/Artefact (`Motion.kt`). */
enum class MotionPreset(
    val label: String,
    val dampingScale: Float,
    val stiffnessScale: Float,
    val durationScale: Float
) {
    CALM("Calm", dampingScale = 1.25f, stiffnessScale = 0.78f, durationScale = 1.18f),
    BALANCED("Balanced", dampingScale = 1.0f, stiffnessScale = 1.0f, durationScale = 1.0f),
    SNAPPY("Snappy", dampingScale = 0.92f, stiffnessScale = 1.38f, durationScale = 0.78f),
    JELLY("Jelly", dampingScale = 0.62f, stiffnessScale = 0.92f, durationScale = 1.05f)
}

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val coverUrl: String,
    val durationMs: Long = 0L,
    val isOffline: Boolean = false
)

data class ArtistItem(
    val name: String,
    val avatarUrl: String,
    val browseId: String = ""
)

data class LocalPlaylist(
    val id: String,
    val name: String,
    val trackIds: List<String> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis(),
    val coverUrl: String = "",
    val subtitle: String = "",
    val isRemote: Boolean = false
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
    val bitrateKbps: Int,
    val clientName: String = ""
)

data class AccountProfile(
    val name: String = "",
    val email: String = "",
    val avatarUrl: String = ""
)

data class AppSettings(
    val playerStyle: PlayerStyle = PlayerStyle.MAIN,
    val audioQuality: AudioQuality = AudioQuality.MAX,
    val autoplay: Boolean = true,
    val crossfade: Boolean = false,
    val ambientBlur: Boolean = true,
    val backdropBrightness: Float = 0.55f,
    val showLyricsGlow: Boolean = true,
    val lyricsFontSize: Float = 26f,
    val keepScreenOnLyrics: Boolean = false,
    val reduceMotion: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val glassPreset: GlassPreset = GlassPreset.DEFAULT,
    val glassBlur: Float = 1.0f,
    val glassTint: Float = 1.0f,
    val glassSaturation: Float = 1.55f,
    val glassHighlight: Float = 1.0f,
    val motionPreset: MotionPreset = MotionPreset.BALANCED,
    val motionBounce: Float = 1.0f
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

data class MusicMix(
    val id: String,
    val title: String,
    val subtitle: String,
    val coverUrl: String,
    val gradientTop: Long,
    val gradientBottom: Long,
    val tracks: List<Track>
)

enum class SeeAllKind {
    PLAY_AGAIN,
    QUICK_PICKS,
    PICKED_FOR_NOW,
    ARTISTS,
    MOODS,
    REPLAY,
    TOP_HITS,
    NEW_RELEASES
}

data class SeeAllRequest(
    val title: String,
    val kind: SeeAllKind
)
