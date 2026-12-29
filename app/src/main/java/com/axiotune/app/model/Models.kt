package com.axiotune.app.model

enum class AppTab(val label: String) {
    HOME("Home"),
    EXPLORE("Explore"),
    LIBRARY("Library"),
    SEARCH("Search")
}

enum class SearchCategory(val label: String) {
    SONGS("Songs"),
    VIDEOS("Videos"),
    ALBUMS("Albums"),
    PLAYLISTS("Playlists"),
    ARTISTS("Artists")
}

/**
 * Focused player themes (unused novelty themes removed for consistency & docking polish).
 */
enum class PlayerStyle(val label: String, val subtitle: String) {
    MAIN("AxioTune", "3D cover flow, glass dock & synced lyrics"),
    APPLE_MUSIC("Ambient Player", "Full ambient cover & inline synced lyrics"),
    DOTS("Dots", "Interactive 3D dot-matrix cover")
}

enum class AudioQuality(val label: String, val maxBitrateBps: Int) {
    LOW("Low (64 kbps)", 80_000),
    NORMAL("Normal (128 kbps)", 140_000),
    HIGH("High (160 kbps)", 200_000),
    MAX("Best Available", Int.MAX_VALUE)
}

enum class RepeatMode { OFF, ALL, ONE }

/** Exact Glass style presets from ArtefactApp/Artefact (`ui/glass/Style.kt`). */
enum class GlassPreset(
    val label: String,
    val blur: Float,
    val refractionHeight: Float,
    val refractionAmount: Float,
    val depthEffect: Boolean,
    val chromaticAberration: Boolean,
    val saturation: Float,
    val brightness: Float,
    val tint: Float,
    val highlight: Float
) {
    DEFAULT("Clear", 0.85f, 0.70f, 0.75f, false, false, 1.45f, 0.01f, 0.65f, 0.85f),
    FROSTED("Frosted", 1.45f, 0f, 0f, false, false, 1.20f, 0.05f, 0.85f, 0.65f),
    CRYSTAL("Liquid", 0.45f, 0.75f, 1.05f, true, true, 1.55f, 0.01f, 0.45f, 0.95f),
    SIMPLE("Lite", 0f, 0f, 0f, false, false, 1.5f, 0f, 1.4f, 1f)
}

/** Exact Spring/animation presets from ArtefactApp/Artefact (`ui/glass/Motion.kt`). */
enum class MotionPreset(
    val label: String,
    val bounce: Float,
    val speed: Float,
    val press: Float,
    val wobble: Float,
    val stretch: Float,
    val bloom: Float
) {
    CALM("Calm", 0.2f, 1.45f, 0.6f, 0f, 0.5f, 0.5f),
    BALANCED("Normal", 0.5f, 1f, 1f, 1f, 1f, 1f),
    SNAPPY("Bouncy", 0.75f, 0.92f, 1.3f, 1.6f, 1.2f, 1.2f),
    JELLY("Jelly", 0.95f, 0.82f, 1.6f, 2.2f, 1.5f, 1.5f)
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

data class ArtistPageData(
    val browseId: String = "",
    val name: String,
    val bannerUrl: String = "",
    val monthlyAudience: String = "",
    val subscribers: String = "",
    val description: String = "",
    val topSongs: List<Track> = emptyList(),
    val allSongsBrowseId: String = "",
    val albums: List<HomeShelfItem> = emptyList(),
    val singles: List<HomeShelfItem> = emptyList(),
    val videos: List<HomeShelfItem> = emptyList(),
    val featuredOn: List<HomeShelfItem> = emptyList(),
    val playlists: List<HomeShelfItem> = emptyList(),
    val relatedArtists: List<ArtistItem> = emptyList()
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
    val mobileAudioQuality: AudioQuality = AudioQuality.NORMAL,
    val wifiOnlyDownloads: Boolean = false,
    val offlineMode: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val skipSilence: Boolean = false,
    val normalizeAudio: Boolean = true,
    val showAudioFormatBadge: Boolean = true,
    val autoplay: Boolean = true,
    val crossfade: Boolean = false,
    val ambientBlur: Boolean = true,
    val videoPosters: Boolean = true,
    val backdropBrightness: Float = 0.55f,
    val showLyricsGlow: Boolean = true,
    val lyricsBoldFont: Boolean = false,
    val lyricsCentered: Boolean = false,
    val lyricsRomanize: Boolean = false,
    val showMainPlayerLyrics: Boolean = true,
    val lyricsFontSize: Float = 26f,
    val lyricsLineSpacing: Float = 1.0f,
    val keepScreenOnLyrics: Boolean = false,
    val reduceMotion: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val glassPreset: GlassPreset = GlassPreset.CRYSTAL,
    val glassBlur: Float = GlassPreset.CRYSTAL.blur,
    val glassRefractionHeight: Float = GlassPreset.CRYSTAL.refractionHeight,
    val glassRefractionAmount: Float = GlassPreset.CRYSTAL.refractionAmount,
    val glassDepthEffect: Boolean = GlassPreset.CRYSTAL.depthEffect,
    val glassChromaticAberration: Boolean = GlassPreset.CRYSTAL.chromaticAberration,
    val glassTint: Float = GlassPreset.CRYSTAL.tint,
    val glassSaturation: Float = GlassPreset.CRYSTAL.saturation,
    val glassBrightness: Float = GlassPreset.CRYSTAL.brightness,
    val glassHighlight: Float = GlassPreset.CRYSTAL.highlight,
    val motionPreset: MotionPreset = MotionPreset.SNAPPY,
    val motionBounce: Float = MotionPreset.SNAPPY.bounce,
    val motionSpeed: Float = MotionPreset.SNAPPY.speed,
    val motionPress: Float = MotionPreset.SNAPPY.press,
    val motionWobble: Float = MotionPreset.SNAPPY.wobble,
    val motionStretch: Float = MotionPreset.SNAPPY.stretch,
    val motionBloom: Float = MotionPreset.SNAPPY.bloom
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

enum class HomeItemKind { SONG, ALBUM, PLAYLIST, MIX, ARTIST }

enum class HomeShelfLayout {
    COMPACT_TWO_ROW,
    FOUR_ROW_LIST,
    RELEASE_CARDS,
    MIX_POSTERS,
    COMMUNITY_BANNERS,
    MIXED_SIMILAR,
    SQUARE_CARDS
}

data class HomeShelfItem(
    val id: String,
    val kind: HomeItemKind,
    val title: String,
    val subtitle: String,
    val coverUrl: String,
    val videoId: String = "",
    val browseId: String = "",
    val playlistId: String = ""
) {
    fun toTrack(): Track = Track(
        id = videoId.ifBlank { id },
        title = title,
        artist = extractShelfArtist(subtitle),
        coverUrl = coverUrl
    )
}

private val SHELF_KIND_TAGS = setOf(
    "song", "video", "single", "ep", "album", "track", "podcast", "episode", "mix", "playlist"
)
private val SHELF_METRIC_RE = Regex("""^(\d[\d.,]*\s*[KMB]?\s*(plays?|views?|likes?|songs?|tracks?)|\d+:\d{2}(:\d{2})?|\d{4})$""", RegexOption.IGNORE_CASE)

private fun extractShelfArtist(subtitle: String): String {
    val parts = subtitle.split("•").map { it.trim() }.filter { it.isNotBlank() }
    val picked = parts.firstOrNull { p ->
        val low = p.lowercase()
        low !in SHELF_KIND_TAGS && !SHELF_METRIC_RE.matches(p)
    }
    return picked ?: "YouTube Music"
}

data class HomeShelf(
    val id: String,
    val title: String,
    val strapline: String = "",
    val moreBrowseId: String = "",
    val layout: HomeShelfLayout = HomeShelfLayout.SQUARE_CARDS,
    val items: List<HomeShelfItem> = emptyList()
)

enum class SeeAllKind {
    PLAY_AGAIN,
    QUICK_PICKS,
    PICKED_FOR_NOW,
    MIXES,
    LATE_NIGHT,
    ARTISTS,
    MOODS,
    REPLAY,
    TOP_HITS,
    NEW_RELEASES,
    SHELF
}

data class SeeAllRequest(
    val title: String,
    val kind: SeeAllKind,
    val shelfId: String = ""
)
