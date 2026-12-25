package com.axiotune.app.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.axiotune.app.BuildConfig
import com.axiotune.app.data.AudioCache
import com.axiotune.app.data.AppStore
import com.axiotune.app.data.AppUpdater
import com.axiotune.app.data.AxioTuneWebClient
import com.axiotune.app.data.InstallResult
import com.axiotune.app.data.InnerTubeClient
import com.axiotune.app.data.LyricsClient
import com.axiotune.app.data.OfflineDownloadManager
import com.axiotune.app.data.UpdateCheckResult
import com.axiotune.app.model.AccountProfile
import com.axiotune.app.model.AppSettings
import com.axiotune.app.model.ArtistItem
import com.axiotune.app.model.DownloadRecord
import com.axiotune.app.model.LocalPlaylist
import com.axiotune.app.model.LyricSource
import com.axiotune.app.model.MoodTile
import com.axiotune.app.model.MusicMix
import com.axiotune.app.model.PlayerStyle
import com.axiotune.app.model.ReleaseInfo
import com.axiotune.app.model.RepeatMode
import com.axiotune.app.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class PlayerUiState(
    val currentTrack: Track? = null,
    val livePosterUrl: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val streamBitrateKbps: Int = 0,
    val queue: List<Track> = emptyList(),
    val queueIndex: Int = -1,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val likes: List<Track> = emptyList(),
    val history: List<Track> = emptyList(),
    val playlists: List<LocalPlaylist> = emptyList(),
    val downloads: List<DownloadRecord> = emptyList(),
    val downloadProgress: Map<String, Float> = emptyMap(),
    val lyricsSources: List<LyricSource> = emptyList(),
    val selectedLyricIndex: Int = 0,
    val lyricsLoading: Boolean = false,
    val lyricsOffsetMs: Long = 0L,
    val settings: AppSettings = AppSettings(),
    val quickPicks: List<Track> = emptyList(),
    val pickedForNow: List<Track> = emptyList(),
    val mixes: List<MusicMix> = emptyList(),
    val topHits: List<Track> = emptyList(),
    val newReleases: List<Track> = emptyList(),
    val lateNightTracks: List<Track> = emptyList(),
    val artists: List<ArtistItem> = emptyList(),
    val exploreTracks: List<Track> = emptyList(),
    val searchResults: List<Track> = emptyList(),
    val isSearching: Boolean = false,
    val isLoggedIn: Boolean = false,
    val accountProfile: AccountProfile = AccountProfile(),
    val authVerifying: Boolean = false,
    val librarySyncing: Boolean = false,
    val availableUpdate: ReleaseInfo? = null,
    val updateChecking: Boolean = false,
    val updateDownloadProgress: Float? = null,
    val toast: String? = null
)

class PlayerController(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store = AppStore(context)
    private val innerTube = InnerTubeClient(store)
    private val axioWeb = AxioTuneWebClient()
    private val lyricsClient = LyricsClient(context)
    val updater = AppUpdater(context)
    val audioCache = AudioCache(context)
    private val downloader = OfflineDownloadManager(context, store, innerTube, lyricsClient, audioCache)

    private var mediaController: MediaController? = null
    private var localPlayer: ExoPlayer? = null
    private var tickerJob: Job? = null
    private var playJob: Job? = null
    private var homeJob: Job? = null
    private var lyricsJob: Job? = null
    private var posterJob: Job? = null
    private var radioJob: Job? = null
    private var cacheJob: Job? = null
    private var searchJob: Job? = null
    private var pendingPlayback: Triple<MediaItem, String?, String>? = null
    @Volatile private var currentClientName: String = ""
    private val failedClientsForTrack: MutableSet<String> = ConcurrentHashMap.newKeySet()
    @Volatile private var lastTrackIdAttempted: String = ""

    val moods: List<MoodTile> = listOf(
        MoodTile("Chill", "chill lo-fi acoustic hits", 0xFFB5452F),
        MoodTile("Focus", "deep focus ambient instrumental", 0xFF2E4A6B),
        MoodTile("Workout", "high energy workout gym hits", 0xFF5B6B4E),
        MoodTile("Sleep", "peaceful sleep ambient piano", 0xFF6A3D6B),
        MoodTile("Late Night", "late night r&b drive", 0xFF1F4A4A),
        MoodTile("Party", "dance party pop hits", 0xFF9C2F43),
        MoodTile("Desi Hits", "trending hindi bollywood hits", 0xFF7A5228),
        MoodTile("Romantic", "romantic love songs", 0xFF8F3B58)
    )

    private val initialSettings = store.getSettings()
    private val initialCookie = store.getAuthCookie()

    private val _state = MutableStateFlow(
        PlayerUiState(
            likes = store.getLikes(),
            history = store.getHistory(),
            playlists = store.getPlaylists(),
            downloads = store.getDownloads(),
            lyricsOffsetMs = store.getLyricsOffsetMs(),
            settings = initialSettings,
            quickPicks = store.getCachedHome(),
            isLoggedIn = initialCookie.isNotBlank(),
            accountProfile = store.getAccountProfile()
        )
    )
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    init {
        connectService()
        scope.launch { innerTube.prewarmVisitorData() }
        loadInitialHome()
        if (initialCookie.isNotBlank()) refreshAccountInfo(silent = true)
        if (initialSettings.autoCheckUpdates) checkForUpdates(silent = true)
    }

    private fun connectService() {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            runCatching {
                mediaController = future.get()
                mediaController?.addListener(playerListener)
            }.onFailure {
                localPlayer = ExoPlayer.Builder(context).build().also {
                    it.addListener(playerListener)
                }
            }
            pendingPlayback?.let { (item, ua, org) ->
                pendingPlayback = null
                setAndPlay(item, ua, org)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) startTicker() else stopTicker()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            val p = activePlayer()
            val dur = p?.duration?.takeIf { it > 0 } ?: _state.value.durationMs
            _state.update { it.copy(isBuffering = buffering, durationMs = dur) }
            if (playbackState == Player.STATE_ENDED) {
                handleTrackEnded()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val track = _state.value.currentTrack ?: return
            audioCache.invalidateStream(track.id)
            if (track.id == lastTrackIdAttempted && currentClientName.isNotBlank() && failedClientsForTrack.size < 2) {
                failedClientsForTrack.add(currentClientName)
                retryStreamWithFallback(track)
            } else {
                _state.update { it.copy(isBuffering = false, isPlaying = false) }
                val nice = when (error.errorCodeName) {
                    "ERROR_CODE_IO_BAD_HTTP_STATUS" -> "Audio stream rejected (HTTP 403/404)"
                    "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED", "ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT" -> "Network timeout — check connection"
                    else -> error.errorCodeName.replace("ERROR_CODE_", "").lowercase().replace('_', ' ')
                }
                showToast(nice)
            }
        }
    }

    private fun activePlayer(): Player? = mediaController ?: localPlayer

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (true) {
                val p = activePlayer()
                if (p != null) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val dur = p.duration.takeIf { it > 0 } ?: _state.value.durationMs
                    _state.update { it.copy(positionMs = pos, durationMs = dur) }
                }
                delay(100L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    fun loadInitialHome(refresh: Boolean = false) {
        if (homeJob?.isActive == true && !refresh) return
        homeJob?.cancel()
        homeJob = scope.launch {
            val listeningSeeds = (_state.value.history.take(10) + _state.value.likes.take(10))
                .distinctBy { it.id }
            val seedVideoIds = listeningSeeds.take(6).map { it.id }
            val seedArtists = listeningSeeds
                .map { it.artist.substringBefore(",").substringBefore("feat.").trim() }
                .filter { it.isNotBlank() && !it.equals("Unknown", true) && !it.equals("Unknown Artist", true) }
                .distinct()
                .take(6)
            val histIds = _state.value.history.take(15).map { it.id }

            // Launch AxioTune Web backend (/api/home + /api/trending) + listening-seeded radio in parallel
            val webHomeDef = async { axioWeb.fetchHome(seedVideoIds, histIds, seedArtists, refresh) }
            val webTrendDef = async { axioWeb.fetchTrending() }
            val pickedSeeds = listeningSeeds.shuffled().take(3)
            val recDefs = pickedSeeds.map { seed ->
                async {
                    val webRec = axioWeb.fetchRecommendations(seed.id, seed.title, seed.artist)
                    val ytRec = if (webRec.size < 10) innerTube.fetchRadioQueue(seed.id) else emptyList()
                    seed to (webRec + ytRec).distinctBy { it.id }
                }
            }
            val topArtistDef = seedArtists.firstOrNull()?.let { artist ->
                async { innerTube.searchSongs("$artist top tracks") }
            }

            var authHome: InnerTubeClient.AuthenticatedHomeFeed? = null
            if (store.getAuthCookie().isNotBlank()) {
                val authHomeDef = async { innerTube.fetchAuthenticatedHome() }
                val ytLikesDeferred = async { innerTube.fetchLikedSongs() }
                val ytHistDeferred = async { innerTube.fetchAccountHistory() }
                val ytPlDeferred = async { innerTube.fetchAccountPlaylists() }
                val ytArtDeferred = async { innerTube.fetchLibraryArtists() }
                val ytLikes = ytLikesDeferred.await()
                val ytHist = ytHistDeferred.await()
                val ytPl = ytPlDeferred.await()
                val ytLibArtists = ytArtDeferred.await()

                if (ytLikes.isNotEmpty()) {
                    val mergedLikes = (ytLikes + store.getLikes()).distinctBy { it.id }
                    store.saveLikes(mergedLikes)
                    _state.update { it.copy(likes = mergedLikes) }
                }
                if (ytHist.isNotEmpty()) {
                    val mergedHist = (ytHist + store.getHistory()).distinctBy { it.id }.take(50)
                    store.saveHistory(mergedHist)
                    _state.update { it.copy(history = mergedHist) }
                }
                if (ytPl.isNotEmpty()) {
                    // Keep remote Google/YTMusic playlists fresh (preserve covers & subtitles)
                    val localOnly = store.getPlaylists().filterNot { it.isRemote }
                    val mergedPl = (localOnly + ytPl).distinctBy { it.id }
                    store.savePlaylists(mergedPl)
                    _state.update { it.copy(playlists = mergedPl) }
                }
                if (ytLibArtists.isNotEmpty()) {
                    _state.update { it.copy(artists = (ytLibArtists + it.artists).distinctBy { a -> a.name.lowercase() }) }
                }
                authHome = authHomeDef.await()
            }

            val webHome = webHomeDef.await()
            val webTrend = webTrendDef.await()
            val seedRecPairs = recDefs.map { it.await() }
            val listeningRecs = seedRecPairs.flatMap { it.second }.distinctBy { it.id }.shuffled()
            val topArtistTracks = topArtistDef?.await().orEmpty()

            // Fetch genuinely recent releases, global chart hits & mood picks in parallel
            val newRelDef = async { innerTube.searchSongs("new music releases 2026") }
            val newIndDef = async { innerTube.searchSongs("latest hindi punjabi songs 2026") }
            val topHitsDef = async { innerTube.searchSongs("global top hits 2026") }
            val chillDef = async { innerTube.searchSongs("Late Night Chill R&B") }

            // Only run generic fallback queries if listening history + webHome didn't produce enough tracks
            val needFallback = listeningRecs.size < 16 && (authHome?.quickPicks.orEmpty().size + webHome?.quickPicks.orEmpty().size) < 12
            val q1 = if (needFallback) innerTube.searchSongs("Top Global Pop Hits 2026") else emptyList()
            val q2 = if (needFallback) innerTube.searchSongs("Trending Hindi Indie Pop 2026") else emptyList()
            val qNew = newRelDef.await()
            val qNewIn = newIndDef.await()
            val qHits = topHitsDef.await()
            val q3 = chillDef.await()
            // Rank real top artists from listening history & likes frequency before falling back
            val freqArtists = (_state.value.history + _state.value.likes)
                .map { it.artist.substringBefore(",").substringBefore("feat.").trim() }
                .filter { it.isNotBlank() && !it.equals("Unknown", true) && !it.equals("Unknown Artist", true) }
                .groupingBy { it }
                .eachCount()
                .entries.sortedByDescending { it.value }
                .map { it.key }
            val artQuery = if (freqArtists.isNotEmpty()) freqArtists.take(5).joinToString(" ")
                else if (seedArtists.isNotEmpty()) seedArtists.take(4).joinToString(" ")
                else "The Weeknd Billie Eilish Arijit Singh Tame Impala Travis Scott"
            val artExtra = innerTube.searchArtists(artQuery)

            val recentPlayedSet = _state.value.history.take(4).map { it.id }.toSet()
            val used = mutableSetOf<String>()

            fun takeDistinct(pool: List<Track>, limit: Int, allowRecent: Boolean = false): List<Track> {
                val out = mutableListOf<Track>()
                for (t in pool) {
                    if (out.size >= limit) break
                    if (t.id in used) continue
                    if (!allowRecent && t.id in recentPlayedSet) continue
                    used.add(t.id)
                    out.add(t)
                }
                if (out.size < limit) {
                    for (t in pool) {
                        if (out.size >= limit) break
                        if (t.id in used) continue
                        used.add(t.id)
                        out.add(t)
                    }
                }
                return out
            }

            val quickPool = (listeningRecs.take(12) + authHome?.quickPicks.orEmpty() + webHome?.quickPicks.orEmpty() + q1 + q2 + qHits.take(6)).distinctBy { it.id }
            val quickPicks = takeDistinct(quickPool, 20)

            val pickedPool = (listeningRecs.drop(4) + topArtistTracks + authHome?.pickedForNow.orEmpty() + webHome?.pickedForNow.orEmpty() + q2 + q3 + q1).distinctBy { it.id }
            val pickedForNow = takeDistinct(pickedPool, 24).ifEmpty { quickPicks }

            val hitsPool = (webTrend + qHits + q1 + authHome?.quickPicks.orEmpty()).distinctBy { it.id }
            val topHits = takeDistinct(hitsPool, 20).ifEmpty { quickPicks }

            val relPool = (qNew + qNewIn + authHome?.newReleases.orEmpty() + webHome?.newReleases.orEmpty()).distinctBy { it.id }
            val newReleases = takeDistinct(relPool, 20).ifEmpty { pickedForNow }

            val latePool = (q3 + listeningRecs.filter { it.id !in used } + q2.reversed()).distinctBy { it.id }
            val lateNight = takeDistinct(latePool, 16, allowRecent = true)

            val artists = (_state.value.artists + authHome?.artists.orEmpty() + webHome?.artists.orEmpty() + artExtra)
                .distinctBy { it.name.lowercase() }
                .take(24)
            val mixes = buildCuratedMixes(quickPicks, pickedForNow, topHits, lateNight, webHome?.shelves.orEmpty(), seedRecPairs)

            if (quickPicks.isNotEmpty()) {
                store.saveCachedHome(quickPicks)
                _state.update {
                    it.copy(
                        quickPicks = quickPicks,
                        pickedForNow = pickedForNow,
                        mixes = mixes,
                        topHits = topHits,
                        newReleases = newReleases,
                        lateNightTracks = lateNight,
                        artists = artists,
                        exploreTracks = newReleases.ifEmpty { quickPicks }
                    )
                }
            }
        }
    }

    private fun buildCuratedMixes(
        quick: List<Track>,
        picked: List<Track>,
        hits: List<Track>,
        chill: List<Track>,
        webShelves: List<Pair<String, List<Track>>> = emptyList(),
        seedRecPairs: List<Pair<Track, List<Track>>> = emptyList()
    ): List<MusicMix> {
        val out = mutableListOf<MusicMix>()
        val palette = listOf(
            0xFF6B2D5C to 0xFF1E1326,
            0xFF1D4E89 to 0xFF0E1D33,
            0xFF8C2F39 to 0xFF281016,
            0xFF2A6F4E to 0xFF0F261B,
            0xFF7B4B1E to 0xFF24160A
        )
        seedRecPairs.take(4).forEachIndexed { idx, (seed, recs) ->
            if (recs.size >= 4) {
                val p = palette[idx % palette.size]
                val cleanArtist = seed.artist.substringBefore(",").trim()
                out.add(
                    MusicMix(
                        id = "mix_seed_${seed.id}",
                        title = "$cleanArtist Mix",
                        subtitle = "Inspired by ${seed.title}",
                        coverUrl = recs.first().coverUrl.ifBlank { seed.coverUrl },
                        gradientTop = p.first,
                        gradientBottom = p.second,
                        tracks = (listOf(seed) + recs).distinctBy { it.id }.take(24)
                    )
                )
            }
        }
        val likedTracks = _state.value.likes.distinctBy { it.id }
        if (likedTracks.size >= 4) {
            out.add(
                MusicMix(
                    id = "mix_likes",
                    title = "Favorites Radio",
                    subtitle = "${likedTracks.size} liked songs",
                    coverUrl = likedTracks.first().coverUrl,
                    gradientTop = palette[2].first,
                    gradientBottom = palette[2].second,
                    tracks = likedTracks.shuffled().take(24)
                )
            )
        }
        if (chill.size >= 4) {
            out.add(
                MusicMix(
                    id = "mix_chill",
                    title = "Late Night Chill",
                    subtitle = "Ambient & R&B mood",
                    coverUrl = chill.first().coverUrl,
                    gradientTop = palette[3].first,
                    gradientBottom = palette[3].second,
                    tracks = chill.distinctBy { it.id }.take(20)
                )
            )
        }
        webShelves.filter { it.second.size >= 5 }.take(3).forEachIndexed { idx, (title, tracks) ->
            val p = palette[(idx + 4) % palette.size]
            out.add(
                MusicMix(
                    id = "mix_web_$idx",
                    title = title,
                    subtitle = "${tracks.size} tracks • Personalized",
                    coverUrl = tracks.first().coverUrl,
                    gradientTop = p.first,
                    gradientBottom = p.second,
                    tracks = tracks.distinctBy { it.id }
                )
            )
        }
        if (out.isEmpty() && picked.isNotEmpty()) {
            out.add(
                MusicMix(
                    id = "mix_picked",
                    title = "Daily Mix",
                    subtitle = "${picked.size} fresh picks",
                    coverUrl = picked.first().coverUrl,
                    gradientTop = palette[0].first,
                    gradientBottom = palette[0].second,
                    tracks = picked.take(24)
                )
            )
        }
        return out
    }

    fun playMix(mix: MusicMix) {
        val first = mix.tracks.firstOrNull() ?: return
        _state.update { it.copy(queue = mix.tracks, queueIndex = 0) }
        playTrack(first, replaceQueue = false)
    }

    fun search(query: String) {
        searchJob?.cancel()
        if (query.isBlank()) {
            _state.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        searchJob = scope.launch {
            delay(280L)
            _state.update { it.copy(isSearching = true) }
            val webDef = async { axioWeb.searchSongs(query) }
            val ytDef = async { innerTube.searchSongs(query) }
            val merged = (webDef.await() + ytDef.await()).distinctBy { it.id }
            _state.update { it.copy(searchResults = merged, isSearching = false) }
        }
    }

    fun loadMood(mood: MoodTile) {
        scope.launch {
            _state.update { it.copy(isSearching = true) }
            val results = innerTube.searchSongs(mood.query)
            _state.update { it.copy(exploreTracks = results, isSearching = false) }
            showToast("Loaded ${mood.name}")
        }
    }

    fun playTrack(track: Track, replaceQueue: Boolean = true) {
        playJob?.cancel()
        lyricsJob?.cancel()
        posterJob?.cancel()
        radioJob?.cancel()
        cacheJob?.cancel()
        lastTrackIdAttempted = track.id
        failedClientsForTrack.clear()
        currentClientName = ""

        val currentQueue = _state.value.queue
        val existingIdx = currentQueue.indexOfFirst { it.id == track.id }
        val nextQueue = if (!replaceQueue && existingIdx >= 0) currentQueue else listOf(track)
        val nextIndex = if (!replaceQueue && existingIdx >= 0) existingIdx else 0
        val updatedHistory = store.pushHistory(track)

        _state.update {
            it.copy(
                currentTrack = track,
                livePosterUrl = "",
                isBuffering = true,
                positionMs = 0L,
                durationMs = track.durationMs,
                streamBitrateKbps = 0,
                queue = nextQueue,
                queueIndex = nextIndex,
                history = updatedHistory,
                lyricsSources = emptyList(),
                selectedLyricIndex = 0,
                lyricsLoading = true
            )
        }

        // Parallel lyrics fetch
        lyricsJob = scope.launch {
            val sources = lyricsClient.fetchSources(track)
            if (_state.value.currentTrack?.id == track.id) {
                _state.update {
                    it.copy(lyricsSources = sources, selectedLyricIndex = 0, lyricsLoading = false)
                }
            }
        }

        // Parallel Apple Music animated live poster fetch
        posterJob = scope.launch {
            val mp4 = axioWeb.fetchLivePosterUrl(track.title, track.artist)
            if (mp4.isNotBlank() && _state.value.currentTrack?.id == track.id) {
                _state.update { it.copy(livePosterUrl = mp4) }
            }
        }

        // Parallel radio queue fill: prefer AxioTune Web /api/recommendations + InnerTube radio
        if (replaceQueue && _state.value.settings.autoplay) {
            radioJob = scope.launch {
                val webRadioDef = async { axioWeb.fetchRecommendations(track.id, track.title, track.artist) }
                val ytRadioDef = async { innerTube.fetchRadioQueue(track.id) }
                val webRadio = webRadioDef.await()
                val ytRadio = ytRadioDef.await()
                val radio = (webRadio + ytRadio).distinctBy { it.id }
                if (_state.value.currentTrack?.id == track.id && radio.isNotEmpty()) {
                    _state.update { s ->
                        val existing = s.queue.map { it.id }.toSet()
                        val recentSet = s.history.take(5).map { it.id }.toSet()
                        val freshForFeed = radio.filterNot { it.id in recentSet }.take(8)
                        val nextPicked = if (freshForFeed.isNotEmpty()) {
                            (freshForFeed + s.pickedForNow).distinctBy { it.id }.take(24)
                        } else s.pickedForNow
                        val liveMix = if (radio.size >= 4) {
                            MusicMix(
                                id = "mix_live_${track.id}",
                                title = "Inspired by ${track.artist.substringBefore(",")}",
                                subtitle = "Based on ${track.title}",
                                coverUrl = radio.first().coverUrl.ifBlank { track.coverUrl },
                                gradientTop = 0xFF1D4E89,
                                gradientBottom = 0xFF0E1D33,
                                tracks = radio.take(20)
                            )
                        } else null
                        val nextMixes = if (liveMix != null) {
                            (listOf(liveMix) + s.mixes.filterNot { it.id.startsWith("mix_live_") }).take(6)
                        } else s.mixes
                        s.copy(
                            queue = s.queue + radio.filterNot { it.id in existing },
                            pickedForNow = nextPicked,
                            mixes = nextMixes
                        )
                    }
                }
            }
        }

        // Offline-first audio playback
        playJob = scope.launch {
            val localFile = downloader.getLocalFile(track.id)
            val metadata = buildMetadata(track)
            if (localFile != null) {
                val item = MediaItem.Builder()
                    .setMediaId(track.id)
                    .setUri(Uri.fromFile(localFile))
                    .setMediaMetadata(metadata)
                    .build()
                setAndPlay(item, userAgent = null, origin = "")
                return@launch
            }
            resolveAndStartStream(track, metadata)
        }
    }

    private fun retryStreamWithFallback(track: Track) {
        playJob?.cancel()
        playJob = scope.launch {
            resolveAndStartStream(track, buildMetadata(track))
        }
    }

    private suspend fun resolveAndStartStream(track: Track, metadata: MediaMetadata) {
        val quality = _state.value.settings.audioQuality
        val cachedStream = if (failedClientsForTrack.isEmpty()) audioCache.getCachedStream(track.id) else null
        val stream = if (cachedStream != null) {
            cachedStream
        } else {
            val lookup = innerTube.resolveStreamDiagnostic(
                videoId = track.id,
                quality = quality,
                excludeClients = failedClientsForTrack
            )
            val resolved = lookup.result
            if (resolved == null) {
                _state.update { it.copy(isBuffering = false, isPlaying = false) }
                showToast("Playback unavailable (${lookup.reason.take(40)})")
                return
            }
            audioCache.putCachedStream(track.id, resolved)
            resolved
        }
        currentClientName = stream.clientName
        _state.update { it.copy(streamBitrateKbps = stream.bitrateKbps) }
        val origin = if (stream.clientName.startsWith("WEB_REMIX")) "https://music.youtube.com"
            else if (stream.clientName.startsWith("TVHTML5")) "https://www.youtube.com"
            else ""
        val item = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(stream.url)
            .setMediaMetadata(metadata)
            .build()
        setAndPlay(item, userAgent = stream.userAgent, origin = origin)
        // Best-effort background disk caching into 200 MB LRU AudioCache (never blocks playback).
        if (!downloader.isPermanentDownload(track.id) && audioCache.getCachedFile(track.id) == null) {
            cacheJob?.cancel()
            cacheJob = scope.launch(Dispatchers.IO) {
                audioCache.cacheStreamBlocking(track.id, stream)
            }
        }
    }

    private fun buildMetadata(track: Track): MediaMetadata = MediaMetadata.Builder()
        .setTitle(track.title)
        .setArtist(track.artist)
        .setArtworkUri(track.coverUrl.takeIf { it.isNotBlank() }?.let(Uri::parse))
        .build()

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun setAndPlay(item: MediaItem, userAgent: String?, origin: String) {
        if (!userAgent.isNullOrBlank()) {
            StreamHeaders.userAgent = userAgent
            StreamHeaders.origin = origin
        }
        val player = activePlayer()
        if (player == null) {
            pendingPlayback = Triple(item, userAgent, origin)
            return
        }
        if (player is ExoPlayer && userAgent != null) {
            val httpFactory = DefaultHttpDataSource.Factory()
                .setUserAgent(userAgent)
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(20_000)
                .setAllowCrossProtocolRedirects(true)
            if (origin.isNotBlank()) {
                httpFactory.setDefaultRequestProperties(mapOf("Origin" to origin, "Referer" to "$origin/"))
            }
            val dsFactory = DefaultDataSource.Factory(context, httpFactory)
            val source = ProgressiveMediaSource.Factory(dsFactory).createMediaSource(item)
            player.setMediaSource(source)
        } else {
            player.setMediaItem(item)
        }
        player.prepare()
        player.play()
    }

    fun togglePlayPause() {
        val p = activePlayer() ?: return
        if (p.isPlaying) {
            p.pause()
        } else if (p.mediaItemCount > 0) {
            p.play()
        } else {
            _state.value.currentTrack?.let { playTrack(it) }
                ?: _state.value.quickPicks.firstOrNull()?.let { playTrack(it) }
        }
    }

    fun seekTo(ms: Long) {
        val p = activePlayer() ?: return
        val clamped = ms.coerceAtLeast(0L)
        p.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun skipNext() {
        val s = _state.value
        if (s.queue.isEmpty()) return
        val nextIdx = if (s.shuffle && s.queue.size > 1) {
            s.queue.indices.filter { it != s.queueIndex }.random()
        } else {
            val raw = s.queueIndex + 1
            if (raw < s.queue.size) raw else if (s.repeatMode == RepeatMode.ALL) 0 else return
        }
        playTrack(s.queue[nextIdx], replaceQueue = false)
    }

    fun skipPrevious() {
        val s = _state.value
        if (s.positionMs > 3000L) {
            seekTo(0L)
            return
        }
        val prevIdx = (s.queueIndex - 1).coerceAtLeast(0)
        s.queue.getOrNull(prevIdx)?.let { playTrack(it, replaceQueue = false) }
    }

    private fun handleTrackEnded() {
        val s = _state.value
        if (s.repeatMode == RepeatMode.ONE) {
            seekTo(0L)
            activePlayer()?.play()
        } else if (s.settings.autoplay || s.queueIndex < s.queue.lastIndex || s.repeatMode == RepeatMode.ALL) {
            skipNext()
        }
    }

    fun playQueueIndex(index: Int) {
        _state.value.queue.getOrNull(index)?.let { playTrack(it, replaceQueue = false) }
    }

    fun addToQueue(track: Track, playNext: Boolean = false) {
        _state.update { s ->
            val list = s.queue.toMutableList()
            if (playNext && s.queueIndex in list.indices) {
                list.add(s.queueIndex + 1, track)
            } else {
                list.add(track)
            }
            s.copy(queue = list)
        }
        showToast(if (playNext) "Playing next" else "Added to queue")
    }

    fun clearUpcomingQueue() {
        _state.update { s ->
            val cur = s.currentTrack
            if (cur != null) s.copy(queue = listOf(cur), queueIndex = 0)
            else s.copy(queue = emptyList(), queueIndex = -1)
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        _state.update { s ->
            val list = s.queue.toMutableList()
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return@update s
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            val curId = s.currentTrack?.id
            val nextCurIdx = if (curId != null) list.indexOfFirst { it.id == curId }.takeIf { it >= 0 } ?: s.queueIndex else s.queueIndex
            s.copy(queue = list, queueIndex = nextCurIdx)
        }
    }

    suspend fun loadPlaylistTracks(pl: LocalPlaylist): List<Track> {
        if (!pl.isRemote && pl.trackIds.isNotEmpty()) {
            val lookup = (_state.value.likes + _state.value.history + _state.value.quickPicks + _state.value.pickedForNow).associateBy { it.id }
            return pl.trackIds.mapNotNull { lookup[it] }
        }
        return innerTube.fetchPlaylistTracks(pl.id)
    }

    fun playTrackList(tracks: List<Track>, startTrack: Track? = null, shuffleFirst: Boolean = false) {
        if (tracks.isEmpty()) return
        val ordered = if (shuffleFirst) tracks.shuffled() else tracks
        val target = startTrack ?: ordered.first()
        val idx = ordered.indexOfFirst { it.id == target.id }.coerceAtLeast(0)
        _state.update { it.copy(queue = ordered, queueIndex = idx) }
        playTrack(target, replaceQueue = false)
    }

    fun createPlaylist(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val pl = LocalPlaylist(id = UUID.randomUUID().toString(), name = clean)
        val next = listOf(pl) + _state.value.playlists
        store.savePlaylists(next)
        _state.update { it.copy(playlists = next) }
        showToast("Created \"$clean\"")
    }

    fun addTrackToPlaylist(playlistId: String, track: Track) {
        val current = _state.value.playlists
        val idx = current.indexOfFirst { it.id == playlistId && !it.isRemote }
        if (idx < 0) return
        val pl = current[idx]
        if (track.id in pl.trackIds) {
            showToast("Already in \"${pl.name}\"")
            return
        }
        val updatedPl = pl.copy(
            trackIds = pl.trackIds + track.id,
            coverUrl = pl.coverUrl.ifBlank { track.coverUrl }
        )
        val next = current.toMutableList().apply { this[idx] = updatedPl }
        store.savePlaylists(next)
        _state.update { it.copy(playlists = next) }
        showToast("Added to \"${pl.name}\"")
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffle = !it.shuffle) }
        showToast(if (_state.value.shuffle) "Shuffle On" else "Shuffle Off")
    }

    fun cycleRepeat() {
        val next = when (_state.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _state.update { it.copy(repeatMode = next) }
        showToast(
            when (next) {
                RepeatMode.OFF -> "Repeat Off"
                RepeatMode.ALL -> "Repeat All"
                RepeatMode.ONE -> "Repeat One"
            }
        )
    }

    fun toggleLike(track: Track) {
        val updated = store.toggleLike(track)
        val liked = updated.any { it.id == track.id }
        _state.update { it.copy(likes = updated) }
        showToast(if (liked) "Added to Liked Songs" else "Removed from Liked Songs")
    }

    fun downloadTrack(track: Track) {
        if (_state.value.downloads.any { it.track.id == track.id }) {
            showToast("Already downloaded")
            return
        }
        if (_state.value.downloadProgress.containsKey(track.id)) return
        showToast("Downloading ${track.title}…")
        _state.update { it.copy(downloadProgress = it.downloadProgress + (track.id to 0f)) }
        scope.launch {
            val outcome = downloader.downloadTrack(track) { p ->
                _state.update { it.copy(downloadProgress = it.downloadProgress + (track.id to p)) }
            }
            _state.update { s ->
                val map = s.downloadProgress.toMutableMap().apply { remove(track.id) }
                s.copy(downloadProgress = map, downloads = store.getDownloads())
            }
            showToast(
                if (outcome.record != null) "Saved offline"
                else "Download failed (${outcome.error.take(36).ifBlank { "error" }})"
            )
        }
    }

    fun deleteDownload(trackId: String) {
        val next = downloader.deleteDownload(trackId)
        _state.update { it.copy(downloads = next) }
        showToast("Removed offline copy")
    }

    fun isTrackCached(trackId: String): Boolean {
        if (_state.value.downloads.any { it.track.id == trackId }) return true
        if (audioCache.getCachedFile(trackId) != null) return true
        return lyricsClient.cacheFileFor(trackId).exists()
    }

    fun removeFromCache(trackId: String) {
        val hadDownload = _state.value.downloads.any { it.track.id == trackId }
        val next = if (hadDownload) downloader.deleteDownload(trackId) else _state.value.downloads
        audioCache.removeFile(trackId)
        runCatching { lyricsClient.cacheFileFor(trackId).delete() }
        _state.update { it.copy(downloads = next) }
        showToast("Removed from cache")
    }

    fun clearAudioCache() {
        audioCache.clearAll()
        showToast("Audio cache cleared")
    }

    fun startRadio(track: Track) {
        showToast("Starting radio…")
        scope.launch {
            val webRadioDef = async { axioWeb.fetchRecommendations(track.id, track.title, track.artist) }
            val ytRadioDef = async { innerTube.fetchRadioQueue(track.id) }
            val radio = (webRadioDef.await() + ytRadioDef.await())
                .distinctBy { it.id }
                .filterNot { it.id == track.id }
            if (radio.isEmpty()) {
                showToast("No radio tracks found")
                return@launch
            }
            _state.update { s ->
                val cur = s.currentTrack
                if (cur?.id == track.id) {
                    s.copy(queue = listOf(cur) + radio, queueIndex = 0)
                } else {
                    s.copy(queue = listOf(track) + radio, queueIndex = 0)
                }
            }
            showToast("Radio started • ${radio.size} songs")
        }
    }

    suspend fun loadArtistTracks(artistName: String): Pair<String, List<Track>> {
        val (name, tracks) = axioWeb.fetchArtistTopTracks(artistName)
        if (tracks.isNotEmpty()) return name to tracks
        val fallback = runCatching { innerTube.searchSongs(artistName.substringBefore(",").trim()) }.getOrDefault(emptyList())
        return name.ifBlank { artistName } to fallback
    }

    suspend fun loadAlbumTracks(track: Track): Pair<String, List<Track>> {
        val (name, tracks) = axioWeb.fetchAlbumForTrack(track.title, track.artist)
        return name.ifBlank { track.title } to tracks
    }

    fun clearHistory() {
        store.clearHistory()
        _state.update { it.copy(history = emptyList()) }
        showToast("Listening history cleared")
    }

    fun clearLyricsCache() {
        scope.launch(Dispatchers.IO) {
            runCatching { File(context.filesDir, "lyrics_cache").deleteRecursively() }
        }
        showToast("Lyrics cache cleared")
    }

    fun selectLyricSource(index: Int) {
        _state.update { it.copy(selectedLyricIndex = index.coerceIn(0, (it.lyricsSources.size - 1).coerceAtLeast(0))) }
    }

    fun adjustLyricsOffset(deltaMs: Long) {
        val next = if (deltaMs == 0L) 0L else _state.value.lyricsOffsetMs + deltaMs
        store.saveLyricsOffsetMs(next)
        _state.update { it.copy(lyricsOffsetMs = next) }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = transform(_state.value.settings)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
    }

    fun setPlayerStyle(style: PlayerStyle) = updateSettings { it.copy(playerStyle = style) }

    fun saveAuth(cookie: String) {
        val cleaned = cookie.trim()
        if (cleaned.isBlank()) return
        store.saveAuth(cleaned)
        _state.update { it.copy(isLoggedIn = true, authVerifying = true) }
        scope.launch {
            val profile = innerTube.fetchAccountInfo(cleaned)
            if (profile != null) {
                store.saveAccountProfile(profile)
                _state.update { it.copy(isLoggedIn = true, accountProfile = profile, authVerifying = false) }
                val who = profile.name.ifBlank { profile.email.ifBlank { "Google Account" } }
                showToast("Signed in as $who — syncing your feed…")
            } else {
                val fallback = AccountProfile(name = "YouTube Music Account", email = "Session saved")
                store.saveAccountProfile(fallback)
                _state.update { it.copy(isLoggedIn = true, accountProfile = fallback, authVerifying = false) }
                showToast("Connected — syncing your YouTube Music feed…")
            }
            loadInitialHome()
        }
    }

    fun refreshAccountInfo(silent: Boolean = false) {
        val cookie = store.getAuthCookie()
        if (cookie.isBlank()) return
        scope.launch {
            if (!silent) _state.update { it.copy(authVerifying = true) }
            val profile = innerTube.fetchAccountInfo(cookie)
            if (profile != null) {
                store.saveAccountProfile(profile)
                _state.update { it.copy(accountProfile = profile, authVerifying = false) }
                if (!silent) showToast("Synced ${profile.name.ifBlank { "account" }}")
            } else {
                _state.update { it.copy(authVerifying = false) }
                if (!silent) showToast("Session active (profile details hidden)")
            }
        }
    }

    fun syncLibrary() {
        if (store.getAuthCookie().isBlank()) {
            showToast("Sign in with Google first to sync your library")
            return
        }
        if (_state.value.librarySyncing) return
        scope.launch {
            _state.update { it.copy(librarySyncing = true) }
            val likesDef = async { innerTube.fetchLikedSongs() }
            val plDef = async { innerTube.fetchAccountPlaylists() }
            val artDef = async { innerTube.fetchLibraryArtists() }
            val histDef = async { innerTube.fetchAccountHistory() }
            val ytLikes = likesDef.await()
            val ytPl = plDef.await()
            val ytArt = artDef.await()
            val ytHist = histDef.await()
            if (ytLikes.isNotEmpty()) {
                val merged = (ytLikes + store.getLikes()).distinctBy { it.id }
                store.saveLikes(merged)
                _state.update { it.copy(likes = merged) }
            }
            if (ytHist.isNotEmpty()) {
                val merged = (ytHist + store.getHistory()).distinctBy { it.id }.take(100)
                store.saveHistory(merged)
                _state.update { it.copy(history = merged) }
            }
            if (ytPl.isNotEmpty()) {
                val localOnly = store.getPlaylists().filterNot { it.isRemote }
                val merged = (localOnly + ytPl).distinctBy { it.id }
                store.savePlaylists(merged)
                _state.update { it.copy(playlists = merged) }
            }
            if (ytArt.isNotEmpty()) {
                _state.update { it.copy(artists = (ytArt + it.artists).distinctBy { a -> a.name.lowercase() }) }
            }
            _state.update { it.copy(librarySyncing = false) }
            if (ytLikes.isEmpty() && ytPl.isEmpty() && ytArt.isEmpty()) {
                val why = innerTube.lastPlaylistError.ifBlank { "try signing in again" }
                showToast("Library sync failed: $why")
            } else {
                showToast("Synced ${ytLikes.size} likes, ${ytPl.size} playlists, ${ytArt.size} artists")
            }
        }
    }

    fun signOut() {
        store.clearAuth()
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
        _state.update { it.copy(isLoggedIn = false, accountProfile = AccountProfile(), authVerifying = false) }
        showToast("Signed out")
        loadInitialHome()
    }

    fun checkForUpdates(silent: Boolean = false) {
        if (!silent && _state.value.updateChecking) return
        scope.launch {
            if (!silent) _state.update { it.copy(updateChecking = true) }
            when (val res = updater.checkForUpdate()) {
                is UpdateCheckResult.Available -> {
                    _state.update { it.copy(updateChecking = false, availableUpdate = res.release) }
                }
                UpdateCheckResult.UpToDate -> {
                    _state.update { it.copy(updateChecking = false, availableUpdate = null) }
                    if (!silent) showToast("You're on the latest version (v${BuildConfig.VERSION_NAME})")
                }
                is UpdateCheckResult.Error -> {
                    _state.update { it.copy(updateChecking = false) }
                    if (!silent) showToast(res.reason)
                }
            }
        }
    }

    fun installAvailableUpdate() {
        val rel = _state.value.availableUpdate ?: return
        _state.update { it.copy(updateDownloadProgress = 0f) }
        scope.launch {
            when (val res = updater.downloadAndInstall(rel) { p ->
                _state.update { it.copy(updateDownloadProgress = p) }
            }) {
                InstallResult.Started -> {
                    _state.update { it.copy(updateDownloadProgress = null) }
                }
                InstallResult.PermissionRequired -> {
                    _state.update { it.copy(updateDownloadProgress = null) }
                    showToast("Allow 'Install unknown apps', then tap Update Now again")
                }
                is InstallResult.Failed -> {
                    _state.update { it.copy(updateDownloadProgress = null) }
                    showToast(res.reason)
                }
            }
        }
    }

    fun openReleaseUrl(url: String) {
        if (!updater.openUrl(url)) showToast("Couldn't open browser")
    }

    fun openReleasesPage() {
        if (!updater.openReleasesPage()) showToast("Couldn't open GitHub Releases")
    }

    fun dismissUpdate() {
        _state.update { it.copy(availableUpdate = null) }
    }

    fun showToast(msg: String) {
        _state.update { it.copy(toast = msg) }
        scope.launch {
            delay(2300L)
            _state.update { if (it.toast == msg) it.copy(toast = null) else it }
        }
    }

    fun release() {
        stopTicker()
        playJob?.cancel()
        homeJob?.cancel()
        lyricsJob?.cancel()
        posterJob?.cancel()
        radioJob?.cancel()
        cacheJob?.cancel()
        searchJob?.cancel()
        mediaController?.release()
        localPlayer?.release()
    }
}
