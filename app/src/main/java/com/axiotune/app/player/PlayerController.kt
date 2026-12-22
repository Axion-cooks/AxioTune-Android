package com.axiotune.app.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.axiotune.app.data.AppStore
import com.axiotune.app.data.AppUpdater
import com.axiotune.app.data.InnerTubeClient
import com.axiotune.app.data.LyricsClient
import com.axiotune.app.data.OfflineDownloadManager
import com.axiotune.app.model.DownloadRecord
import com.axiotune.app.model.LyricSource
import com.axiotune.app.model.MoodTile
import com.axiotune.app.model.PlayerStyle
import com.axiotune.app.model.ReleaseInfo
import com.axiotune.app.model.RepeatMode
import com.axiotune.app.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlayerUiState(
    val currentTrack: Track? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val queue: List<Track> = emptyList(),
    val queueIndex: Int = -1,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val likes: List<Track> = emptyList(),
    val history: List<Track> = emptyList(),
    val downloads: List<DownloadRecord> = emptyList(),
    val downloadProgress: Map<String, Float> = emptyMap(),
    val lyricsSources: List<LyricSource> = emptyList(),
    val selectedLyricIndex: Int = 0,
    val lyricsLoading: Boolean = false,
    val lyricsOffsetMs: Long = 0L,
    val playerStyle: PlayerStyle = PlayerStyle.CLASSIC,
    val quickPicks: List<Track> = emptyList(),
    val pickedForNow: List<Track> = emptyList(),
    val exploreTracks: List<Track> = emptyList(),
    val searchResults: List<Track> = emptyList(),
    val isSearching: Boolean = false,
    val isLoggedIn: Boolean = false,
    val accountEmail: String = "",
    val availableUpdate: ReleaseInfo? = null,
    val updateChecking: Boolean = false,
    val updateDownloadProgress: Float? = null,
    val toast: String? = null
)

class PlayerController(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store = AppStore(context)
    private val innerTube = InnerTubeClient(store)
    private val lyricsClient = LyricsClient(context)
    val updater = AppUpdater(context)
    private val downloader = OfflineDownloadManager(context, store, innerTube, lyricsClient)

    private var mediaController: MediaController? = null
    private var localPlayer: ExoPlayer? = null
    private var tickerJob: Job? = null
    private var playJob: Job? = null
    private var searchJob: Job? = null

    val moods: List<MoodTile> = listOf(
        MoodTile("Chill", "chill lo-fi acoustic hits", 0xFFB5452F),
        MoodTile("Focus", "deep focus ambient instrumental", 0xFF2E4A6B),
        MoodTile("Workout", "high energy workout gym hits", 0xFF5B6B4E),
        MoodTile("Late Night", "late night r&b drive", 0xFF1F4A4A),
        MoodTile("Party", "dance party pop hits", 0xFF9C2F43),
        MoodTile("Desi Hits", "trending hindi bollywood hits", 0xFF7A5228),
        MoodTile("Romantic", "romantic love songs", 0xFF8F3B58),
        MoodTile("Sleep", "peaceful sleep ambient piano", 0xFF6A3D6B)
    )

    private val _state = MutableStateFlow(
        PlayerUiState(
            likes = store.getLikes(),
            history = store.getHistory(),
            downloads = store.getDownloads(),
            lyricsOffsetMs = store.getLyricsOffsetMs(),
            playerStyle = store.getPlayerStyle(),
            quickPicks = store.getCachedHome(),
            isLoggedIn = store.getAuthCookie().isNotBlank(),
            accountEmail = store.getAccountEmail()
        )
    )
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    init {
        connectService()
        loadInitialHome()
        checkForUpdates(silent = true)
    }

    private fun connectService() {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            runCatching {
                mediaController = future.get()
                mediaController?.addListener(playerListener)
            }.onFailure {
                // Graceful fallback to in-process ExoPlayer if service bind fails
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
            val dur = p?.duration?.takeIf { it > 0 } ?: 0L
            _state.update { it.copy(isBuffering = buffering, durationMs = dur) }
            if (playbackState == Player.STATE_ENDED) {
                handleTrackEnded()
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
                delay(180L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    fun loadInitialHome() {
        scope.launch {
            val q1 = innerTube.searchSongs("Top Global Pop Hits 2026")
            val q2 = innerTube.searchSongs("Trending Hindi Indie Pop Hits")
            val q3 = innerTube.searchSongs("Late Night Chill R&B Hits")
            val combinedQuick = (q1.take(10) + q2.take(6)).distinctBy { it.id }
            val combinedPicked = (q2 + q3).distinctBy { it.id }
            if (combinedQuick.isNotEmpty()) {
                store.saveCachedHome(combinedQuick)
                _state.update {
                    it.copy(
                        quickPicks = combinedQuick,
                        pickedForNow = combinedPicked,
                        exploreTracks = q3.ifEmpty { combinedQuick }
                    )
                }
            }
        }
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
            val results = innerTube.searchSongs(query)
            _state.update { it.copy(searchResults = results, isSearching = false) }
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

        // Parallel radio queue fill
        if (replaceQueue) {
            scope.launch {
                val radio = innerTube.fetchRadioQueue(track.id)
                if (_state.value.currentTrack?.id == track.id && radio.isNotEmpty()) {
                    _state.update { s ->
                        val existing = s.queue.map { it.id }.toSet()
                        val merged = s.queue + radio.filterNot { it.id in existing }
                        s.copy(queue = merged)
                    }
                }
            }
        }

        // Offline-first audio playback
        playJob = scope.launch {
            val localFile = downloader.getLocalFile(track.id)
            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setArtworkUri(track.coverUrl.takeIf { it.isNotBlank() }?.let(Uri::parse))
                .build()

            if (localFile != null) {
                val item = MediaItem.Builder()
                    .setMediaId(track.id)
                    .setUri(Uri.fromFile(localFile))
                    .setMediaMetadata(metadata)
                    .build()
                setAndPlay(item, customUa = null)
                return@launch
            }

            val stream = innerTube.resolveStream(track.id)
            if (stream == null) {
                _state.update { it.copy(isBuffering = false) }
                showToast("Couldn't stream track — try another or retry")
                return@launch
            }
            val item = MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(stream.url)
                .setMediaMetadata(metadata)
                .build()
            setAndPlay(item, customUa = stream.userAgent)
        }
    }

    private fun setAndPlay(item: MediaItem, customUa: String?) {
        val player = activePlayer() ?: return
        if (player is ExoPlayer && customUa != null) {
            val httpFactory = DefaultHttpDataSource.Factory()
                .setUserAgent(customUa)
                .setAllowCrossProtocolRedirects(true)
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
        } else {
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
        showToast("Downloading ${track.title}...")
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

    fun selectLyricSource(index: Int) {
        _state.update { it.copy(selectedLyricIndex = index.coerceIn(0, (it.lyricsSources.size - 1).coerceAtLeast(0))) }
    }

    fun adjustLyricsOffset(deltaMs: Long) {
        val next = if (deltaMs == 0L) 0L else _state.value.lyricsOffsetMs + deltaMs
        store.saveLyricsOffsetMs(next)
        _state.update { it.copy(lyricsOffsetMs = next) }
    }

    fun setPlayerStyle(style: PlayerStyle) {
        store.savePlayerStyle(style)
        _state.update { it.copy(playerStyle = style) }
    }

    fun saveAuth(cookie: String, email: String) {
        store.saveAuthCookie(cookie, email)
        _state.update { it.copy(isLoggedIn = cookie.isNotBlank(), accountEmail = email) }
        showToast("Signed in to YouTube Music")
    }

    fun signOut() {
        store.clearAuth()
        _state.update { it.copy(isLoggedIn = false, accountEmail = "") }
        showToast("Signed out")
    }

    fun checkForUpdates(silent: Boolean = false) {
        scope.launch {
            if (!silent) _state.update { it.copy(updateChecking = true) }
            val release = updater.checkForUpdate()
            _state.update { it.copy(updateChecking = false, availableUpdate = release) }
            if (!silent && release == null) showToast("You're on the latest version")
        }
    }

    fun installAvailableUpdate() {
        val rel = _state.value.availableUpdate ?: return
        _state.update { it.copy(updateDownloadProgress = 0f) }
        scope.launch {
            val ok = updater.downloadAndInstall(rel) { p ->
                _state.update { it.copy(updateDownloadProgress = p) }
            }
            _state.update { it.copy(updateDownloadProgress = null) }
            if (!ok) showToast("Update download failed")
        }
    }

    fun dismissUpdate() {
        _state.update { it.copy(availableUpdate = null) }
    }

    fun showToast(msg: String) {
        _state.update { it.copy(toast = msg) }
        scope.launch {
            delay(2100L)
            _state.update { if (it.toast == msg) it.copy(toast = null) else it }
        }
    }

    fun release() {
        stopTicker()
        mediaController?.release()
        localPlayer?.release()
    }
}
