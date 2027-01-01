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
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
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
import com.axiotune.app.data.NetworkClient
import com.axiotune.app.data.OfflineDownloadManager
import com.axiotune.app.data.UpdateCheckResult
import com.axiotune.app.model.AccountProfile
import com.axiotune.app.model.AppSettings
import com.axiotune.app.model.ArtistItem
import com.axiotune.app.model.ArtistPageData
import com.axiotune.app.model.DownloadRecord
import com.axiotune.app.model.HomeItemKind
import com.axiotune.app.model.HomeShelf
import com.axiotune.app.model.HomeShelfItem
import com.axiotune.app.model.HomeShelfLayout
import com.axiotune.app.model.LocalPlaylist
import com.axiotune.app.model.LyricSource
import com.axiotune.app.model.MoodTile
import com.axiotune.app.model.MusicMix
import com.axiotune.app.model.PlayerStyle
import com.axiotune.app.model.ReleaseInfo
import com.axiotune.app.model.RepeatMode
import com.axiotune.app.model.SearchCategory
import com.axiotune.app.model.Track
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class ActiveDownload(
    val track: Track,
    val progress: Float,
    val bytesRead: Long = 0L,
    val totalBytes: Long = 0L
)

data class FailedDownload(
    val track: Track,
    val reason: String
)

data class PlayerUiState(
    val currentTrack: Track? = null,
    val livePosterUrl: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val streamBitrateKbps: Int = 0,
    val streamSourceLabel: String = "",
    val queue: List<Track> = emptyList(),
    val queueIndex: Int = -1,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val likes: List<Track> = emptyList(),
    val followedArtists: List<ArtistItem> = emptyList(),
    val history: List<Track> = emptyList(),
    val playCounts: Map<String, Int> = emptyMap(),
    val playlists: List<LocalPlaylist> = emptyList(),
    val downloads: List<DownloadRecord> = emptyList(),
    val downloadProgress: Map<String, Float> = emptyMap(),
    val downloadingTracks: List<ActiveDownload> = emptyList(),
    val failedDownloads: List<FailedDownload> = emptyList(),
    val lyricsSources: List<LyricSource> = emptyList(),
    val selectedLyricIndex: Int = 0,
    val lyricsLoading: Boolean = false,
    val lyricsOffsetMs: Long = 0L,
    val settings: AppSettings = AppSettings(),
    val homeShelves: List<HomeShelf> = emptyList(),
    val homePersonalized: Boolean = false,
    val isHomeRefreshing: Boolean = false,
    val quickPicks: List<Track> = emptyList(),
    val pickedForNow: List<Track> = emptyList(),
    val mixes: List<MusicMix> = emptyList(),
    val topHits: List<Track> = emptyList(),
    val newReleases: List<Track> = emptyList(),
    val lateNightTracks: List<Track> = emptyList(),
    val artists: List<ArtistItem> = emptyList(),
    val exploreTracks: List<Track> = emptyList(),
    val searchCategory: SearchCategory = SearchCategory.SONGS,
    val searchResults: List<Track> = emptyList(),
    val searchVideos: List<Track> = emptyList(),
    val searchAlbums: List<HomeShelfItem> = emptyList(),
    val searchPlaylists: List<HomeShelfItem> = emptyList(),
    val searchArtists: List<ArtistItem> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val recentSearchedTracks: List<Track> = emptyList(),
    val isSearching: Boolean = false,
    val isLoggedIn: Boolean = false,
    val accountProfile: AccountProfile = AccountProfile(),
    val authVerifying: Boolean = false,
    val librarySyncing: Boolean = false,
    val availableUpdate: ReleaseInfo? = null,
    val updateChecking: Boolean = false,
    val updateDownloadProgress: Float? = null,
    val sleepTimerRemainingSec: Int? = null,
    val audioCacheCount: Int = 0,
    val audioCacheBytes: Long = 0L,
    val isMoodLoading: Boolean = false,
    val playbackDiag: String = "Idle",
    val nextPreloadDiag: String = "",
    val importProgressText: String = "",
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
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var localPlayer: ExoPlayer? = null
    @Volatile private var tickerJob: Job? = null
    @Volatile private var highFreqTickerEnabled: Boolean = false
    private var lastPublishedSec: Long = -1L
    private var lastPublishedDur: Long = -1L

    fun setPlayerOverlayActive(active: Boolean) {
        highFreqTickerEnabled = active
        if (active) {
            val p = activePlayer()
            if (p != null) {
                val pos = p.currentPosition.coerceAtLeast(0L)
                val dur = p.duration.takeIf { it > 0 } ?: _state.value.durationMs
                lastPublishedSec = pos / 1000L
                lastPublishedDur = dur
                _state.update { it.copy(positionMs = pos, durationMs = dur) }
            }
        }
    }
    private var playJob: Job? = null
    private var homeJob: Job? = null
    private var lyricsJob: Job? = null
    private var posterJob: Job? = null
    private var radioJob: Job? = null
    private var preloadJob: Job? = null
    private var endWaitJob: Job? = null
    private var historyReportJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var playbackWatchdogJob: Job? = null
    private var searchJob: Job? = null
    private var moodJob: Job? = null
    private var toastJob: Job? = null
    private val activeDownloadJobs: ConcurrentHashMap<String, Job> = ConcurrentHashMap()
    private val pendingUnlikeIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private data class PendingPlayback(
        val item: MediaItem,
        val userAgent: String?,
        val origin: String,
        val startPositionMs: Long = 0L
    )
    private var pendingPlayback: PendingPlayback? = null
    @Volatile private var isConnectingService: Boolean = false
    @Volatile private var isReleased: Boolean = false
    @Volatile private var isResolvingTrack: Boolean = false
    @Volatile private var sleepFadeActive: Boolean = false
    @Volatile private var homeAttemptToken: Long = 0L
    @Volatile private var currentClientName: String = ""
    @Volatile private var playbackAttemptToken: Long = 0L
    private val failedClientsForTrack: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val checkedEmptyPlaylistIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val sessionPlayedTracks = mutableListOf<Track>()
    private val positiveCountRe = Regex("\\b([1-9][\\d,]*)\\s*(song|track|video|episode)s?\\b", RegexOption.IGNORE_CASE)
    @Volatile private var lastTrackIdAttempted: String = ""
    @Volatile private var transientRetryCountForTrack: Int = 0
    @Volatile private var pendingPosterTrack: Track? = null
    @Volatile private var preloadedForTrackId: String = ""
    @Volatile private var preloadedNextTrackId: String = ""
    @Volatile private var enqueuedNextTrackId: String = ""
    @Volatile private var enqueuedNextIsRemote: Boolean = false
    @Volatile private var upcomingShuffleIndex: Int = -1
    @Volatile private var preloadBoosted: Boolean = false
    @Volatile private var preloadWakeSignal: CompletableDeferred<Unit>? = null
    @Volatile private var failedPreloadKey: String = ""
    @Volatile private var failedPreloadAtMs: Long = 0L
    @Volatile private var failedPreloadAttempts: Int = 0
    @Volatile private var reportedHistoryForTrackId: String = ""
    @Volatile private var lastYtListenItems: List<HomeShelfItem> = emptyList()
    @Volatile private var lastYtHistoryTracks: List<Track> = emptyList()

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

    private val initialShelves = store.getCachedHomeShelves()
    private val initialCachedHome = store.getCachedHome()
    private val _state = MutableStateFlow(
        PlayerUiState(
            likes = store.getLikes(),
            followedArtists = store.getFollowedArtists(),
            history = store.getHistory(),
            playCounts = store.getPlayCounts(),
            recentSearches = store.getRecentSearches(),
            recentSearchedTracks = store.getSearchedTracks(),
            playlists = store.getPlaylists(),
            downloads = store.getDownloads(),
            lyricsOffsetMs = store.getLyricsOffsetMs(),
            settings = initialSettings,
            homeShelves = initialShelves,
            quickPicks = initialCachedHome,
            isLoggedIn = initialCookie.isNotBlank(),
            accountProfile = store.getAccountProfile()
        )
    )
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val mediaControlDelegate = object : PlaybackService.MediaControlDelegate {
        override fun onSkipNext() = skipNext()
        override fun onSkipPrevious() = skipPrevious()
        override fun onToggleLike() {
            _state.value.currentTrack?.let { toggleLike(it) }
        }
        override fun onCycleRepeat() = cycleRepeat()
    }

    private fun syncNotificationControls() {
        val s = _state.value
        val cur = s.currentTrack
        val liked = cur != null && s.likes.any { it.id == cur.id }
        val hasNext = s.queue.size > 1 || s.settings.autoplay || s.repeatMode != RepeatMode.OFF || s.shuffle
        PlaybackService.syncNotificationState(
            isLiked = liked,
            repeatMode = s.repeatMode,
            hasNext = hasNext
        )
        if (cur != null) {
            com.axiotune.app.widget.AxioTuneWidgetProvider.refreshAll(
                context = context,
                title = cur.title,
                artist = cur.artist,
                isPlaying = s.isPlaying,
                coverUrl = cur.coverUrl,
                isLiked = liked
            )
        }
    }

    init {
        PlaybackService.setControlDelegate(mediaControlDelegate)
        PlaybackService.applyAudioSettings(
            speed = initialSettings.playbackSpeed,
            skipSilence = initialSettings.skipSilence,
            normalizeAudio = initialSettings.normalizeAudio
        )
        syncNotificationControls()
        connectService()
        scope.launch { innerTube.prewarmVisitorData() }
        refreshAudioCacheStats()
        loadInitialHome()
        if (initialCookie.isNotBlank()) {
            refreshAccountInfo(silent = true)
            scope.launch { enrichMissingPlaylistMeta(_state.value.playlists) }
        }
        if (initialSettings.autoCheckUpdates) checkForUpdates(silent = true)
    }

    fun refreshAudioCacheStats() {
        scope.launch(Dispatchers.IO) {
            val count = runCatching { audioCache.cachedCount() }.getOrDefault(0)
            val bytes = runCatching { audioCache.totalCachedBytes() }.getOrDefault(0L)
            _state.update { it.copy(audioCacheCount = count, audioCacheBytes = bytes) }
        }
    }

    private fun connectService() {
        if (isReleased || isConnectingService) return
        if (mediaController?.isConnected == true) return
        isConnectingService = true
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    if (mediaController === controller) {
                        runCatching { controller.removeListener(playerListener) }
                        mediaController = null
                    }
                }
            })
            .buildAsync()
        controllerFuture = future
        future.addListener({
            isConnectingService = false
            if (isReleased) {
                runCatching { future.get()?.release() }
                return@addListener
            }
            runCatching {
                val ctrl = future.get()
                mediaController?.removeListener(playerListener)
                mediaController = ctrl
                ctrl.addListener(playerListener)
                // Release fallback localPlayer if controller connects later to avoid dual audio
                localPlayer?.let { lp ->
                    runCatching {
                        lp.stop()
                        lp.removeListener(playerListener)
                        lp.release()
                    }
                    localPlayer = null
                }
            }.onFailure {
                if (!isReleased && localPlayer == null) {
                    localPlayer = ExoPlayer.Builder(context).build().also {
                        it.addListener(playerListener)
                    }
                }
            }
            if (!isReleased) {
                pendingPlayback?.let { pending ->
                    pendingPlayback = null
                    val expectedId = _state.value.currentTrack?.id
                    if (pending.item.mediaId.isBlank() || expectedId == null || pending.item.mediaId == expectedId) {
                        setAndPlay(pending.item, pending.userAgent, pending.origin, pending.startPositionMs)
                    }
                }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun ensureConnected(): Player? {
        val mc = mediaController
        if (mc != null && mc.isConnected) return mc
        if (mc != null && !mc.isConnected) {
            runCatching { mc.removeListener(playerListener) }
            mediaController = null
        }
        connectService()
        return localPlayer
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) playbackWatchdogJob?.cancel()
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                startTicker()
                startDeferredBackgroundWork()
            } else {
                stopTicker()
            }
            com.axiotune.app.widget.AxioTuneWidgetProvider.refreshAll(
                context = context,
                title = _state.value.currentTrack?.title.orEmpty(),
                artist = _state.value.currentTrack?.artist.orEmpty(),
                isPlaying = isPlaying
            )
            syncNotificationControls()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            val p = activePlayer()
            val curId = _state.value.currentTrack?.id
            val mediaId = p?.currentMediaItem?.mediaId
            if (curId != null && mediaId != null && mediaId != curId) return
            val dur = p?.duration?.takeIf { it > 0 } ?: _state.value.durationMs
            val stateName = when (playbackState) {
                Player.STATE_IDLE -> "IDLE"
                Player.STATE_BUFFERING -> "BUFFERING"
                Player.STATE_READY -> "READY"
                Player.STATE_ENDED -> "ENDED"
                else -> "$playbackState"
            }
            if (playbackState == Player.STATE_READY && p?.playWhenReady == true) {
                playbackWatchdogJob?.cancel()
                PlaybackService.releaseTransitionWakeLock()
                if (curId != null && preloadedForTrackId != curId) {
                    val rem = if (dur > 0L) (dur - (p.currentPosition.coerceAtLeast(0L))).coerceAtLeast(0L) else Long.MAX_VALUE
                    scheduleNextTrackPreload(delayMs = if (rem <= 45_000L) 0L else 1_500L, forceBoost = rem <= 30_000L)
                }
            }
            _state.update {
                it.copy(
                    isBuffering = buffering,
                    durationMs = dur,
                    playbackDiag = "${currentClientName.ifBlank { "local" }} • $stateName"
                )
            }
            if (playbackState == Player.STATE_ENDED && !isResolvingTrack && (curId == null || mediaId == curId)) {
                handleTrackEnded()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) return
            if (isResolvingTrack) return
            val newId = mediaItem?.mediaId ?: return
            if (newId == _state.value.currentTrack?.id) return
            handleAutoTransition(newId)
        }

        override fun onPlayerError(error: PlaybackException) {
            val track = _state.value.currentTrack ?: return
            if (isResolvingTrack) return
            val p = activePlayer()
            val mediaItem = p?.currentMediaItem
            val mediaId = mediaItem?.mediaId
            if (mediaId != null && mediaId != track.id) return
            val resumePosMs = (p?.currentPosition ?: _state.value.positionMs).coerceAtLeast(0L)
            val uriScheme = mediaItem?.localConfiguration?.uri?.scheme
            if (uriScheme == "file") {
                // Corrupt cached/preloaded local file: evict cache and fall back to fresh stream!
                val isPerm = downloader.isPermanentDownload(track.id)
                if (!isPerm) {
                    audioCache.removeFile(track.id)
                    if (track.id == lastTrackIdAttempted && failedClientsForTrack.size < 2) {
                        failedClientsForTrack.add("LOCAL_CACHE")
                        retryStreamWithFallback(track, resumePositionMs = resumePosMs)
                        return
                    }
                }
            }
            val isTransientNetworkError = error.errorCode in intArrayOf(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                PlaybackException.ERROR_CODE_TIMEOUT
            )
            // On transient mid-song network drops/timeouts, retry the SAME working stream
            // from the exact paused position instead of blacklisting its client profile.
            if (isTransientNetworkError &&
                track.id == lastTrackIdAttempted &&
                transientRetryCountForTrack < 2 &&
                currentClientName.isNotBlank() &&
                currentClientName != "LOCAL_PRELOAD"
            ) {
                transientRetryCountForTrack++
                retryStreamWithFallback(track, resumePositionMs = resumePosMs)
                return
            }
            audioCache.invalidateStream(track.id)
            if (track.id == lastTrackIdAttempted && currentClientName.isNotBlank() && failedClientsForTrack.size < 3) {
                failedClientsForTrack.add(currentClientName)
                retryStreamWithFallback(track, resumePositionMs = resumePosMs)
            } else {
                playbackWatchdogJob?.cancel()
                PlaybackService.releaseTransitionWakeLock()
                _state.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        playbackDiag = "ERR ${error.errorCodeName} (${currentClientName.ifBlank { "local" }})"
                    )
                }
                val nice = when (error.errorCodeName) {
                    "ERROR_CODE_IO_BAD_HTTP_STATUS" -> "Stream rejected (HTTP 403/404)"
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
            var lastPreloadCheckMs = 0L
            while (true) {
                val p = activePlayer()
                val curId = _state.value.currentTrack?.id
                val mediaId = p?.currentMediaItem?.mediaId
                if (p != null && (curId == null || mediaId == null || mediaId == curId)) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val dur = p.duration.takeIf { it > 0 } ?: _state.value.durationMs
                    // Gentle crossfade ramp-in / ramp-out when enabled (never override active sleep-timer fade)
                    if (sleepFadeActive) {
                        // Sleep timer owns player.volume while fading out
                    } else if (_state.value.settings.crossfade && dur > 8_000L) {
                        val fadeMs = 2_400f
                        val inGain = (pos / fadeMs).coerceIn(0.08f, 1f)
                        val remaining = (dur - pos).coerceAtLeast(0L)
                        val outGain = (remaining / fadeMs).coerceIn(0.08f, 1f)
                        p.volume = minOf(inGain, outGain)
                    } else if (p.volume < 0.99f) {
                        p.volume = 1f
                    }
                    val posSec = pos / 1000L
                    if (highFreqTickerEnabled || posSec != lastPublishedSec || dur != lastPublishedDur) {
                        lastPublishedSec = posSec
                        lastPublishedDur = dur
                        _state.update { it.copy(positionMs = pos, durationMs = dur) }
                    }
                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastPreloadCheckMs >= 2_000L) {
                        lastPreloadCheckMs = nowMs
                        val st = _state.value
                        val nextNotLocal = enqueuedNextTrackId.isBlank() || enqueuedNextIsRemote
                        if (curId != null && nextNotLocal && preloadJob?.isActive != true &&
                            st.queue.size > 1 && st.repeatMode != RepeatMode.ONE
                        ) {
                            val rem = if (dur > 0L) (dur - pos).coerceAtLeast(0L) else Long.MAX_VALUE
                            scheduleNextTrackPreload(
                                delayMs = if (rem <= 45_000L) 0L else 1_000L,
                                forceBoost = rem <= 35_000L
                            )
                        }
                    }
                }
                delay(if (highFreqTickerEnabled) 80L else 250L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    fun loadInitialHome(refresh: Boolean = false, silent: Boolean = false) {
        if (homeJob?.isActive == true && !refresh) return
        homeJob?.cancel()
        val homeToken = ++homeAttemptToken
        val refreshTick = if (refresh) store.incrementHomeRefreshCount() else store.getHomeRefreshCount()
        if (!silent || _state.value.homeShelves.isEmpty()) {
            _state.update { it.copy(isHomeRefreshing = true) }
        }
        homeJob = scope.launch {
            try {
                val signedIn = store.getAuthCookie().isNotBlank() ||
                    runCatching {
                        val cm = CookieManager.getInstance()
                        cm.getCookie("https://music.youtube.com").orEmpty().contains("SAPISID=") ||
                            cm.getCookie("https://www.youtube.com").orEmpty().contains("SAPISID=")
                    }.getOrDefault(false)

                // Phase A: fetch up to 4 pages of FEmusic_home so Quick picks, Mixed for you, Forgotten favorites, and Similar-to shelves all load
                val ytShelvesDef = async { innerTube.fetchHomeShelves(maxPages = 4) }
                val libJob = if (signedIn) {
                    async {
                        val ytLikesDef = async { innerTube.fetchLikedSongs() }
                        val ytHistDef = async { innerTube.fetchAccountHistory() }
                        val ytPlDef = async { innerTube.fetchAccountPlaylists() }
                        val ytArtDef = async { innerTube.fetchLibraryArtists() }
                        val ytLikes = ytLikesDef.await()
                        val ytHist = ytHistDef.await()
                        val ytPl = ytPlDef.await()
                        val ytLibArtists = ytArtDef.await()

                        if (ytLikes.isNotEmpty()) {
                            val filteredYtLikes = ytLikes.filterNot { it.id in pendingUnlikeIds }
                            val mergedLikes = (filteredYtLikes + store.getLikes()).distinctBy { it.id }
                            store.saveLikes(mergedLikes)
                            _state.update { it.copy(likes = mergedLikes) }
                        }
                        if (ytHist.isNotEmpty()) {
                            lastYtHistoryTracks = ytHist
                            // Keep tracks played in this session on top, then local recent plays, then fresh YT Music history
                            val sessionIds = synchronized(sessionPlayedTracks) { sessionPlayedTracks.toList() }
                            val mergedHist = (sessionIds + store.getHistory().take(6) + ytHist + store.getHistory()).distinctBy { it.id }.take(100)
                            store.saveHistory(mergedHist)
                            _state.update { it.copy(history = mergedHist) }
                        }
                        if (ytPl.isNotEmpty()) {
                            val mergedPl = mergeRemotePlaylists(store.getPlaylists(), ytPl)
                            store.savePlaylists(mergedPl)
                            _state.update { it.copy(playlists = mergedPl) }
                            scope.launch { enrichMissingPlaylistMeta(mergedPl) }
                        }
                        if (ytLibArtists.isNotEmpty()) {
                            _state.update {
                                it.copy(artists = (ytLibArtists + it.artists).distinctBy { a -> a.name.lowercase() })
                            }
                        }
                    }
                } else null

                val rawYtShelves = ytShelvesDef.await()
                val ytListenShelf = rawYtShelves.firstOrNull { it.title.contains("listen again", true) }
                if (ytListenShelf != null && ytListenShelf.items.isNotEmpty()) {
                    lastYtListenItems = ytListenShelf.items
                }
                val needFallback = rawYtShelves.size < 2 && _state.value.homeShelves.isEmpty()
                val qNew = if (needFallback) innerTube.searchSongs("new music releases 2026") else emptyList()
                val qHits = if (needFallback) innerTube.searchSongs("global top hits 2026") else emptyList()

                val baseShelves = buildBaseShelves(rawYtShelves, qNew, qHits, refreshTick)
                if (baseShelves.isNotEmpty()) {
                    publishShelves(baseShelves, signedIn && rawYtShelves.isNotEmpty(), qNew)
                }

                // Phase B (background): wait for signed-in library sync and refresh Listen again in place
                libJob?.await()
                val postLibShelves = mergeListenAgainIntoShelves(
                    shelves = _state.value.homeShelves.ifEmpty { baseShelves },
                    ytListenItems = ytListenShelf?.items.orEmpty().ifEmpty { lastYtListenItems },
                    ytListenId = ytListenShelf?.id.orEmpty(),
                    ytListenBrowseId = ytListenShelf?.moreBrowseId.orEmpty(),
                    refreshTick = refreshTick
                )
                if (postLibShelves.isNotEmpty()) {
                    publishShelves(postLibShelves, signedIn && rawYtShelves.isNotEmpty(), qNew)
                }

                // Phase C (background): build affinity-ranked "Picked for you" from top-played + recent + liked radio seeds.
                // Preserves YouTube Music's own ML-ranked "Song mixes" / "Quick picks" intact whenever present!
                val playCounts = _state.value.playCounts
                val topPlayed = _state.value.history.sortedByDescending { playCounts[it.id] ?: 0 }.take(6)
                val seedPool = (_state.value.history.take(4) + topPlayed + _state.value.likes.take(6)).distinctBy { it.id }
                if (seedPool.isNotEmpty()) {
                    val startOffset = if (refresh && seedPool.size > 3) (refreshTick % (seedPool.size - 2)) else 0
                    val rotatedSeeds = (0 until minOf(3, seedPool.size)).map { idx ->
                        seedPool[(startOffset + idx) % seedPool.size]
                    }.distinctBy { it.id }

                    val mixTracks = rotatedSeeds.map { seed ->
                        async {
                            runCatching { innerTube.fetchRadioQueue(seed.id) }
                                .getOrDefault(emptyList())
                                .filterNot { it.id == seed.id }
                        }
                    }.flatMap { it.await() }
                        .distinctBy { it.id }

                    if (mixTracks.isNotEmpty()) {
                        val listenTopIds = postLibShelves
                            .firstOrNull { it.title.contains("listen again", true) }
                            ?.items?.take(10)?.map { it.id }?.toSet().orEmpty()
                        // Build artist affinity map from user's real listening history, play counts, and likes
                        val artistAffinity = HashMap<String, Int>()
                        _state.value.history.forEachIndexed { i, t ->
                            val a = t.artist.substringBefore(",").substringBefore("&").trim().lowercase()
                            if (a.isNotBlank()) artistAffinity[a] = (artistAffinity[a] ?: 0) + (playCounts[t.id] ?: 1) + (if (i < 10) 2 else 1)
                        }
                        _state.value.likes.forEach { t ->
                            val a = t.artist.substringBefore(",").substringBefore("&").trim().lowercase()
                            if (a.isNotBlank()) artistAffinity[a] = (artistAffinity[a] ?: 0) + 3
                        }
                        val likedIds = _state.value.likes.map { it.id }.toSet()

                        // Rank radio tracks by affinity (gentle artist diversity cap so feed feels curated, not repetitive)
                        val rankedCandidates = mixTracks
                            .filterNot { it.id in listenTopIds }
                            .sortedByDescending { t ->
                                val a = t.artist.substringBefore(",").substringBefore("&").trim().lowercase()
                                val aff = (artistAffinity[a] ?: 0).coerceAtMost(12)
                                val freshBonus = if (t.id in likedIds) 1 else 3 // slight boost to undiscovered tracks
                                val jitter = if (refresh) ((t.id.hashCode() xor refreshTick) and 3) else 0
                                aff * 2 + freshBonus + jitter
                            }
                        // Interleave so the same artist never dominates consecutive slots
                        val diversePicked = mutableListOf<HomeShelfItem>()
                        val usedArtistCount = HashMap<String, Int>()
                        for (t in rankedCandidates) {
                            if (diversePicked.size >= 24) break
                            val a = t.artist.substringBefore(",").substringBefore("&").trim().lowercase()
                            val cnt = usedArtistCount[a] ?: 0
                            if (cnt >= 2) continue
                            usedArtistCount[a] = cnt + 1
                            diversePicked.add(HomeShelfItem(t.id, HomeItemKind.SONG, t.title, t.artist, t.coverUrl, videoId = t.id))
                        }

                        if (diversePicked.size >= 4) {
                            val current = _state.value.homeShelves.toMutableList()
                            // Only fill a local "Song mixes" shelf if YouTube Music didn't provide one
                            if (current.none { it.title.contains("song mix", true) || it.layout == HomeShelfLayout.MIX_POSTERS }) {
                                current.add(
                                    if (current.isNotEmpty()) 1 else 0,
                                    HomeShelf(
                                        id = "personalized_song_mixes",
                                        title = "Song mixes",
                                        layout = HomeShelfLayout.FOUR_ROW_LIST,
                                        items = diversePicked
                                    )
                                )
                            }

                            val pickedShelf = HomeShelf(
                                id = "picked_for_you",
                                title = "Picked for you",
                                layout = HomeShelfLayout.SQUARE_CARDS,
                                items = diversePicked.take(18)
                            )
                            val pIdx = current.indexOfFirst { it.id == "picked_for_you" || it.title.equals("Picked for you", true) }
                            if (pIdx >= 0) current[pIdx] = pickedShelf
                            else {
                                val insertAt = (current.indexOfFirst { it.title.contains("listen again", true) } + 1)
                                    .coerceIn(0, current.size)
                                current.add(insertAt, pickedShelf)
                            }
                            publishShelves(current, signedIn && rawYtShelves.isNotEmpty(), qNew)
                        }
                    }
                }

                if (refresh && !silent) {
                    showToast("Feed refreshed")
                }
            } finally {
                if (homeToken == homeAttemptToken) {
                    _state.update { it.copy(isHomeRefreshing = false) }
                }
            }
        }
    }

    private fun buildBaseShelves(
        rawYtShelves: List<HomeShelf>,
        qNew: List<Track>,
        qHits: List<Track>,
        refreshTick: Int
    ): List<HomeShelf> {
        val out = mutableListOf<HomeShelf>()
        val ytListenIdx = rawYtShelves.indexOfFirst { it.title.contains("listen again", true) }
        val ytListen = rawYtShelves.getOrNull(ytListenIdx)
        val listenItems = buildListenAgainItems(ytListen?.items.orEmpty().ifEmpty { lastYtListenItems }, refreshTick = refreshTick)
        if (listenItems.isNotEmpty()) {
            out.add(
                HomeShelf(
                    id = ytListen?.id ?: "local_listen_again",
                    title = "Listen again",
                    moreBrowseId = ytListen?.moreBrowseId.orEmpty(),
                    layout = HomeShelfLayout.COMPACT_TWO_ROW,
                    items = listenItems
                )
            )
        }
        // Always include a "Picked for you" shelf right after Listen again even before Phase C completes
        val basePicked = buildBasePickedForYou(rawYtShelves, listenItems, refreshTick)
        if (basePicked.size >= 4) {
            out.add(
                HomeShelf(
                    id = "picked_for_you",
                    title = "Picked for you",
                    layout = HomeShelfLayout.SQUARE_CARDS,
                    items = basePicked
                )
            )
        }
        rawYtShelves.forEachIndexed { idx, shelf ->
            if (idx == ytListenIdx || shelf.title.equals("Picked for you", true)) return@forEachIndexed
            // Preserve YouTube Music's exact server ranking instead of shifting top picks out of view!
            out.add(shelf)
        }
        if (rawYtShelves.none { it.title.contains("new release", true) } && qNew.isNotEmpty()) {
            out.add(
                HomeShelf(
                    id = "fallback_new_releases",
                    title = "New releases",
                    layout = HomeShelfLayout.RELEASE_CARDS,
                    items = qNew.take(14).map { t ->
                        HomeShelfItem(t.id, HomeItemKind.SONG, t.title, "Single • ${t.artist}", t.coverUrl, videoId = t.id)
                    }
                )
            )
        }
        if (rawYtShelves.size < 2 && qHits.isNotEmpty()) {
            out.add(
                HomeShelf(
                    id = "fallback_daily_discover",
                    title = "Your daily discover",
                    layout = HomeShelfLayout.FOUR_ROW_LIST,
                    items = qHits.take(16).map { t ->
                        HomeShelfItem(t.id, HomeItemKind.SONG, t.title, t.artist, t.coverUrl, videoId = t.id)
                    }
                )
            )
        }
        return out
    }

    private fun buildBasePickedForYou(
        rawYtShelves: List<HomeShelf>,
        listenItems: List<HomeShelfItem>,
        refreshTick: Int
    ): List<HomeShelfItem> {
        val listenTopIds = listenItems.take(8).map { it.id }.toSet()
        val rng = java.util.Random(refreshTick.toLong() + 17L)
        val pool = mutableListOf<HomeShelfItem>()
        rawYtShelves
            .filterNot { it.title.contains("listen again", true) }
            .forEach { sh -> pool.addAll(sh.items.filter { it.kind == HomeItemKind.SONG }) }
        _state.value.likes.forEach { t ->
            pool.add(HomeShelfItem(t.id, HomeItemKind.SONG, t.title, t.artist, t.coverUrl, videoId = t.id))
        }
        return pool.distinctBy { "${it.kind.name}_${it.id}" }
            .filterNot { it.id in listenTopIds }
            .shuffled(rng)
            .take(18)
    }

    private fun buildListenAgainItems(
        ytItems: List<HomeShelfItem>,
        historyOverride: List<Track>? = null,
        refreshTick: Int = 0
    ): List<HomeShelfItem> = buildList {
        val sessionList = synchronized(sessionPlayedTracks) { sessionPlayedTracks.toList() }
        val hist = historyOverride ?: _state.value.history
        // 1. Songs played right now in this session (always #1)
        sessionList.forEach { t ->
            add(HomeShelfItem(t.id, HomeItemKind.SONG, t.title, "Song • ${t.artist}", t.coverUrl, videoId = t.id))
        }
        // 2. Most recent local plays (survives app restart instead of getting buried behind stale FEmusic_home!)
        hist.take(8).forEach { t ->
            add(HomeShelfItem(t.id, HomeItemKind.SONG, t.title, "Song • ${t.artist}", t.coverUrl, videoId = t.id))
        }
        // 3. Fresh YouTube Music history (so plays from YT Music / other clients sync right in)
        lastYtHistoryTracks.forEach { t ->
            add(HomeShelfItem(t.id, HomeItemKind.SONG, t.title, "Song • ${t.artist}", t.coverUrl, videoId = t.id))
        }
        // 4. YouTube Music Listen again shelf (rotated on manual refresh so pull-to-refresh feels alive)
        val rotatedYt = if (refreshTick > 0 && ytItems.size > 4) {
            val shift = (refreshTick * 2) % ytItems.size
            ytItems.drop(shift) + ytItems.take(shift)
        } else ytItems
        addAll(rotatedYt)
        // 5. Remaining history & likes filler
        hist.drop(8).forEach { t ->
            add(HomeShelfItem(t.id, HomeItemKind.SONG, t.title, "Song • ${t.artist}", t.coverUrl, videoId = t.id))
        }
        if (size < 18) {
            _state.value.likes.forEach { t ->
                add(HomeShelfItem(t.id, HomeItemKind.SONG, t.title, "Song • ${t.artist}", t.coverUrl, videoId = t.id))
            }
        }
    }.distinctBy { "${it.kind.name}_${it.id}" }.take(28)

    private fun mergeListenAgainIntoShelves(
        shelves: List<HomeShelf>,
        ytListenItems: List<HomeShelfItem>,
        ytListenId: String,
        ytListenBrowseId: String,
        historyOverride: List<Track>? = null,
        refreshTick: Int = 0
    ): List<HomeShelf> {
        val listenItems = buildListenAgainItems(ytListenItems, historyOverride, refreshTick)
        if (listenItems.isEmpty()) return shelves
        val next = shelves.toMutableList()
        val idx = next.indexOfFirst { it.title.contains("listen again", true) }
        val updated = HomeShelf(
            id = if (idx >= 0) next[idx].id else ytListenId.ifBlank { "local_listen_again" },
            title = "Listen again",
            moreBrowseId = if (idx >= 0) next[idx].moreBrowseId else ytListenBrowseId,
            layout = HomeShelfLayout.COMPACT_TWO_ROW,
            items = listenItems
        )
        if (idx >= 0) next[idx] = updated else next.add(0, updated)
        return next
    }

    private fun publishShelves(shelves: List<HomeShelf>, personalized: Boolean, fallbackNew: List<Track>) {
        if (shelves.isEmpty()) return
        store.saveCachedHomeShelves(shelves)
        val allSongs = shelves.flatMap { it.items }
            .filter { it.kind == HomeItemKind.SONG }
            .map { it.toTrack() }
            .distinctBy { it.id }
        val ytArtists = shelves.flatMap { it.items }
            .filter { it.kind == HomeItemKind.ARTIST }
            .map { ArtistItem(it.title, it.coverUrl, it.browseId) }
            .distinctBy { it.name.lowercase() }
        val quickPicks = allSongs.take(24).ifEmpty { _state.value.history.take(16) }
        val newReleases = shelves.firstOrNull { it.title.contains("new release", true) }
            ?.items?.filter { it.kind == HomeItemKind.SONG }?.map { it.toTrack() }
            .orEmpty().ifEmpty { fallbackNew }
        val dailyTracks = shelves.firstOrNull { it.title.contains("daily discover", true) }
            ?.items?.filter { it.kind == HomeItemKind.SONG }?.map { it.toTrack() }
            .orEmpty().ifEmpty { quickPicks }
        if (quickPicks.isNotEmpty()) store.saveCachedHome(quickPicks)
        _state.update {
            it.copy(
                homeShelves = shelves,
                homePersonalized = personalized || it.homePersonalized,
                quickPicks = quickPicks,
                pickedForNow = dailyTracks,
                newReleases = newReleases.ifEmpty { it.newReleases },
                artists = (it.artists + ytArtists).distinctBy { a -> a.name.lowercase() }.take(24),
                exploreTracks = newReleases.ifEmpty { it.exploreTracks.ifEmpty { quickPicks } }
            )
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

    fun search(query: String, category: SearchCategory = _state.value.searchCategory) {
        searchJob?.cancel()
        if (query.isBlank()) {
            _state.update {
                it.copy(
                    searchCategory = category,
                    searchResults = emptyList(),
                    searchVideos = emptyList(),
                    searchAlbums = emptyList(),
                    searchPlaylists = emptyList(),
                    searchArtists = emptyList(),
                    isSearching = false
                )
            }
            return
        }
        _state.update { it.copy(searchCategory = category, isSearching = true) }
        searchJob = scope.launch {
            delay(260L)
            when (category) {
                SearchCategory.SONGS -> {
                    // Direct InnerTube returns in ~250-400ms without blocking on Render cold starts
                    val yt = innerTube.searchSongs(query)
                    _state.update { it.copy(searchResults = yt, isSearching = false) }
                }
                SearchCategory.VIDEOS -> {
                    val vids = innerTube.searchVideos(query)
                    _state.update { it.copy(searchVideos = vids, isSearching = false) }
                }
                SearchCategory.ALBUMS -> {
                    val albs = innerTube.searchAlbums(query)
                    _state.update { it.copy(searchAlbums = albs, isSearching = false) }
                }
                SearchCategory.PLAYLISTS -> {
                    val pls = innerTube.searchPlaylists(query)
                    _state.update { it.copy(searchPlaylists = pls, isSearching = false) }
                }
                SearchCategory.ARTISTS -> {
                    val arts = innerTube.searchArtists(query)
                    _state.update { it.copy(searchArtists = arts, isSearching = false) }
                }
            }
        }
    }

    fun recordSearchQuery(query: String) {
        if (query.trim().length < 2) return
        val updated = store.pushSearchQuery(query)
        _state.update { it.copy(recentSearches = updated) }
    }

    fun removeSearchQuery(query: String) {
        val updated = store.removeSearchQuery(query)
        _state.update { it.copy(recentSearches = updated) }
    }

    fun clearRecentSearches() {
        store.clearRecentSearches()
        _state.update { it.copy(recentSearches = emptyList()) }
    }

    fun recordSearchedTrack(track: Track) {
        val updated = store.pushSearchedTrack(track)
        _state.update { it.copy(recentSearchedTracks = updated) }
    }

    fun clearSearchedTracks() {
        store.clearSearchedTracks()
        _state.update { it.copy(recentSearchedTracks = emptyList()) }
    }

    fun loadMood(mood: MoodTile) {
        moodJob?.cancel()
        moodJob = scope.launch {
            _state.update { it.copy(isMoodLoading = true) }
            val results = innerTube.searchSongs(mood.query)
            _state.update { it.copy(exploreTracks = if (results.isNotEmpty()) results else it.exploreTracks, isMoodLoading = false) }
            showToast(if (results.isNotEmpty()) "Loaded ${mood.name}" else "No tracks found for ${mood.name}")
        }
    }

    fun playTrack(track: Track, replaceQueue: Boolean = true, targetQueueIndex: Int = -1) {
        playJob?.cancel()
        lyricsJob?.cancel()
        posterJob?.cancel()
        radioJob?.cancel()
        preloadJob?.cancel()
        endWaitJob?.cancel()
        preloadWakeSignal?.complete(Unit)
        preloadWakeSignal = null
        historyReportJob?.cancel()
        playbackWatchdogJob?.cancel()
        val attempt = ++playbackAttemptToken
        isResolvingTrack = true
        pendingPlayback = null
        lastTrackIdAttempted = track.id
        transientRetryCountForTrack = 0
        pendingPosterTrack = null
        preloadedForTrackId = ""
        preloadedNextTrackId = ""
        clearQueuedNextMediaItem()
        upcomingShuffleIndex = -1
        preloadBoosted = false
        failedPreloadKey = ""
        reportedHistoryForTrackId = ""
        failedClientsForTrack.clear()
        currentClientName = ""

        // Keep ExoPlayer's playWhenReady active during track switches (do NOT call p.pause() here):
        // pausing on song end while in WhatsApp/background drops Media3 foreground priority and audio focus!
        // `isResolvingTrack = true` already blocks stale STATE_ENDED and onPlayerError events.

        val currentQueue = _state.value.queue
        val explicitValidIdx = if (targetQueueIndex in currentQueue.indices && currentQueue[targetQueueIndex].id == track.id) {
            targetQueueIndex
        } else -1
        val existingIdx = if (explicitValidIdx >= 0) explicitValidIdx else currentQueue.indexOfFirst { it.id == track.id }
        val nextQueue = if (!replaceQueue && existingIdx >= 0) currentQueue else listOf(track)
        val nextIndex = if (!replaceQueue && existingIdx >= 0) existingIdx else 0
        val updatedHistory = store.pushHistory(track)
        val updatedPlayCounts = store.getPlayCounts()
        synchronized(sessionPlayedTracks) {
            sessionPlayedTracks.removeAll { it.id == track.id }
            sessionPlayedTracks.add(0, track)
            if (sessionPlayedTracks.size > 20) sessionPlayedTracks.removeAt(sessionPlayedTracks.lastIndex)
        }
        val cachedPoster = if (_state.value.settings.videoPosters) {
            axioWeb.peekLivePosterUrl(track.title, track.artist).orEmpty()
        } else ""

        // Immediately sync the played song into the top of "Listen again" on Home
        val syncedShelves = if (_state.value.homeShelves.isNotEmpty()) {
            val existingListen = _state.value.homeShelves.firstOrNull { it.title.contains("listen again", true) }
            mergeListenAgainIntoShelves(
                shelves = _state.value.homeShelves,
                ytListenItems = lastYtListenItems.ifEmpty { existingListen?.items.orEmpty() },
                ytListenId = existingListen?.id.orEmpty().ifBlank { "local_listen_again" },
                ytListenBrowseId = existingListen?.moreBrowseId.orEmpty(),
                historyOverride = updatedHistory
            ).also { store.saveCachedHomeShelves(it) }
        } else _state.value.homeShelves

        _state.update {
            it.copy(
                currentTrack = track,
                livePosterUrl = cachedPoster,
                isBuffering = true,
                positionMs = 0L,
                durationMs = track.durationMs,
                streamBitrateKbps = 0,
                streamSourceLabel = "Finding audio…",
                playbackDiag = "Resolving ${track.title.take(20)}…",
                queue = nextQueue,
                queueIndex = nextIndex,
                history = updatedHistory,
                playCounts = updatedPlayCounts,
                homeShelves = syncedShelves,
                lyricsSources = emptyList(),
                selectedLyricIndex = 0,
                lyricsLoading = true
            )
        }
        syncNotificationControls()

        // Parallel lyrics fetch
        lyricsJob = scope.launch {
            val sources = lyricsClient.fetchSources(track)
            if (_state.value.currentTrack?.id == track.id) {
                _state.update {
                    it.copy(lyricsSources = sources, selectedLyricIndex = 0, lyricsLoading = false)
                }
            }
        }

        // Defer live poster video download until audio actually begins playing so audio gets full bandwidth first
        if (_state.value.settings.videoPosters && cachedPoster.isBlank()) {
            pendingPosterTrack = track
        }

        // Parallel radio queue fill (yields 1.2s so initial audio buffer gets full bandwidth)
        if (replaceQueue && _state.value.settings.autoplay) {
            radioJob = scope.launch {
                delay(1_200L)
                if (_state.value.currentTrack?.id != track.id) return@launch
                val radio = innerTube.fetchRadioQueue(track.id)
                if (_state.value.currentTrack?.id == track.id && radio.isNotEmpty()) {
                    _state.update { s ->
                        val existing = s.queue.map { it.id }.toSet()
                        // Strictly extend playback queue — never overwrite the user's YouTube Music home feed.
                        s.copy(queue = s.queue + radio.filterNot { it.id in existing })
                    }
                    syncNotificationControls()
                    // Crucial: start next-track pre-cache now that radio actually populated queue[1]!
                    scheduleNextTrackPreload(delayMs = 600L)
                }
            }
        }

        // Offline-first audio playback (permanent download OR pre-cached next-song / 200 MB LRU audio cache)
        playJob = scope.launch {
            val quality = _state.value.settings.audioQuality
            val localFile = if ("LOCAL_CACHE" in failedClientsForTrack) null
            else downloader.getLocalFile(track.id, quality) ?: audioCache.getCachedFile(track.id, quality)
            if (attempt != playbackAttemptToken || _state.value.currentTrack?.id != track.id) return@launch
            val metadata = buildMetadata(track)
            if (localFile != null) {
                _state.update {
                    it.copy(
                        streamSourceLabel = if (downloader.isPermanentDownload(track.id)) "Offline download" else "Cached audio"
                    )
                }
                val item = MediaItem.Builder()
                    .setMediaId(track.id)
                    .setUri(Uri.fromFile(localFile))
                    .setMediaMetadata(metadata)
                    .build()
                setAndPlay(item, userAgent = null, origin = "")
                isResolvingTrack = false
                return@launch
            }
            resolveAndStartStream(track, metadata, attempt)
        }
    }

    private fun retryStreamWithFallback(track: Track, resumePositionMs: Long = 0L) {
        playJob?.cancel()
        val attempt = ++playbackAttemptToken
        isResolvingTrack = true
        pendingPlayback = null
        clearQueuedNextMediaItem()
        playJob = scope.launch {
            resolveAndStartStream(track, buildMetadata(track), attempt, startPositionMs = resumePositionMs)
        }
    }

    private fun startDeferredBackgroundWork() {
        val posterTrack = pendingPosterTrack
        if (posterTrack != null && _state.value.currentTrack?.id == posterTrack.id && _state.value.settings.videoPosters) {
            pendingPosterTrack = null
            posterJob?.cancel()
            posterJob = scope.launch {
                delay(400L)
                if (_state.value.currentTrack?.id != posterTrack.id || !_state.value.settings.videoPosters) return@launch
                val mp4 = axioWeb.fetchLivePosterUrl(posterTrack.title, posterTrack.artist)
                if (mp4.isNotBlank() && _state.value.currentTrack?.id == posterTrack.id && _state.value.settings.videoPosters) {
                    _state.update { it.copy(livePosterUrl = mp4) }
                }
            }
        }
        val cacheTaskTrack = _state.value.currentTrack
        if (cacheTaskTrack != null && reportedHistoryForTrackId != cacheTaskTrack.id && innerTube.hasAuthCookie()) {
            reportedHistoryForTrackId = cacheTaskTrack.id
            historyReportJob?.cancel()
            historyReportJob = scope.launch {
                // Report genuine playback to signed-in YouTube Music History after 3s of listening
                delay(3_000L)
                val cur = _state.value
                if (cur.currentTrack?.id != cacheTaskTrack.id || !cur.isPlaying) {
                    reportedHistoryForTrackId = ""
                    return@launch
                }
                val session = runCatching { innerTube.reportPlaybackStarted(cacheTaskTrack.id) }.getOrNull()
                    ?: return@launch
                // Follow-up 30s watchtime ping so YouTube Music promotes the song into Listen again / History
                delay(27_000L)
                val later = _state.value
                if (later.currentTrack?.id == cacheTaskTrack.id && later.isPlaying) {
                    runCatching { innerTube.reportPlaybackWatchtime(session, startSec = 0, endSec = 30) }
                }
            }
        }
        if (cacheTaskTrack != null) {
            val s = _state.value
            val rem = if (s.durationMs > 0L) (s.durationMs - s.positionMs).coerceAtLeast(0L) else Long.MAX_VALUE
            scheduleNextTrackPreload(
                delayMs = if (rem <= 45_000L) 0L else 1_500L,
                forceBoost = rem <= 30_000L
            )
        }
    }

    private fun resolveNextTrackInQueue(s: PlayerUiState): Pair<Int, Track>? {
        if (s.repeatMode == RepeatMode.ONE || s.queueIndex < 0 || s.queue.size <= 1) return null
        val nextIdx = if (s.shuffle) {
            val cached = upcomingShuffleIndex
            if (cached in s.queue.indices && cached != s.queueIndex) {
                cached
            } else {
                val candidates = s.queue.indices.filter { it != s.queueIndex }
                if (candidates.isEmpty()) -1
                else candidates.random().also { upcomingShuffleIndex = it }
            }
        } else {
            when {
                s.queueIndex + 1 < s.queue.size -> s.queueIndex + 1
                s.repeatMode == RepeatMode.ALL && s.queue.size > 1 -> 0
                else -> -1
            }
        }
        val nextTrack = s.queue.getOrNull(nextIdx) ?: return null
        if (nextTrack.id == s.currentTrack?.id) return null
        return nextIdx to nextTrack
    }

    private fun clearQueuedNextMediaItem() {
        enqueuedNextTrackId = ""
        enqueuedNextIsRemote = false
        val p = activePlayer() ?: return
        val curIdx = p.currentMediaItemIndex
        if (curIdx >= 0 && curIdx + 1 < p.mediaItemCount) {
            runCatching { p.removeMediaItems(curIdx + 1, p.mediaItemCount) }
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun enqueueNextRemoteTrack(
        currentTrackId: String,
        nextTrack: Track,
        stream: com.axiotune.app.model.StreamResult,
        origin: String
    ): Boolean {
        val p = activePlayer() ?: return false
        val s = _state.value
        if (s.currentTrack?.id != currentTrackId || s.repeatMode == RepeatMode.ONE) return false
        if (p.currentMediaItem?.mediaId != currentTrackId) return false
        if (!p.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) {
            _state.update { it.copy(nextPreloadDiag = "CHANGE_MEDIA_ITEMS unavailable") }
            return false
        }
        if (enqueuedNextTrackId == nextTrack.id) {
            val idx = p.currentMediaItemIndex
            if (idx >= 0 && idx + 1 < p.mediaItemCount && p.getMediaItemAt(idx + 1).mediaId == nextTrack.id) {
                return true
            }
        }
        return try {
            val curIdx = p.currentMediaItemIndex
            if (curIdx < 0) return false
            StreamHeaders.put(stream.url, stream.userAgent, origin, stream.clientName, stream.bitrateKbps)
            val safeCacheKey = "${nextTrack.id}::${effectiveAudioQuality().name}::${stream.clientName.replace(':', '_').replace(' ', '_')}"
            val nextItem = MediaItem.Builder()
                .setMediaId(nextTrack.id)
                .setCustomCacheKey(safeCacheKey)
                .setUri(stream.url)
                .setMediaMetadata(buildMetadata(nextTrack))
                .build()
            if (curIdx + 1 < p.mediaItemCount) {
                p.removeMediaItems(curIdx + 1, p.mediaItemCount)
            }
            p.addMediaItem(nextItem)
            enqueuedNextTrackId = nextTrack.id
            enqueuedNextIsRemote = true
            if (curIdx > 2) {
                p.removeMediaItems(0, curIdx - 1)
            }
            val src = if (stream.mimeType.contains("webm") || stream.mimeType.contains("opus")) {
                "Opus ${stream.bitrateKbps}k"
            } else {
                "YT ${stream.bitrateKbps}k"
            }
            _state.update { it.copy(nextPreloadDiag = "Queued ($src) • ${nextTrack.title.take(18)}") }
            true
        } catch (t: Throwable) {
            _state.update { it.copy(nextPreloadDiag = "Queue err: ${t.javaClass.simpleName}") }
            false
        }
    }

    private fun enqueueNextLocalTrack(
        currentTrackId: String,
        nextTrack: Track,
        localFile: File,
        allowReplaceNearEnd: Boolean = false
    ): Boolean {
        val p = activePlayer() ?: run {
            _state.update { it.copy(nextPreloadDiag = "No player to queue ${nextTrack.title.take(18)}") }
            return false
        }
        val s = _state.value
        if (s.currentTrack?.id != currentTrackId) return false
        if (s.repeatMode == RepeatMode.ONE) return false
        if (p.currentMediaItem?.mediaId != currentTrackId) {
            _state.update { it.copy(nextPreloadDiag = "Queue id mismatch (${p.currentMediaItem?.mediaId?.take(8)})") }
            return false
        }
        if (!p.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) {
            _state.update { it.copy(nextPreloadDiag = "CHANGE_MEDIA_ITEMS unavailable") }
            return false
        }
        if (enqueuedNextTrackId == nextTrack.id && !enqueuedNextIsRemote) {
            val idx = p.currentMediaItemIndex
            if (idx >= 0 && idx + 1 < p.mediaItemCount && p.getMediaItemAt(idx + 1).mediaId == nextTrack.id) {
                return true
            }
        }
        return try {
            val curIdx = p.currentMediaItemIndex
            if (curIdx < 0) return false
            val rem = if (s.durationMs > 0L) (s.durationMs - s.positionMs).coerceAtLeast(0L) else Long.MAX_VALUE
            val nextItem = MediaItem.Builder()
                .setMediaId(nextTrack.id)
                .setUri(Uri.fromFile(localFile))
                .setMediaMetadata(buildMetadata(nextTrack))
                .build()
            if (curIdx + 1 < p.mediaItemCount && p.getMediaItemAt(curIdx + 1).mediaId == nextTrack.id) {
                // Swap queued remote URL -> local file only when enough time remains so we don't break ExoPlayer's live prebuffer!
                if (!allowReplaceNearEnd && rem <= 12_000L) return true
                p.replaceMediaItem(curIdx + 1, nextItem)
            } else {
                if (curIdx + 1 < p.mediaItemCount) {
                    p.removeMediaItems(curIdx + 1, p.mediaItemCount)
                }
                p.addMediaItem(nextItem)
            }
            enqueuedNextTrackId = nextTrack.id
            enqueuedNextIsRemote = false
            // Keep ExoPlayer playlist compact without mutating index 0 right as a song ends
            if (curIdx > 2) {
                p.removeMediaItems(0, curIdx - 1)
            }
            val mb = "%.1fMB".format(localFile.length() / (1024f * 1024f))
            _state.update { it.copy(nextPreloadDiag = "Ready • ${nextTrack.title.take(20)} ($mb)") }
            true
        } catch (t: Throwable) {
            _state.update { it.copy(nextPreloadDiag = "Queue err: ${t.javaClass.simpleName}") }
            false
        }
    }

    private fun computePreloadDelayMs(): Long {
        if (preloadBoosted) return 0L
        val s = _state.value
        val dur = s.durationMs
        if (dur <= 0L) return 28L
        val remaining = (dur - s.positionMs).coerceAtLeast(0L)
        return when {
            remaining <= 35_000L -> {
                preloadBoosted = true
                0L
            }
            remaining <= 70_000L -> 8L
            else -> 28L
        }
    }

    private fun boostNextTrackPreload() {
        val s = _state.value
        val curTrack = s.currentTrack ?: return
        val (_, nextTrack) = resolveNextTrackInQueue(s) ?: return
        preloadBoosted = true
        // Immediately wake preloadJob out of its initial settle delay without cancelling an in-progress download
        preloadWakeSignal?.complete(Unit)
        if (enqueuedNextTrackId == nextTrack.id) return
        if (preloadJob?.isActive == true && preloadedForTrackId == curTrack.id && preloadedNextTrackId == nextTrack.id) {
            _state.update { it.copy(nextPreloadDiag = "Boosting • ${nextTrack.title.take(20)}") }
            return
        }
        // Start immediately at full speed (and allow retrying a previous transient failure)
        scheduleNextTrackPreload(delayMs = 0L, forceBoost = true, allowRetryFailed = true)
    }

    /**
     * Adaptively pre-downloads the next queued track into `audio_cache` AND enqueues it natively
     * into `ExoPlayer` once on disk so background & auto transitions happen instantaneously.
     * Speeds up automatically as the current song nears its end or when the user seeks forward.
     */
    private fun scheduleNextTrackPreload(
        delayMs: Long = 1_500L,
        forceBoost: Boolean = false,
        allowRetryFailed: Boolean = false
    ) {
        val s = _state.value
        val curTrack = s.currentTrack ?: return
        val (_, nextTrack) = resolveNextTrackInQueue(s) ?: run {
            clearQueuedNextMediaItem()
            _state.update { it.copy(nextPreloadDiag = if (s.repeatMode == RepeatMode.ONE) "Repeat One" else "No next track") }
            return
        }
        if (forceBoost) preloadBoosted = true
        val pairKey = "${curTrack.id}_${nextTrack.id}"
        if (failedPreloadKey != pairKey) {
            failedPreloadAttempts = 0
        } else if (!allowRetryFailed) {
            val remForRetry = if (s.durationMs > 0L) (s.durationMs - s.positionMs).coerceAtLeast(0L) else Long.MAX_VALUE
            val cooledDown = System.currentTimeMillis() - failedPreloadAtMs >= 10_000L
            val urgentRetry = remForRetry <= 45_000L && System.currentTimeMillis() - failedPreloadAtMs >= 4_000L
            if (failedPreloadAttempts >= 3 || (!cooledDown && !urgentRetry)) return
        }

        val quality = s.settings.audioQuality
        val existingLocal = downloader.getLocalFile(nextTrack.id, quality) ?: audioCache.getCachedFile(nextTrack.id, quality)
        if (existingLocal != null) {
            preloadedForTrackId = curTrack.id
            preloadedNextTrackId = nextTrack.id
            failedPreloadKey = ""
            enqueueNextLocalTrack(curTrack.id, nextTrack, existingLocal)
            return
        }
        if (preloadedForTrackId == curTrack.id && preloadedNextTrackId == nextTrack.id && preloadJob?.isActive == true) {
            if (forceBoost) preloadWakeSignal?.complete(Unit)
            return
        }
        if (enqueuedNextTrackId.isNotBlank() && enqueuedNextTrackId != nextTrack.id) {
            clearQueuedNextMediaItem()
        }
        preloadedForTrackId = curTrack.id
        preloadedNextTrackId = nextTrack.id
        preloadJob?.cancel()
        val wake = CompletableDeferred<Unit>()
        preloadWakeSignal = wake
        preloadJob = scope.launch {
            var completed = false
            try {
                if (delayMs > 0L && !preloadBoosted) {
                    withTimeoutOrNull(delayMs) { wake.await() }
                }
                if (_state.value.currentTrack?.id != curTrack.id) return@launch
                val (_, activeNext) = resolveNextTrackInQueue(_state.value) ?: return@launch
                if (activeNext.id != nextTrack.id) return@launch
                while (_state.value.isBuffering || _state.value.downloadingTracks.isNotEmpty()) {
                    if (_state.value.currentTrack?.id != curTrack.id) return@launch
                    delay(250L)
                }
                val curSettings = _state.value.settings
                val activeQ = curSettings.audioQuality
                val alreadyLocal = downloader.getLocalFile(nextTrack.id, activeQ) ?: audioCache.getCachedFile(nextTrack.id, activeQ)
                if (alreadyLocal != null) {
                    enqueueNextLocalTrack(curTrack.id, nextTrack, alreadyLocal)
                    failedPreloadKey = ""
                    completed = true
                    return@launch
                }
                _state.update { it.copy(nextPreloadDiag = "Finding ${nextTrack.title.take(20)}…") }
                val cachedStream = audioCache.getCachedStream(nextTrack.id, activeQ)
                var resolveErr = ""
                val resolved = cachedStream ?: run {
                    val lookup = try {
                        innerTube.resolveStreamDiagnostic(nextTrack.id, activeQ)
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        InnerTubeClient.StreamLookup(null, t.javaClass.simpleName)
                    }
                    if (lookup.result == null) {
                        resolveErr = "YT: ${lookup.reason.take(56)}"
                    }
                    lookup.result
                }
                if (resolved == null) {
                    failedPreloadKey = pairKey
                    failedPreloadAtMs = System.currentTimeMillis()
                    failedPreloadAttempts++
                    _state.update {
                        it.copy(nextPreloadDiag = "Resolve fail (${resolveErr.ifBlank { "no stream" }})")
                    }
                    return@launch
                }
                if (_state.value.currentTrack?.id == curTrack.id) {
                    audioCache.putCachedStream(nextTrack.id, activeQ, resolved)
                    val origin = when {
                        resolved.clientName.startsWith("WEB_REMIX") -> "https://music.youtube.com"
                        resolved.clientName.startsWith("TVHTML5") -> "https://www.youtube.com"
                        else -> ""
                    }
                    // Immediately enqueue the resolved stream natively into ExoPlayer as a safety net,
                    // AND still download the full next track into audio_cache so track switch is 0 ms from disk!
                    val remoteQueued = enqueueNextRemoteTrack(curTrack.id, nextTrack, resolved, origin)
                    val preloaded = audioCache.preloadStreamSlowly(
                        trackId = nextTrack.id,
                        quality = activeQ,
                        stream = resolved,
                        origin = origin,
                        chunkDelayProvider = { computePreloadDelayMs() },
                        shouldYield = {
                            val st = _state.value
                            st.isBuffering || st.downloadingTracks.isNotEmpty() || (!st.isPlaying && !preloadBoosted)
                        },
                        onProgress = { pct, dMs ->
                            if (_state.value.currentTrack?.id == curTrack.id) {
                                val mode = when {
                                    dMs == 0L -> "max"
                                    dMs <= 10L -> "fast"
                                    else -> "slow"
                                }
                                val pText = if (pct >= 0) "$pct%" else "…"
                                _state.update { it.copy(nextPreloadDiag = "$pText ($mode) • ${nextTrack.title.take(18)}") }
                            }
                        }
                    )
                    if (preloaded) {
                        completed = true
                        failedPreloadKey = ""
                        failedPreloadAttempts = 0
                        refreshAudioCacheStats()
                        val readyFile = downloader.getLocalFile(nextTrack.id, activeQ) ?: audioCache.getCachedFile(nextTrack.id, activeQ)
                        if (readyFile != null && _state.value.currentTrack?.id == curTrack.id) {
                            enqueueNextLocalTrack(curTrack.id, nextTrack, readyFile, allowReplaceNearEnd = false)
                        }
                    } else if (!remoteQueued) {
                        failedPreloadKey = pairKey
                        failedPreloadAtMs = System.currentTimeMillis()
                        failedPreloadAttempts++
                        _state.update { it.copy(nextPreloadDiag = "Fail: ${audioCache.lastPreloadDiag}") }
                    } else {
                        // Remote stream is still safely queued in ExoPlayer; allow retry once cooled down if disk cache failed
                        failedPreloadKey = pairKey
                        failedPreloadAtMs = System.currentTimeMillis()
                        failedPreloadAttempts++
                        completed = true
                    }
                }
            } finally {
                if (preloadWakeSignal === wake) preloadWakeSignal = null
                if (!completed && preloadedForTrackId == curTrack.id && preloadedNextTrackId == nextTrack.id) {
                    preloadedForTrackId = ""
                    preloadedNextTrackId = ""
                }
            }
        }
    }

    private fun handleAutoTransition(newTrackId: String) {
        val s = _state.value
        val nextIdx = when {
            s.shuffle && upcomingShuffleIndex in s.queue.indices && s.queue[upcomingShuffleIndex].id == newTrackId -> upcomingShuffleIndex
            s.queue.getOrNull(s.queueIndex + 1)?.id == newTrackId -> s.queueIndex + 1
            s.repeatMode == RepeatMode.ALL && s.queue.firstOrNull()?.id == newTrackId -> 0
            else -> s.queue.indexOfFirst { it.id == newTrackId }.takeIf { it >= 0 } ?: return
        }
        val track = s.queue[nextIdx]
        val attempt = ++playbackAttemptToken
        endWaitJob?.cancel()
        isResolvingTrack = false
        lastTrackIdAttempted = track.id
        transientRetryCountForTrack = 0
        preloadedForTrackId = ""
        preloadedNextTrackId = ""
        enqueuedNextTrackId = ""
        enqueuedNextIsRemote = false
        upcomingShuffleIndex = -1
        preloadBoosted = false
        failedPreloadKey = ""
        reportedHistoryForTrackId = ""
        failedClientsForTrack.clear()
        val transitionUri = activePlayer()?.currentMediaItem?.localConfiguration?.uri
        val transitionScheme = transitionUri?.scheme.orEmpty()
        val hdr = if (transitionScheme == "http" || transitionScheme == "https") {
            StreamHeaders.entryFor(transitionUri.toString())
        } else null
        val isPerm = downloader.isPermanentDownload(track.id)
        val srcLabel: String
        val diagText: String
        val bitrate: Int
        if (hdr != null) {
            currentClientName = hdr.clientName
            bitrate = hdr.bitrateKbps
            srcLabel = if (bitrate > 0) {
                "YouTube Music • ${bitrate} kbps"
            } else {
                "Queued stream"
            }
            diagText = "Seamless play • $srcLabel"
        } else if (transitionScheme == "file") {
            currentClientName = "LOCAL_PRELOAD"
            bitrate = 0
            srcLabel = if (isPerm) "Offline download" else "Cached audio"
            diagText = "Seamless cached play"
        } else {
            currentClientName = ""
            bitrate = 0
            srcLabel = "Queued stream"
            diagText = "Seamless auto play"
        }
        lyricsJob?.cancel()
        posterJob?.cancel()
        historyReportJob?.cancel()
        playbackWatchdogJob?.cancel()

        val updatedHistory = store.pushHistory(track)
        val updatedPlayCounts = store.getPlayCounts()
        synchronized(sessionPlayedTracks) {
            sessionPlayedTracks.removeAll { it.id == track.id }
            sessionPlayedTracks.add(0, track)
            if (sessionPlayedTracks.size > 20) sessionPlayedTracks.removeAt(sessionPlayedTracks.lastIndex)
        }
        val cachedPoster = if (s.settings.videoPosters) {
            axioWeb.peekLivePosterUrl(track.title, track.artist).orEmpty()
        } else ""
        val syncedShelves = if (s.homeShelves.isNotEmpty()) {
            val existingListen = s.homeShelves.firstOrNull { it.title.contains("listen again", true) }
            mergeListenAgainIntoShelves(
                shelves = s.homeShelves,
                ytListenItems = lastYtListenItems.ifEmpty { existingListen?.items.orEmpty() },
                ytListenId = existingListen?.id.orEmpty().ifBlank { "local_listen_again" },
                ytListenBrowseId = existingListen?.moreBrowseId.orEmpty(),
                historyOverride = updatedHistory
            ).also { store.saveCachedHomeShelves(it) }
        } else s.homeShelves

        _state.update {
            it.copy(
                currentTrack = track,
                livePosterUrl = cachedPoster,
                isBuffering = false,
                positionMs = 0L,
                durationMs = track.durationMs,
                streamBitrateKbps = bitrate,
                streamSourceLabel = srcLabel,
                playbackDiag = diagText,
                queueIndex = nextIdx,
                history = updatedHistory,
                playCounts = updatedPlayCounts,
                homeShelves = syncedShelves,
                lyricsSources = emptyList(),
                selectedLyricIndex = 0,
                lyricsLoading = true
            )
        }
        syncNotificationControls()
        com.axiotune.app.widget.AxioTuneWidgetProvider.refreshAll(
            context = context,
            title = track.title,
            artist = track.artist,
            isPlaying = true
        )
        lyricsJob = scope.launch {
            val sources = lyricsClient.fetchSources(track)
            if (_state.value.currentTrack?.id == track.id && attempt == playbackAttemptToken) {
                _state.update { it.copy(lyricsSources = sources, selectedLyricIndex = 0, lyricsLoading = false) }
            }
        }
        if (s.settings.videoPosters && cachedPoster.isBlank()) {
            pendingPosterTrack = track
        }
        if (s.settings.autoplay && nextIdx >= s.queue.lastIndex - 1) {
            radioJob?.cancel()
            radioJob = scope.launch {
                val radio = innerTube.fetchRadioQueue(track.id)
                if (_state.value.currentTrack?.id == track.id && radio.isNotEmpty()) {
                    _state.update { cur ->
                        val existing = cur.queue.map { it.id }.toSet()
                        cur.copy(queue = cur.queue + radio.filterNot { it.id in existing })
                    }
                    syncNotificationControls()
                    scheduleNextTrackPreload(delayMs = 600L)
                }
            }
        }
        startDeferredBackgroundWork()
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private suspend fun resolveAndStartStream(
        track: Track,
        metadata: MediaMetadata,
        attempt: Long,
        startPositionMs: Long = 0L
    ) {
        val quality = effectiveAudioQuality()
        if (_state.value.settings.offlineMode) {
            isResolvingTrack = false
            playbackWatchdogJob?.cancel()
            PlaybackService.releaseTransitionWakeLock()
            _state.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    playbackDiag = "Offline mode enabled — track not downloaded"
                )
            }
            showToast("Offline mode is on — download to play")
            return
        }
        val cachedStream = if (failedClientsForTrack.isEmpty()) {
            audioCache.getCachedStream(track.id, quality)
        } else null

        val stream = if (cachedStream != null) {
            cachedStream
        } else {
            val lookup = innerTube.resolveStreamDiagnostic(
                videoId = track.id,
                quality = quality,
                excludeClients = failedClientsForTrack
            )
            if (attempt != playbackAttemptToken || _state.value.currentTrack?.id != track.id) return
            val resolved = lookup.result
            if (resolved == null) {
                isResolvingTrack = false
                playbackWatchdogJob?.cancel()
                PlaybackService.releaseTransitionWakeLock()
                _state.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        playbackDiag = "${track.title.take(22)} • ${track.artist.take(18)}\nYT: ${lookup.reason.take(64)}"
                    )
                }
                val ytBlocked = lookup.reason.contains("LR") ||
                    lookup.reason.contains("UP") ||
                    lookup.reason.contains("LOGIN_REQUIRED", true) ||
                    lookup.reason.contains("UNPLAYABLE", true)
                val friendly = if (ytBlocked) "YouTube blocked playback (${lookup.reason.take(36)})"
                else "Playback unavailable (${lookup.reason.take(40)})"
                showToast(friendly)
                return
            }
            audioCache.putCachedStream(track.id, quality, resolved)
            resolved
        }
        if (attempt != playbackAttemptToken || _state.value.currentTrack?.id != track.id) return
        currentClientName = stream.clientName
        val codecTag = if (stream.mimeType.contains("webm") || stream.mimeType.contains("opus")) "Opus" else "AAC"
        val srcLabel = "YouTube Music • $codecTag ${stream.bitrateKbps} kbps"
        _state.update {
            it.copy(
                streamBitrateKbps = stream.bitrateKbps,
                streamSourceLabel = srcLabel,
                playbackDiag = "Starting $srcLabel"
            )
        }
        val origin = if (stream.clientName.startsWith("WEB_REMIX")) "https://music.youtube.com"
            else if (stream.clientName.startsWith("TVHTML5")) "https://www.youtube.com"
            else ""
        // Include quality + client profile in cache key so different codec/bitrate/client streams never collide
        val safeCacheKey = "${track.id}::${quality.name}::${stream.clientName.replace(':', '_').replace(' ', '_')}"
        val item = MediaItem.Builder()
            .setMediaId(track.id)
            .setCustomCacheKey(safeCacheKey)
            .setUri(stream.url)
            .setMediaMetadata(metadata)
            .build()
        setAndPlay(item, userAgent = stream.userAgent, origin = origin, startPositionMs = startPositionMs)
        isResolvingTrack = false
        if (startPositionMs == 0L) startPlaybackWatchdog(track, attempt, srcLabel)
    }

    private fun startPlaybackWatchdog(track: Track, attempt: Long, srcLabel: String) {
        playbackWatchdogJob?.cancel()
        playbackWatchdogJob = scope.launch {
            delay(8_500L)
            if (attempt != playbackAttemptToken || _state.value.currentTrack?.id != track.id) return@launch
            val p = activePlayer()
            val pos = p?.currentPosition ?: 0L
            val playing = p?.isPlaying == true
            if (!playing && pos < 250L) {
                val st = when (p?.playbackState) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> "NO_PLAYER"
                }
                _state.update {
                    it.copy(
                        isBuffering = false,
                        playbackDiag = "Stalled 0:00 ($srcLabel • $st)"
                    )
                }
                showToast("Stalled at 0:00 ($st) — check Audio status in Settings")
            }
        }
    }

    private fun buildMetadata(track: Track): MediaMetadata = MediaMetadata.Builder()
        .setTitle(track.title)
        .setArtist(track.artist)
        .setArtworkUri(track.coverUrl.takeIf { it.isNotBlank() }?.let(Uri::parse))
        .build()

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun setAndPlay(item: MediaItem, userAgent: String?, origin: String, startPositionMs: Long = 0L) {
        if (!userAgent.isNullOrBlank()) {
            val curClient = currentClientName
            val curBitrate = _state.value.streamBitrateKbps
            StreamHeaders.update(userAgent, origin, curClient, curBitrate)
            item.localConfiguration?.uri?.toString()?.let { u ->
                StreamHeaders.put(u, userAgent, origin, curClient, curBitrate)
            }
        }
        val player = ensureConnected()
        if (player == null) {
            pendingPlayback = PendingPlayback(item, userAgent, origin, startPositionMs)
            return
        }
        val safeStart = startPositionMs.coerceAtLeast(0L)
        if (player is ExoPlayer && userAgent != null) {
            // Fallback localPlayer shares NetworkClient.shared pool + Media3 SimpleCache
            // callTimeout(0) so active audio streams are never killed mid-song!
            val pooled = NetworkClient.shared.newBuilder()
                .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                .callTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
                .addInterceptor { chain ->
                    val b = chain.request().newBuilder().header("User-Agent", userAgent)
                    if (origin.isNotBlank()) b.header("Origin", origin).header("Referer", "$origin/")
                    chain.proceed(b.build())
                }
                .build()
            val upstream = DefaultDataSource.Factory(context, OkHttpDataSource.Factory(pooled))
            val sc = audioCache.getSimpleCache()
            val dsFactory: androidx.media3.datasource.DataSource.Factory = if (sc != null) {
                CacheDataSource.Factory()
                    .setCache(sc)
                    .setUpstreamDataSourceFactory(upstream)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            } else upstream
            val source = ProgressiveMediaSource.Factory(dsFactory)
                .setLoadErrorHandlingPolicy(FastFailLoadErrorPolicy())
                .createMediaSource(item)
            player.setMediaSource(source, safeStart)
        } else {
            player.setMediaItem(item, safeStart)
        }
        player.prepare()
        player.play()
    }

    fun togglePlayPause() {
        val p = ensureConnected() ?: run {
            _state.value.currentTrack?.let { playTrack(it, replaceQueue = false, targetQueueIndex = _state.value.queueIndex) }
            return
        }
        val cur = _state.value.currentTrack
        if (p.isPlaying) {
            p.pause()
            return
        }
        val mediaMismatch = cur != null && p.currentMediaItem?.mediaId != cur.id
        val deadState = p.mediaItemCount == 0 ||
            p.playbackState == Player.STATE_IDLE ||
            p.playbackState == Player.STATE_ENDED ||
            p.playerError != null
        if (mediaMismatch || deadState) {
            if (cur != null) {
                playTrack(cur, replaceQueue = false, targetQueueIndex = _state.value.queueIndex)
            } else {
                _state.value.quickPicks.firstOrNull()?.let { playTrack(it) }
            }
        } else {
            p.play()
        }
    }

    fun seekTo(ms: Long) {
        val p = activePlayer() ?: return
        val prevPos = _state.value.positionMs
        val dur = _state.value.durationMs
        val clamped = ms.coerceAtLeast(0L)
        p.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
        // Immediately wake & accelerate next-song pre-cache when user scrubs forward or nears end
        if (clamped > prevPos + 2_500L || (dur > 0L && (dur - clamped) <= 65_000L)) {
            boostNextTrackPreload()
        }
    }

    fun skipNext() {
        val s = _state.value
        if (s.queue.isEmpty()) return
        val nextIdx = if (s.shuffle && s.queue.size > 1) {
            val cached = upcomingShuffleIndex
            if (cached in s.queue.indices && cached != s.queueIndex) cached
            else s.queue.indices.filter { it != s.queueIndex }.random()
        } else {
            val raw = s.queueIndex + 1
            if (raw < s.queue.size) raw else if (s.repeatMode == RepeatMode.ALL) 0 else return
        }
        upcomingShuffleIndex = -1
        playTrack(s.queue[nextIdx], replaceQueue = false, targetQueueIndex = nextIdx)
    }

    fun skipPrevious() {
        val s = _state.value
        if (s.positionMs > 3000L) {
            seekTo(0L)
            return
        }
        val prevIdx = (s.queueIndex - 1).coerceAtLeast(0)
        s.queue.getOrNull(prevIdx)?.let { playTrack(it, replaceQueue = false, targetQueueIndex = prevIdx) }
    }

    private fun handleTrackEnded() {
        val s = _state.value
        if (s.repeatMode == RepeatMode.ONE) {
            seekTo(0L)
            activePlayer()?.play()
        } else if (s.settings.autoplay || s.queueIndex < s.queue.lastIndex || s.repeatMode == RepeatMode.ALL) {
            // Keep CPU awake across any fallback track-end HTTP lookup so Doze cannot stall auto-next
            PlaybackService.acquireTransitionWakeLock(15_000L)
            val curId = s.currentTrack?.id
            val nextPair = resolveNextTrackInQueue(s)
            // If next track's pre-cache is already >=65% done, boost to max speed & wait briefly (<=1.5s)
            // instead of cancelling and discarding megabytes of already-downloaded audio!
            if (curId != null && nextPair != null &&
                preloadJob?.isActive == true &&
                audioCache.activePreloadTrackId == nextPair.second.id &&
                audioCache.activePreloadProgress >= 0.65f
            ) {
                isResolvingTrack = true
                preloadBoosted = true
                preloadWakeSignal?.complete(Unit)
                endWaitJob?.cancel()
                val expectedToken = playbackAttemptToken
                endWaitJob = scope.launch {
                    withTimeoutOrNull(1_500L) { preloadJob?.join() }
                    if (expectedToken == playbackAttemptToken && _state.value.currentTrack?.id == curId) {
                        isResolvingTrack = false
                        skipNext()
                    }
                }
            } else {
                skipNext()
            }
        }
    }

    fun playQueueIndex(index: Int) {
        _state.value.queue.getOrNull(index)?.let { playTrack(it, replaceQueue = false, targetQueueIndex = index) }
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
        if (playNext || _state.value.queue.size == 2) {
            if (playNext) {
                upcomingShuffleIndex = -1
                failedPreloadKey = ""
                clearQueuedNextMediaItem()
            }
            scheduleNextTrackPreload(delayMs = 600L)
        }
        syncNotificationControls()
        showToast(if (playNext) "Playing next" else "Added to queue")
    }

    fun clearUpcomingQueue() {
        upcomingShuffleIndex = -1
        failedPreloadKey = ""
        clearQueuedNextMediaItem()
        _state.update { s ->
            val cur = s.currentTrack
            if (cur != null) s.copy(queue = listOf(cur), queueIndex = 0)
            else s.copy(queue = emptyList(), queueIndex = -1)
        }
        syncNotificationControls()
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        _state.update { s ->
            val list = s.queue.toMutableList()
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return@update s
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            val nextCurIdx = when {
                s.queueIndex == fromIndex -> toIndex
                fromIndex < s.queueIndex && toIndex >= s.queueIndex -> s.queueIndex - 1
                fromIndex > s.queueIndex && toIndex <= s.queueIndex -> s.queueIndex + 1
                else -> s.queueIndex
            }
            s.copy(queue = list, queueIndex = nextCurIdx)
        }
        upcomingShuffleIndex = -1
        failedPreloadKey = ""
        clearQueuedNextMediaItem()
        scheduleNextTrackPreload(delayMs = 600L)
    }

    private fun isRemotePlaylist(pl: LocalPlaylist): Boolean {
        if (pl.isRemote) return true
        return pl.id.startsWith("VL") || pl.id.startsWith("PL") || pl.id.startsWith("RD") ||
            pl.id.startsWith("LM") || pl.id.startsWith("OLAK") || pl.id.startsWith("FEmusic_")
    }

    private fun hasValidPositiveCount(subtitle: String): Boolean =
        subtitle.isNotBlank() && positiveCountRe.containsMatchIn(subtitle)

    private fun mergeRemotePlaylists(existing: List<LocalPlaylist>, incoming: List<LocalPlaylist>): List<LocalPlaylist> {
        val localOnly = existing.filterNot { isRemotePlaylist(it) }
        val existingById = existing.associateBy { it.id }
        val mergedRemote = incoming
            .filterNot { it.id == "LM" || it.id == "VLLM" || it.id == "SE" || it.id == "VLSE" }
            .map { raw ->
                val prev = existingById[raw.id]
                val keptCover = raw.coverUrl.ifBlank { prev?.coverUrl.orEmpty() }
                val keptSub = when {
                    hasValidPositiveCount(raw.subtitle) -> raw.subtitle
                    prev != null && hasValidPositiveCount(prev.subtitle) -> prev.subtitle
                    raw.subtitle.isNotBlank() -> raw.subtitle
                    else -> prev?.subtitle.orEmpty()
                }
                raw.copy(coverUrl = keptCover, subtitle = keptSub, isRemote = true)
            }
        return (localOnly + mergedRemote).distinctBy { it.id }
    }

    suspend fun loadPlaylistTracks(pl: LocalPlaylist): List<Track> {
        val remote = isRemotePlaylist(pl)
        if (!remote && pl.trackIds.isNotEmpty()) {
            val saved = store.getPlaylistTracks(pl.id)
            if (saved.isNotEmpty()) {
                val savedMap = saved.associateBy { it.id }
                val fallback = (_state.value.likes + _state.value.history + _state.value.quickPicks + _state.value.pickedForNow).associateBy { it.id }
                return pl.trackIds.mapNotNull { savedMap[it] ?: fallback[it] }
            }
            val lookup = (_state.value.likes + _state.value.history + _state.value.quickPicks + _state.value.pickedForNow).associateBy { it.id }
            return pl.trackIds.mapNotNull { lookup[it] }
        }
        val tracks = innerTube.fetchPlaylistTracks(pl.id)
        if (remote) {
            val cover = pl.coverUrl.ifBlank { tracks.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl.orEmpty() }
            val countSub = "${tracks.size} song${if (tracks.size == 1) "" else "s"}"
            if (tracks.isEmpty()) checkedEmptyPlaylistIds.add(pl.id) else checkedEmptyPlaylistIds.remove(pl.id)
            updatePlaylistRecord(pl.id, cover, countSub)
        }
        return tracks
    }

    private suspend fun enrichMissingPlaylistMeta(playlists: List<LocalPlaylist>, forceRetry: Boolean = false) {
        if (forceRetry) checkedEmptyPlaylistIds.clear()
        val candidates = playlists.filter { p ->
            isRemotePlaylist(p) &&
                p.id != "LM" && p.id != "VLLM" &&
                (forceRetry || p.id !in checkedEmptyPlaylistIds) &&
                (p.coverUrl.isBlank() || !hasValidPositiveCount(p.subtitle))
        }
        if (candidates.isEmpty()) return
        for (batch in candidates.chunked(4)) {
            val results = batch.map { pl ->
                scope.async { pl.id to runCatching { innerTube.fetchPlaylistMeta(pl.id) }.getOrNull() }
            }.map { it.await() }
            val metaById = results.mapNotNull { (id, m) -> if (m != null) id to m else null }.toMap()
            if (metaById.isEmpty()) continue
            var savedCopy: List<LocalPlaylist>? = null
            _state.update { s ->
                var changed = false
                val updated = s.playlists.map { pl ->
                    val meta = metaById[pl.id] ?: return@map pl
                    val (metaCover, metaSub, confirmed) = meta
                    val newCover = pl.coverUrl.ifBlank { metaCover }
                    val newSub = when {
                        hasValidPositiveCount(metaSub) -> metaSub
                        hasValidPositiveCount(pl.subtitle) -> pl.subtitle
                        metaSub.isNotBlank() -> metaSub
                        else -> pl.subtitle
                    }
                    if (confirmed && !hasValidPositiveCount(newSub)) {
                        checkedEmptyPlaylistIds.add(pl.id)
                    } else if (hasValidPositiveCount(newSub)) {
                        checkedEmptyPlaylistIds.remove(pl.id)
                    }
                    val newIsRemote = isRemotePlaylist(pl)
                    if (newCover != pl.coverUrl || newSub != pl.subtitle || newIsRemote != pl.isRemote) {
                        changed = true
                        pl.copy(coverUrl = newCover, subtitle = newSub, isRemote = newIsRemote)
                    } else pl
                }
                if (changed) {
                    savedCopy = updated
                    s.copy(playlists = updated)
                } else s
            }
            savedCopy?.let { store.savePlaylists(it) }
        }
    }

    private fun updatePlaylistRecord(id: String, coverUrl: String, subtitle: String) {
        val list = _state.value.playlists
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return
        val cur = list[idx]
        val next = cur.copy(
            coverUrl = coverUrl.ifBlank { cur.coverUrl },
            subtitle = subtitle.ifBlank { cur.subtitle }
        )
        if (next == cur) return
        val updated = list.toMutableList().apply { this[idx] = next }
        store.savePlaylists(updated)
        _state.update { it.copy(playlists = updated) }
    }

    fun playTrackList(tracks: List<Track>, startTrack: Track? = null, shuffleFirst: Boolean = false) {
        if (tracks.isEmpty()) return
        val ordered = if (shuffleFirst) tracks.shuffled() else tracks
        val target = startTrack ?: ordered.first()
        val idx = if (startTrack != null) {
            ordered.indexOfFirst { it === startTrack }.takeIf { it >= 0 }
                ?: ordered.indexOfFirst { it.id == target.id }.coerceAtLeast(0)
        } else 0
        _state.update { it.copy(queue = ordered, queueIndex = idx) }
        playTrack(target, replaceQueue = false, targetQueueIndex = idx)
    }

    fun createPlaylist(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val localId = UUID.randomUUID().toString()
        val pl = LocalPlaylist(id = localId, name = clean)
        val next = listOf(pl) + _state.value.playlists
        store.savePlaylists(next)
        _state.update { it.copy(playlists = next) }
        showToast("Created \"$clean\"")
        if (store.getAuthCookie().isNotBlank()) {
            scope.launch {
                val remoteId = runCatching { innerTube.createRemotePlaylist(clean) }.getOrNull() ?: return@launch
                val cur = _state.value.playlists
                val idx = cur.indexOfFirst { it.id == localId }
                if (idx >= 0) {
                    val synced = cur.toMutableList().apply {
                        this[idx] = cur[idx].copy(id = remoteId, isRemote = true, subtitle = "YouTube Music")
                    }
                    store.savePlaylists(synced)
                    _state.update { it.copy(playlists = synced) }
                }
            }
        }
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        val current = _state.value.playlists
        val idx = current.indexOfFirst { it.id == playlistId }
        if (idx < 0) return
        val target = current[idx]
        val updated = current.toMutableList().apply { this[idx] = target.copy(name = clean) }
        store.savePlaylists(updated)
        _state.update { it.copy(playlists = updated) }
        showToast("Renamed to \"$clean\"")
        if (target.isRemote && store.getAuthCookie().isNotBlank()) {
            scope.launch { runCatching { innerTube.renameRemotePlaylist(target.id, clean) } }
        }
    }

    fun deletePlaylist(playlistId: String) {
        val current = _state.value.playlists
        val target = current.firstOrNull { it.id == playlistId } ?: return
        val updated = current.filterNot { it.id == playlistId }
        store.savePlaylists(updated)
        store.deletePlaylistTracks(playlistId)
        _state.update { it.copy(playlists = updated) }
        showToast("Deleted \"${target.name}\"")
        if (target.isRemote && store.getAuthCookie().isNotBlank()) {
            scope.launch { runCatching { innerTube.deleteRemotePlaylist(target.id) } }
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        val current = _state.value.playlists
        val idx = current.indexOfFirst { it.id == playlistId }
        if (idx < 0) return
        val pl = current[idx]
        val nextIds = pl.trackIds.filterNot { it == trackId }
        val updated = current.toMutableList().apply { this[idx] = pl.copy(trackIds = nextIds) }
        store.savePlaylists(updated)
        val savedTracks = store.getPlaylistTracks(playlistId).filterNot { it.id == trackId }
        if (savedTracks.isNotEmpty()) store.savePlaylistTracks(playlistId, savedTracks)
        _state.update { it.copy(playlists = updated) }
        showToast("Removed from \"${pl.name}\"")
    }

    fun extractPlaylistIdFromUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        val match = Regex("[?&]list=([A-Za-z0-9_-]{8,})").find(trimmed)
        if (match != null) return match.groupValues[1]
        if (Regex("^(PL|OLAK5uy_|RD|UU|FL)[A-Za-z0-9_-]{8,}$").matches(trimmed)) return trimmed
        return null
    }

    fun importPlaylistFromUrl(url: String, onImported: (LocalPlaylist) -> Unit = {}) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) {
            showToast("Paste a Spotify, Apple Music, YouTube Music, or SoundCloud link")
            return
        }
        val platform = com.axiotune.app.data.PlaylistImporter.detectPlatform(trimmed)
        val ytRawId = extractPlaylistIdFromUrl(trimmed)
        if (platform == com.axiotune.app.data.ImportPlatform.YOUTUBE || ytRawId != null) {
            val rawId = ytRawId ?: run {
                showToast("Paste a valid YouTube Music playlist link")
                return
            }
            val bid = if (rawId.startsWith("VL")) rawId else "VL$rawId"
            showToast("Importing playlist…")
            _state.update { it.copy(importProgressText = "Importing YouTube Music playlist…") }
            scope.launch {
                try {
                    val realTitle = runCatching { innerTube.fetchPlaylistTitle(bid) }.getOrDefault("")
                    val meta = runCatching { innerTube.fetchPlaylistMeta(bid) }.getOrNull()
                    val tracks = runCatching { innerTube.fetchPlaylistTracks(bid) }.getOrDefault(emptyList())
                    if (meta == null && tracks.isEmpty()) {
                        showToast("Couldn't load playlist — check the link")
                        return@launch
                    }
                    val title = realTitle.ifBlank { "Imported Playlist (${tracks.size})" }
                    val cover = meta?.first.orEmpty().ifBlank { tracks.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl.orEmpty() }
                    val sub = if (tracks.isNotEmpty()) "${tracks.size} song${if (tracks.size == 1) "" else "s"}" else meta?.second.orEmpty()
                    val pl = LocalPlaylist(id = bid, name = title, coverUrl = cover, subtitle = sub, isRemote = true)
                    val next = (listOf(pl) + _state.value.playlists).distinctBy { it.id }
                    store.savePlaylists(next)
                    _state.update { it.copy(playlists = next) }
                    showToast("Imported \"$title\" (${tracks.size} songs)")
                    onImported(pl)
                } finally {
                    _state.update { it.copy(importProgressText = "") }
                }
            }
            return
        }
        if (platform == com.axiotune.app.data.ImportPlatform.UNKNOWN) {
            showToast("Paste a Spotify, Apple Music, YouTube Music, or SoundCloud link")
            return
        }
        showToast("Reading ${platform.label} playlist…")
        _state.update { it.copy(importProgressText = "Reading ${platform.label} playlist…") }
        scope.launch {
            try {
                val extracted = runCatching {
                    com.axiotune.app.data.PlaylistImporter.extractExternalPlaylist(trimmed)
                }.getOrNull()
                if (extracted == null || extracted.tracks.isEmpty()) {
                    showToast("Couldn't read ${platform.label} playlist — make sure it's public")
                    return@launch
                }
                val matched = com.axiotune.app.data.PlaylistImporter.matchTracksToYouTube(
                    refs = extracted.tracks,
                    innerTube = innerTube
                ) { done, total ->
                    _state.update { it.copy(importProgressText = "Matching ${platform.label}: $done / $total songs…") }
                }
                if (matched.isEmpty()) {
                    showToast("No playable matches found on YouTube Music")
                    return@launch
                }
                val localId = "imp_${UUID.randomUUID().toString().take(8)}"
                val cover = matched.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl.orEmpty().ifBlank { extracted.coverUrl }
                val pl = LocalPlaylist(
                    id = localId,
                    name = extracted.title,
                    trackIds = matched.map { it.id },
                    coverUrl = cover,
                    subtitle = "${matched.size} song${if (matched.size == 1) "" else "s"} • ${platform.label}",
                    isRemote = false
                )
                store.savePlaylistTracks(localId, matched)
                val next = listOf(pl) + _state.value.playlists
                store.savePlaylists(next)
                _state.update { it.copy(playlists = next) }
                showToast("Imported \"${pl.name}\" (${matched.size} songs)")
                onImported(pl)
            } finally {
                _state.update { it.copy(importProgressText = "") }
            }
        }
    }

    fun importLibraryCsv(rawText: String, playlistName: String = "Imported Library", onImported: (LocalPlaylist) -> Unit = {}) {
        val extracted = com.axiotune.app.data.PlaylistImporter.parseCsvOrTextList(rawText, playlistName.ifBlank { "Imported Library" })
        if (extracted.tracks.isEmpty()) {
            showToast("No songs found in file")
            return
        }
        showToast("Matching ${extracted.tracks.size} songs…")
        _state.update { it.copy(importProgressText = "Matching 0 / ${extracted.tracks.size} songs…") }
        scope.launch {
            try {
                val matched = com.axiotune.app.data.PlaylistImporter.matchTracksToYouTube(
                    refs = extracted.tracks,
                    innerTube = innerTube
                ) { done, total ->
                    _state.update { it.copy(importProgressText = "Matching library: $done / $total songs…") }
                }
                if (matched.isEmpty()) {
                    showToast("No playable matches found")
                    return@launch
                }
                val localId = "csv_${UUID.randomUUID().toString().take(8)}"
                val pl = LocalPlaylist(
                    id = localId,
                    name = extracted.title,
                    trackIds = matched.map { it.id },
                    coverUrl = matched.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl.orEmpty(),
                    subtitle = "${matched.size} song${if (matched.size == 1) "" else "s"} • CSV",
                    isRemote = false
                )
                store.savePlaylistTracks(localId, matched)
                val next = listOf(pl) + _state.value.playlists
                store.savePlaylists(next)
                _state.update { it.copy(playlists = next) }
                showToast("Imported \"${pl.name}\" (${matched.size} songs)")
                onImported(pl)
            } finally {
                _state.update { it.copy(importProgressText = "") }
            }
        }
    }

    fun addTrackToPlaylist(playlistId: String, track: Track) {
        val current = _state.value.playlists
        val idx = current.indexOfFirst { it.id == playlistId }
        if (idx < 0) return
        val pl = current[idx]
        if (!pl.isRemote && track.id in pl.trackIds) {
            showToast("Already in \"${pl.name}\"")
            return
        }
        val updatedPl = pl.copy(
            trackIds = (pl.trackIds + track.id).distinct(),
            coverUrl = pl.coverUrl.ifBlank { track.coverUrl }
        )
        val next = current.toMutableList().apply { this[idx] = updatedPl }
        store.savePlaylists(next)
        if (!pl.isRemote) {
            val savedTracks = (store.getPlaylistTracks(pl.id) + track).distinctBy { it.id }
            store.savePlaylistTracks(pl.id, savedTracks)
        }
        _state.update { it.copy(playlists = next) }
        showToast("Added to \"${pl.name}\"")
        if (pl.isRemote && store.getAuthCookie().isNotBlank()) {
            scope.launch { runCatching { innerTube.addVideoToRemotePlaylist(pl.id, track.id) } }
        }
    }

    fun toggleShuffle() {
        upcomingShuffleIndex = -1
        failedPreloadKey = ""
        _state.update { it.copy(shuffle = !it.shuffle) }
        clearQueuedNextMediaItem()
        // Pre-cache works with BOTH Shuffle ON (via upcomingShuffleIndex) and Shuffle OFF
        scheduleNextTrackPreload(delayMs = 600L)
        syncNotificationControls()
        showToast(if (_state.value.shuffle) "Shuffle On" else "Shuffle Off")
    }

    fun cycleRepeat() {
        val next = when (_state.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        failedPreloadKey = ""
        _state.update { it.copy(repeatMode = next) }
        if (next == RepeatMode.ONE) clearQueuedNextMediaItem()
        else scheduleNextTrackPreload(delayMs = 600L)
        syncNotificationControls()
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
        if (liked) pendingUnlikeIds.remove(track.id) else pendingUnlikeIds.add(track.id)
        _state.update { it.copy(likes = updated) }
        syncNotificationControls()
        showToast(if (liked) "Added to Liked Songs" else "Removed from Liked Songs")
        if (store.getAuthCookie().isNotBlank()) {
            scope.launch {
                val ok = runCatching { innerTube.setLikeStatus(track.id, liked) }.getOrDefault(false)
                if (ok) pendingUnlikeIds.remove(track.id)
            }
        }
    }

    fun effectiveAudioQuality(): com.axiotune.app.model.AudioQuality {
        val s = _state.value.settings
        return if (com.axiotune.app.data.NetworkStatus.isWifiConnected(context)) {
            s.audioQuality
        } else {
            s.mobileAudioQuality
        }
    }

    fun downloadTracks(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        if (_state.value.settings.wifiOnlyDownloads && !com.axiotune.app.data.NetworkStatus.isWifiConnected(context)) {
            showToast("Wi-Fi only downloads enabled — connect to Wi-Fi")
            return
        }
        val downloadedIds = _state.value.downloads.map { it.track.id }.toSet()
        val pending = tracks.filter { it.id !in downloadedIds && activeDownloadJobs[it.id]?.isActive != true }
        if (pending.isEmpty()) {
            showToast("All songs already downloaded")
            return
        }
        showToast("Downloading ${pending.size} song(s)…")
        pending.forEach { downloadTrack(it) }
    }

    fun downloadTrack(track: Track) {
        if (_state.value.settings.wifiOnlyDownloads && !com.axiotune.app.data.NetworkStatus.isWifiConnected(context)) {
            showToast("Wi-Fi only downloads enabled — connect to Wi-Fi")
            return
        }
        if (_state.value.downloads.any { it.track.id == track.id }) {
            showToast("Already downloaded")
            return
        }
        if (activeDownloadJobs[track.id]?.isActive == true) return
        showToast("Downloading ${track.title}…")
        _state.update { s ->
            s.copy(
                downloadProgress = s.downloadProgress + (track.id to 0.01f),
                downloadingTracks = listOf(ActiveDownload(track, 0.01f)) + s.downloadingTracks.filterNot { it.track.id == track.id },
                failedDownloads = s.failedDownloads.filterNot { it.track.id == track.id }
            )
        }
        val job = scope.launch {
            try {
                val outcome = downloader.downloadTrack(track) { p, read, total ->
                    _state.update { s ->
                        s.copy(
                            downloadProgress = s.downloadProgress + (track.id to p),
                            downloadingTracks = s.downloadingTracks.map {
                                if (it.track.id == track.id) it.copy(progress = p, bytesRead = read, totalBytes = total) else it
                            }
                        )
                    }
                }
                val saved = outcome.record != null
                val reason = outcome.error.ifBlank { "error" }
                _state.update { s ->
                    val map = s.downloadProgress.toMutableMap().apply { remove(track.id) }
                    val active = s.downloadingTracks.filterNot { it.track.id == track.id }
                    val failed = if (saved) s.failedDownloads.filterNot { it.track.id == track.id }
                        else listOf(FailedDownload(track, reason)) + s.failedDownloads.filterNot { it.track.id == track.id }
                    s.copy(
                        downloadProgress = map,
                        downloadingTracks = active,
                        failedDownloads = failed.take(8),
                        downloads = store.getDownloads()
                    )
                }
                showToast(
                    if (saved) "Saved offline: ${track.title}"
                    else "Download failed (${reason.take(40)})"
                )
            } finally {
                activeDownloadJobs.remove(track.id)
                _state.update { s ->
                    s.copy(
                        downloadProgress = s.downloadProgress - track.id,
                        downloadingTracks = s.downloadingTracks.filterNot { it.track.id == track.id }
                    )
                }
            }
        }
        activeDownloadJobs[track.id] = job
    }

    fun dismissFailedDownload(trackId: String) {
        _state.update { s -> s.copy(failedDownloads = s.failedDownloads.filterNot { it.track.id == trackId }) }
    }

    fun deleteDownload(trackId: String) {
        activeDownloadJobs.remove(trackId)?.cancel()
        val next = downloader.deleteDownload(trackId)
        _state.update { s ->
            s.copy(
                downloads = next,
                downloadProgress = s.downloadProgress - trackId,
                downloadingTracks = s.downloadingTracks.filterNot { it.track.id == trackId }
            )
        }
        showToast("Removed offline copy")
    }

    fun isTrackCached(trackId: String): Boolean {
        if (_state.value.downloads.any { it.track.id == trackId }) return true
        if (audioCache.isCached(trackId)) return true
        return lyricsClient.cacheFileFor(trackId).exists()
    }

    fun removeFromCache(trackId: String) {
        activeDownloadJobs.remove(trackId)?.cancel()
        val hadDownload = _state.value.downloads.any { it.track.id == trackId }
        val next = if (hadDownload) downloader.deleteDownload(trackId) else _state.value.downloads
        audioCache.removeFile(trackId)
        runCatching { lyricsClient.cacheFileFor(trackId).delete() }
        _state.update { s ->
            s.copy(
                downloads = next,
                downloadProgress = s.downloadProgress - trackId,
                downloadingTracks = s.downloadingTracks.filterNot { it.track.id == trackId }
            )
        }
        refreshAudioCacheStats()
        showToast("Removed from cache")
    }

    fun clearAudioCache() {
        scope.launch(Dispatchers.IO) {
            audioCache.clearAll()
            _state.update { it.copy(audioCacheCount = 0, audioCacheBytes = 0L) }
        }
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
            upcomingShuffleIndex = -1
            failedPreloadKey = ""
            clearQueuedNextMediaItem()
            scheduleNextTrackPreload(delayMs = 600L)
            syncNotificationControls()
            showToast("Radio started • ${radio.size} songs")
        }
    }

    fun toggleFollowArtist(artist: ArtistItem) {
        val next = store.toggleFollowArtist(artist)
        val isNow = next.any {
            (artist.browseId.isNotBlank() && it.browseId == artist.browseId) ||
                it.name.equals(artist.name, true)
        }
        _state.update {
            it.copy(
                followedArtists = next,
                artists = (next + it.artists).distinctBy { a -> a.name.lowercase() }
            )
        }
        showToast(if (isNow) "Following ${artist.name}" else "Unfollowed ${artist.name}")
        if (artist.browseId.startsWith("UC") && store.getAuthCookie().isNotBlank()) {
            scope.launch { runCatching { innerTube.setArtistSubscribed(artist.browseId, isNow) } }
        }
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        sleepFadeActive = false
        if (minutes <= 0) {
            activePlayer()?.volume = 1f
            _state.update { it.copy(sleepTimerRemainingSec = null) }
            showToast("Sleep timer off")
            return
        }
        var remaining = minutes * 60
        _state.update { it.copy(sleepTimerRemainingSec = remaining) }
        showToast("Sleep timer set for $minutes min")
        sleepTimerJob = scope.launch {
            try {
                while (remaining > 0) {
                    delay(1_000L)
                    remaining--
                    _state.update { it.copy(sleepTimerRemainingSec = remaining) }
                    if (remaining in 1..5) {
                        sleepFadeActive = true
                        activePlayer()?.volume = (remaining / 5f).coerceIn(0.1f, 1f)
                    }
                }
                activePlayer()?.pause()
                activePlayer()?.volume = 1f
                _state.update { it.copy(sleepTimerRemainingSec = null) }
                showToast("Sleep timer paused playback")
            } finally {
                sleepFadeActive = false
            }
        }
    }

    fun openInYouTubeMusic(track: Track) {
        val url = "https://music.youtube.com/watch?v=${track.id}"
        runCatching {
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure { showToast("Couldn't open YouTube Music") }
    }

    fun shareTrack(track: Track) {
        val shareUrl = "https://music.youtube.com/watch?v=${track.id}"
        val text = "${track.title} — ${track.artist}\n$shareUrl"
        runCatching {
            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_SUBJECT, track.title)
                putExtra(android.content.Intent.EXTRA_TEXT, text)
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(
                android.content.Intent.createChooser(intent, "Share song")
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { showToast("Couldn't open share sheet") }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    fun openSystemEqualizer() {
        val intent = android.content.Intent(android.media.audiofx.AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
            val sid = PlaybackService.currentAudioSessionId.takeIf { it > 0 }
                ?: (activePlayer() as? ExoPlayer)?.audioSessionId?.takeIf { it > 0 }
                ?: 0
            if (sid > 0) putExtra(android.media.audiofx.AudioEffect.EXTRA_AUDIO_SESSION, sid)
            putExtra(android.media.audiofx.AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
            putExtra(android.media.audiofx.AudioEffect.EXTRA_CONTENT_TYPE, android.media.audiofx.AudioEffect.CONTENT_TYPE_MUSIC)
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
            .onFailure { showToast("No system equalizer found on this device") }
    }

    suspend fun loadFullArtistPage(artistName: String, browseId: String = "", avatarFallback: String = ""): ArtistPageData {
        val clean = artistName.substringBefore(",").trim()
        val full = runCatching { innerTube.fetchFullArtistPage(browseId, clean) }.getOrNull()
        if (full != null) {
            return if (full.bannerUrl.isBlank() && avatarFallback.isNotBlank()) {
                full.copy(bannerUrl = avatarFallback)
            } else full
        }
        val (name, tracks) = loadArtistTracks(clean, browseId)
        return ArtistPageData(
            browseId = browseId,
            name = name.ifBlank { clean },
            bannerUrl = avatarFallback.ifBlank { tracks.firstOrNull()?.coverUrl.orEmpty() },
            topSongs = tracks
        )
    }

    suspend fun loadMoreArtistSongs(allSongsBrowseId: String): List<Track> {
        if (allSongsBrowseId.isBlank()) return emptyList()
        return runCatching { innerTube.fetchPlaylistTracks(allSongsBrowseId) }.getOrDefault(emptyList())
    }

    suspend fun loadArtistTracks(artistName: String, browseId: String = ""): Pair<String, List<Track>> {
        if (browseId.startsWith("UC")) {
            val (ytName, ytTracks) = innerTube.fetchArtistTracksByBrowseId(browseId)
            if (ytTracks.isNotEmpty()) return ytName.ifBlank { artistName } to ytTracks
        }
        val (name, tracks) = axioWeb.fetchArtistTopTracks(artistName)
        if (tracks.isNotEmpty()) return name to tracks
        val fallback = runCatching { innerTube.searchSongs(artistName.substringBefore(",").trim()) }.getOrDefault(emptyList())
        return name.ifBlank { artistName } to fallback
    }

    suspend fun loadAlbumByBrowseId(browseId: String, fallbackTitle: String): Pair<String, List<Track>> {
        if (browseId.isNotBlank()) {
            val (ytTitle, ytTracks) = innerTube.fetchAlbumTracksByBrowseId(browseId)
            if (ytTracks.isNotEmpty()) return ytTitle.ifBlank { fallbackTitle } to ytTracks
        }
        return fallbackTitle to emptyList()
    }

    suspend fun loadAlbumTracks(track: Track): Pair<String, List<Track>> {
        val (name, tracks) = axioWeb.fetchAlbumForTrack(track.title, track.artist)
        return name.ifBlank { track.title } to tracks
    }

    fun clearHistory() {
        store.clearHistory()
        _state.update { it.copy(history = emptyList(), playCounts = emptyMap()) }
        showToast("Listening history cleared")
    }

    fun exportBackupJson(): String = com.axiotune.app.data.BackupManager.exportJson(store)

    fun importBackupJson(rawJson: String): com.axiotune.app.data.BackupImportResult {
        val res = com.axiotune.app.data.BackupManager.importJson(store, rawJson)
        if (res.ok) {
            val freshSettings = store.getSettings()
            PlaybackService.applyAudioSettings(
                speed = freshSettings.playbackSpeed,
                skipSilence = freshSettings.skipSilence,
                normalizeAudio = freshSettings.normalizeAudio
            )
            _state.update {
                it.copy(
                    settings = freshSettings,
                    likes = store.getLikes(),
                    history = store.getHistory(),
                    playCounts = store.getPlayCounts(),
                    playlists = store.getPlaylists(),
                    lyricsOffsetMs = store.getLyricsOffsetMs()
                )
            }
        }
        showToast(res.message)
        return res
    }

    suspend fun resolveTrackById(videoId: String): Track? {
        val results = innerTube.searchSongs(videoId)
        return results.firstOrNull { it.id == videoId }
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
        val prev = _state.value.settings
        val next = transform(prev)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
        if (prev.playbackSpeed != next.playbackSpeed ||
            prev.skipSilence != next.skipSilence ||
            prev.normalizeAudio != next.normalizeAudio
        ) {
            PlaybackService.applyAudioSettings(
                speed = next.playbackSpeed,
                skipSilence = next.skipSilence,
                normalizeAudio = next.normalizeAudio
            )
        }
        if (prev.audioQuality != next.audioQuality || prev.mobileAudioQuality != next.mobileAudioQuality) {
            clearQueuedNextMediaItem()
            scope.launch(Dispatchers.IO) {
                audioCache.clearAll()
                _state.update { it.copy(audioCacheCount = 0, audioCacheBytes = 0L) }
            }
        }
        if (!prev.videoPosters && next.videoPosters) {
            val cur = _state.value.currentTrack
            if (cur != null && _state.value.livePosterUrl.isBlank()) {
                posterJob?.cancel()
                posterJob = scope.launch {
                    val mp4 = axioWeb.fetchLivePosterUrl(cur.title, cur.artist)
                    if (mp4.isNotBlank() && _state.value.currentTrack?.id == cur.id && _state.value.settings.videoPosters) {
                        _state.update { it.copy(livePosterUrl = mp4) }
                    }
                }
            }
        }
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
                val filteredLikes = ytLikes.filterNot { it.id in pendingUnlikeIds }
                val merged = (filteredLikes + store.getLikes()).distinctBy { it.id }
                store.saveLikes(merged)
                _state.update { it.copy(likes = merged) }
            }
            if (ytHist.isNotEmpty()) {
                lastYtHistoryTracks = ytHist
                val sessionList = synchronized(sessionPlayedTracks) { sessionPlayedTracks.toList() }
                val merged = (sessionList + store.getHistory().take(6) + ytHist + store.getHistory()).distinctBy { it.id }.take(100)
                store.saveHistory(merged)
                val syncedShelves = if (_state.value.homeShelves.isNotEmpty()) {
                    val existingListen = _state.value.homeShelves.firstOrNull { it.title.contains("listen again", true) }
                    mergeListenAgainIntoShelves(
                        shelves = _state.value.homeShelves,
                        ytListenItems = lastYtListenItems.ifEmpty { existingListen?.items.orEmpty() },
                        ytListenId = existingListen?.id.orEmpty().ifBlank { "local_listen_again" },
                        ytListenBrowseId = existingListen?.moreBrowseId.orEmpty(),
                        historyOverride = merged
                    ).also { store.saveCachedHomeShelves(it) }
                } else _state.value.homeShelves
                _state.update { it.copy(history = merged, homeShelves = syncedShelves) }
            }
            if (ytPl.isNotEmpty()) {
                val merged = mergeRemotePlaylists(store.getPlaylists(), ytPl)
                store.savePlaylists(merged)
                _state.update { it.copy(playlists = merged) }
                scope.launch { enrichMissingPlaylistMeta(merged, forceRetry = true) }
            } else {
                scope.launch { enrichMissingPlaylistMeta(_state.value.playlists, forceRetry = true) }
            }
            if (ytArt.isNotEmpty()) {
                _state.update { it.copy(artists = (ytArt + it.artists).distinctBy { a -> a.name.lowercase() }) }
            }
            _state.update { it.copy(librarySyncing = false) }
            if (ytLikes.isEmpty() && ytPl.isEmpty() && ytArt.isEmpty() && ytHist.isEmpty()) {
                val why = innerTube.lastPlaylistError.ifBlank { "try signing in again" }
                showToast("Library sync failed: $why")
            } else {
                showToast("Synced ${ytLikes.size} likes, ${ytPl.size} playlists, ${ytArt.size} artists, ${ytHist.size} recent")
            }
        }
    }

    fun signOut() {
        store.clearAuth()
        pendingUnlikeIds.clear()
        lastYtListenItems = emptyList()
        lastYtHistoryTracks = emptyList()
        _state.update { it.copy(isLoggedIn = false, accountProfile = AccountProfile(), authVerifying = false) }
        showToast("Signed out")
        val cm = runCatching { CookieManager.getInstance() }.getOrNull()
        if (cm != null) {
            cm.removeAllCookies {
                runCatching { cm.flush() }
                if (!isReleased) {
                    scope.launch { loadInitialHome(refresh = true) }
                }
            }
        } else {
            loadInitialHome(refresh = true)
        }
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
        toastJob?.cancel()
        _state.update { it.copy(toast = msg) }
        toastJob = scope.launch {
            delay(2300L)
            _state.update { if (it.toast == msg) it.copy(toast = null) else it }
        }
    }

    fun release() {
        isReleased = true
        PlaybackService.releaseTransitionWakeLock()
        PlaybackService.setControlDelegate(null)
        pendingPlayback = null
        stopTicker()
        playJob?.cancel()
        homeJob?.cancel()
        lyricsJob?.cancel()
        posterJob?.cancel()
        radioJob?.cancel()
        preloadJob?.cancel()
        endWaitJob?.cancel()
        preloadWakeSignal?.complete(Unit)
        preloadWakeSignal = null
        historyReportJob?.cancel()
        sleepTimerJob?.cancel()
        playbackWatchdogJob?.cancel()
        searchJob?.cancel()
        moodJob?.cancel()
        toastJob?.cancel()
        activeDownloadJobs.values.forEach { it.cancel() }
        activeDownloadJobs.clear()
        controllerFuture?.let { f ->
            runCatching {
                MediaController.releaseFuture(f)
            }
            controllerFuture = null
        }
        mediaController?.let {
            runCatching { it.removeListener(playerListener) }
            runCatching { it.release() }
            mediaController = null
        }
        localPlayer?.let {
            runCatching { it.removeListener(playerListener) }
            runCatching { it.release() }
            localPlayer = null
        }
        scope.cancel()
    }
}
