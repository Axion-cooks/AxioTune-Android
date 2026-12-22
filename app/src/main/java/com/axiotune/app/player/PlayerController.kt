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
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.axiotune.app.BuildConfig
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

data class PlayerUiState(
    val currentTrack: Track? = null,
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
    private val downloader = OfflineDownloadManager(context, store, innerTube, lyricsClient)

    private var mediaController: MediaController? = null
    private var localPlayer: ExoPlayer? = null
    private var tickerJob: Job? = null
    private var playJob: Job? = null
    private var searchJob: Job? = null
    private var currentClientName: String = ""
    private var failedClientsForTrack: MutableSet<String> = mutableSetOf()
    private var lastTrackIdAttempted: String = ""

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
            if (track.id == lastTrackIdAttempted && currentClientName.isNotBlank() && failedClientsForTrack.size < 4) {
                failedClientsForTrack.add(currentClientName)
                retryStreamWithFallback(track)
            } else {
                _state.update { it.copy(isBuffering = false, isPlaying = false) }
                showToast("Stream error: ${error.errorCodeName.replace("ERROR_CODE_", "").lowercase().replace('_', ' ')}")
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
                delay(33L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    fun loadInitialHome() {
        scope.launch {
            val seedArtists = (_state.value.likes.take(4).map { it.artist } +
                _state.value.history.take(3).map { it.artist })
                .filter { it.isNotBlank() && it != "Unknown" }
                .distinct()
            val histIds = _state.value.history.take(10).map { it.id }

            // Launch AxioTune Web backend (/api/home + /api/trending) + InnerTube queries in parallel
            val webHomeDef = async { axioWeb.fetchHome(seedArtists, histIds) }
            val webTrendDef = async { axioWeb.fetchTrending() }

            if (store.getAuthCookie().isNotBlank()) {
                val authHomeDef = async { innerTube.fetchAuthenticatedHome() }
                val ytLikesDeferred = async { innerTube.fetchLikedSongs() }
                val ytHistDeferred = async { innerTube.fetchAccountHistory() }
                val ytPlDeferred = async { innerTube.fetchAccountPlaylists() }
                val ytLikes = ytLikesDeferred.await()
                val ytHist = ytHistDeferred.await()
                val ytPl = ytPlDeferred.await()

                if (ytLikes.isNotEmpty()) {
                    val mergedLikes = (ytLikes + store.getLikes()).distinctBy { it.id }
                    store.saveLikes(mergedLikes)
                    _state.update { it.copy(likes = mergedLikes) }
                }
                if (ytHist.isNotEmpty()) {
                    val mergedHist = (ytHist + store.getHistory()).distinctBy { it.id }.take(50)
                    _state.update { it.copy(history = mergedHist) }
                }
                if (ytPl.isNotEmpty()) {
                    val mergedPl = (store.getPlaylists() + ytPl).distinctBy { it.id }
                    store.savePlaylists(mergedPl)
                    _state.update { it.copy(playlists = mergedPl) }
                }

                val authHome = authHomeDef.await()
                val webHome = webHomeDef.await()
                val webTrend = webTrendDef.await()
                if (authHome != null && authHome.quickPicks.isNotEmpty()) {
                    val mergedQuick = (authHome.quickPicks + webHome?.quickPicks.orEmpty()).distinctBy { it.id }.take(24)
                    val mergedPicked = (authHome.pickedForNow + webHome?.pickedForNow.orEmpty() + webTrend).distinctBy { it.id }.take(28)
                    val mergedHits = (webTrend + authHome.quickPicks).distinctBy { it.id }.take(20)
                    val mergedRel = (authHome.newReleases + webHome?.newReleases.orEmpty()).distinctBy { it.id }.take(20)
                    val mergedArtists = (authHome.artists + webHome?.artists.orEmpty()).distinctBy { it.name.lowercase() }
                    val mixes = buildCuratedMixes(mergedQuick, mergedPicked, mergedHits, mergedRel)
                    store.saveCachedHome(mergedQuick)
                    _state.update {
                        it.copy(
                            quickPicks = mergedQuick,
                            pickedForNow = mergedPicked,
                            mixes = mixes,
                            topHits = mergedHits,
                            newReleases = mergedRel,
                            lateNightTracks = (mergedRel + mergedPicked.reversed()).distinctBy { t -> t.id }.take(16),
                            artists = mergedArtists,
                            exploreTracks = mergedRel.ifEmpty { mergedQuick }
                        )
                    }
                    return@launch
                }
            }

            // Guest / curated rich home combining AxioTune Web API + InnerTube curated queries
            val q1Def = async { innerTube.searchSongs("Top Global Pop Hits") }
            val q2Def = async { innerTube.searchSongs("Trending Hindi Indie Pop") }
            val q3Def = async { innerTube.searchSongs("Late Night Chill R&B") }
            val q4Def = async { innerTube.searchSongs("Hip Hop Trap Hits") }
            val artDef = async { innerTube.searchArtists("The Weeknd Billie Eilish Arijit Singh Tame Impala Travis Scott") }

            val webHome = webHomeDef.await()
            val webTrend = webTrendDef.await()
            val q1 = q1Def.await()
            val q2 = q2Def.await()
            val q3 = q3Def.await()
            val q4 = q4Def.await()
            val artists = (webHome?.artists.orEmpty() + artDef.await()).distinctBy { it.name.lowercase() }

            val combinedQuick = (webHome?.quickPicks.orEmpty() + q1.take(10) + q2.take(10)).distinctBy { it.id }.take(24)
            val picked = (webHome?.pickedForNow.orEmpty() + q2 + q3.take(8) + q1.drop(6)).distinctBy { it.id }.take(28)
            val topHits = (webTrend + q1 + q4.take(6)).distinctBy { it.id }.take(20)
            val releases = (webHome?.newReleases.orEmpty() + q4 + q3).distinctBy { it.id }.take(20)
            val lateNight = (q3 + q2.reversed()).distinctBy { it.id }.take(16)
            val mixes = buildCuratedMixes(combinedQuick, picked, q4, q3, webHome?.shelves.orEmpty())

            if (combinedQuick.isNotEmpty()) {
                store.saveCachedHome(combinedQuick)
                _state.update {
                    it.copy(
                        quickPicks = combinedQuick,
                        pickedForNow = picked,
                        mixes = mixes,
                        topHits = topHits,
                        newReleases = releases,
                        lateNightTracks = lateNight,
                        artists = artists,
                        exploreTracks = releases.ifEmpty { combinedQuick }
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
        webShelves: List<Pair<String, List<Track>>> = emptyList()
    ): List<MusicMix> {
        val out = mutableListOf<MusicMix>()
        val palette = listOf(
            0xFF6B2D5C to 0xFF1E1326,
            0xFF1D4E89 to 0xFF0E1D33,
            0xFF8C2F39 to 0xFF281016,
            0xFF2A6F4E to 0xFF0F261B,
            0xFF7B4B1E to 0xFF24160A
        )
        val discoverPool = (_state.value.likes.take(6) + picked.take(10) + quick.take(8)).distinctBy { it.id }
        if (discoverPool.isNotEmpty()) {
            out.add(
                MusicMix(
                    id = "mix_discover",
                    title = "Discover Mix",
                    subtitle = "${discoverPool.size} curated tracks",
                    coverUrl = discoverPool.first().coverUrl,
                    gradientTop = palette[0].first,
                    gradientBottom = palette[0].second,
                    tracks = discoverPool
                )
            )
        }
        if (chill.isNotEmpty()) {
            out.add(
                MusicMix(
                    id = "mix_chill",
                    title = "Late Night Mix",
                    subtitle = "${chill.size} ambient & R&B picks",
                    coverUrl = chill.first().coverUrl,
                    gradientTop = palette[1].first,
                    gradientBottom = palette[1].second,
                    tracks = chill
                )
            )
        }
        if (hits.isNotEmpty()) {
            out.add(
                MusicMix(
                    id = "mix_energy",
                    title = "Hip-Hop & Energy",
                    subtitle = "${hits.size} high-energy tracks",
                    coverUrl = hits.first().coverUrl,
                    gradientTop = palette[2].first,
                    gradientBottom = palette[2].second,
                    tracks = hits
                )
            )
        }
        webShelves.take(2).forEachIndexed { idx, (title, tracks) ->
            if (tracks.size >= 4) {
                val p = palette[(idx + 3) % palette.size]
                out.add(
                    MusicMix(
                        id = "mix_web_$idx",
                        title = title,
                        subtitle = "${tracks.size} tracks • AxioTune",
                        coverUrl = tracks.first().coverUrl,
                        gradientTop = p.first,
                        gradientBottom = p.second,
                        tracks = tracks
                    )
                )
            }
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
        scope.launch {
            val sources = lyricsClient.fetchSources(track)
            if (_state.value.currentTrack?.id == track.id) {
                _state.update {
                    it.copy(lyricsSources = sources, selectedLyricIndex = 0, lyricsLoading = false)
                }
            }
        }

        // Parallel radio queue fill: prefer AxioTune Web /api/recommendations + InnerTube radio
        if (replaceQueue && _state.value.settings.autoplay) {
            scope.launch {
                val webRadioDef = async { axioWeb.fetchRecommendations(track.id, track.title, track.artist) }
                val ytRadioDef = async { innerTube.fetchRadioQueue(track.id) }
                val webRadio = webRadioDef.await()
                val ytRadio = ytRadioDef.await()
                val radio = (webRadio + ytRadio).distinctBy { it.id }
                if (_state.value.currentTrack?.id == track.id && radio.isNotEmpty()) {
                    _state.update { s ->
                        val existing = s.queue.map { it.id }.toSet()
                        s.copy(queue = s.queue + radio.filterNot { it.id in existing })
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
        val lookup = innerTube.resolveStreamDiagnostic(
            videoId = track.id,
            quality = quality,
            excludeClients = failedClientsForTrack
        )
        val stream = lookup.result ?: axioWeb.fetchStreamFallback(track.id, track.title, track.artist)
        if (stream == null) {
            _state.update { it.copy(isBuffering = false, isPlaying = false) }
            showToast("Can't stream (${lookup.reason.take(42)})")
            return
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
    }

    private fun buildMetadata(track: Track): MediaMetadata = MediaMetadata.Builder()
        .setTitle(track.title)
        .setArtist(track.artist)
        .setArtworkUri(track.coverUrl.takeIf { it.isNotBlank() }?.let(Uri::parse))
        .build()

    private fun setAndPlay(item: MediaItem, userAgent: String?, origin: String) {
        if (!userAgent.isNullOrBlank()) {
            StreamHeaders.userAgent = userAgent
            StreamHeaders.origin = origin
        }
        val player = activePlayer() ?: return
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

    fun createPlaylist(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val pl = LocalPlaylist(id = UUID.randomUUID().toString(), name = clean)
        val next = listOf(pl) + _state.value.playlists
        store.savePlaylists(next)
        _state.update { it.copy(playlists = next) }
        showToast("Created \"$clean\"")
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
            val rec = downloader.downloadTrack(track) { p ->
                _state.update { it.copy(downloadProgress = it.downloadProgress + (track.id to p)) }
            }
            _state.update { s ->
                val map = s.downloadProgress.toMutableMap().apply { remove(track.id) }
                s.copy(downloadProgress = map, downloads = store.getDownloads())
            }
            showToast(if (rec != null) "Saved offline" else "Download failed")
        }
    }

    fun deleteDownload(trackId: String) {
        val next = downloader.deleteDownload(trackId)
        _state.update { it.copy(downloads = next) }
        showToast("Removed offline copy")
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
        mediaController?.release()
        localPlayer?.release()
    }
}
