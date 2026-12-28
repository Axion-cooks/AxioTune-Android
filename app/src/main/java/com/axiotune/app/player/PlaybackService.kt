package com.axiotune.app.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.axiotune.app.MainActivity
import com.axiotune.app.R
import com.axiotune.app.data.AudioCache
import com.axiotune.app.data.NetworkClient
import com.axiotune.app.model.RepeatMode
import com.axiotune.app.widget.AxioTuneWidgetProvider
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class StreamHeaderPair(
    val userAgent: String,
    val origin: String,
    val clientName: String = "",
    val bitrateKbps: Int = 0
)

/**
 * Per-URL HTTP header registry so ExoPlayer can simultaneously play track A and pre-buffer
 * track B from different InnerTube client profiles with zero header collision.
 */
object StreamHeaders {
    private val byUrl = ConcurrentHashMap<String, StreamHeaderPair>()

    @Volatile
    var current: StreamHeaderPair = StreamHeaderPair(
        userAgent = "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
        origin = ""
    )

    fun update(userAgent: String, origin: String, clientName: String = "", bitrateKbps: Int = 0) {
        current = StreamHeaderPair(
            userAgent = userAgent,
            origin = origin,
            clientName = clientName,
            bitrateKbps = bitrateKbps
        )
    }

    fun put(url: String, userAgent: String, origin: String, clientName: String = "", bitrateKbps: Int = 0) {
        if (url.isBlank()) return
        if (byUrl.size > 60) {
            val iter = byUrl.keys.iterator()
            repeat(15) {
                if (iter.hasNext()) {
                    iter.next()
                    iter.remove()
                }
            }
        }
        byUrl[url] = StreamHeaderPair(
            userAgent = userAgent,
            origin = origin,
            clientName = clientName,
            bitrateKbps = bitrateKbps
        )
    }

    fun entryFor(url: String): StreamHeaderPair? = byUrl[url]

    fun forUrl(url: String): StreamHeaderPair = byUrl[url] ?: current
}

/**
 * Routes `http`/`https` requests through [CacheDataSource] while sending `file`/`content` URIs
 * straight to [DefaultDataSource] so pre-cached/offline local tracks are never double-written
 * into ExoPlayer's `exo_audio_cache`.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private class SchemeRoutingDataSource(
    private val httpCached: DataSource,
    private val direct: DataSource
) : DataSource {
    private var active: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        httpCached.addTransferListener(transferListener)
        direct.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val scheme = dataSpec.uri.scheme?.lowercase().orEmpty()
        val chosen = if (scheme == "http" || scheme == "https") httpCached else direct
        active = chosen
        return chosen.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        return active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
    }

    override fun getUri(): Uri? = active?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        active?.responseHeaders ?: emptyMap()

    override fun close() {
        val cur = active
        active = null
        cur?.close()
    }
}

/**
 * Fails immediately on terminal HTTP errors (401/403/404/410) instead of burning
 * ~7 seconds per client inside ExoPlayer's default exponential retry backoff.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class FastFailLoadErrorPolicy : DefaultLoadErrorHandlingPolicy(/* minimumLoadableRetryCount = */ 2) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val ex = loadErrorInfo.exception
        if (ex is HttpDataSource.InvalidResponseCodeException &&
            ex.responseCode in intArrayOf(401, 403, 404, 410)
        ) {
            return C.TIME_UNSET
        }
        return when (loadErrorInfo.errorCount) {
            1 -> 600L
            2 -> 1_500L
            else -> C.TIME_UNSET
        }
    }
}

/**
 * Foreground Media3 service enabling true background playback, lock-screen controls,
 * Samsung OneUI & Android notification controls (Previous, Play/Pause, Next, Like, Repeat),
 * Bluetooth/headset keys, automatic headphone-unplug pause, and dynamic stream headers.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var rawPlayer: ExoPlayer? = null

    interface MediaControlDelegate {
        fun onSkipNext()
        fun onSkipPrevious()
        fun onToggleLike()
        fun onCycleRepeat()
    }

    companion object {
        private const val ACTION_TOGGLE_LIKE = "com.axiotune.app.action.TOGGLE_LIKE"
        private const val ACTION_CYCLE_REPEAT = "com.axiotune.app.action.CYCLE_REPEAT"

        @Volatile
        var currentAudioSessionId: Int = 0
            private set

        @Volatile
        private var activePlayerRef: Player? = null

        @Volatile
        private var activeSessionRef: MediaSession? = null

        @Volatile
        private var activeEnhancerRef: LoudnessEnhancer? = null

        @Volatile
        private var normalizeAudioState: Boolean = true

        @Volatile
        private var playbackSpeedState: Float = 1.0f

        @Volatile
        private var skipSilenceState: Boolean = false

        @Volatile
        private var appContextRef: Context? = null

        @Volatile
        private var transitionWakeLock: PowerManager.WakeLock? = null

        @Volatile
        private var controlDelegate: MediaControlDelegate? = null

        @Volatile
        private var isLikedState: Boolean = false

        @Volatile
        private var repeatModeState: RepeatMode = RepeatMode.OFF

        @Volatile
        private var hasNextState: Boolean = true

        private val mainHandler = Handler(Looper.getMainLooper())

        fun setControlDelegate(delegate: MediaControlDelegate?) {
            controlDelegate = delegate
        }

        fun acquireTransitionWakeLock(timeoutMs: Long = 15_000L) {
            val ctx = appContextRef ?: return
            runCatching {
                val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
                val wl = transitionWakeLock ?: pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "AxioTune:TrackTransition"
                ).apply {
                    setReferenceCounted(false)
                    transitionWakeLock = this
                }
                wl.acquire(timeoutMs.coerceIn(2_000L, 25_000L))
            }
        }

        fun releaseTransitionWakeLock() {
            runCatching {
                transitionWakeLock?.let { if (it.isHeld) it.release() }
            }
        }

        fun syncNotificationState(isLiked: Boolean, repeatMode: RepeatMode, hasNext: Boolean) {
            val changed = isLiked != isLikedState || repeatMode != repeatModeState || hasNext != hasNextState
            isLikedState = isLiked
            repeatModeState = repeatMode
            hasNextState = hasNext
            if (changed) {
                mainHandler.post {
                    activeSessionRef?.let { session ->
                        runCatching { session.setCustomLayout(buildCustomButtons()) }
                    }
                }
            }
        }

        fun applyAudioSettings(speed: Float, skipSilence: Boolean, normalizeAudio: Boolean) {
            val safeSpeed = speed.coerceIn(0.5f, 2.0f)
            playbackSpeedState = safeSpeed
            skipSilenceState = skipSilence
            normalizeAudioState = normalizeAudio
            mainHandler.post {
                val p = activePlayerRef
                if (p != null) {
                    runCatching { p.setPlaybackSpeed(safeSpeed) }
                    val unwrapped = (p as? ForwardingPlayer)?.wrappedPlayer ?: p
                    if (unwrapped is ExoPlayer) {
                        runCatching { unwrapped.skipSilenceEnabled = skipSilence }
                    }
                }
                runCatching { activeEnhancerRef?.enabled = normalizeAudio }
            }
        }

        fun dispatchWidgetAction(action: String): Boolean {
            val player = activePlayerRef ?: return false
            mainHandler.post {
                when (action) {
                    AxioTuneWidgetProvider.ACTION_PREV -> {
                        val d = controlDelegate
                        if (d != null) d.onSkipPrevious()
                        else if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem()
                    }
                    AxioTuneWidgetProvider.ACTION_TOGGLE -> {
                        if (player.isPlaying) player.pause()
                        else if (player.mediaItemCount > 0) player.play()
                    }
                    AxioTuneWidgetProvider.ACTION_NEXT -> {
                        val d = controlDelegate
                        if (d != null) d.onSkipNext()
                        else if (player.hasNextMediaItem()) player.seekToNextMediaItem()
                    }
                    AxioTuneWidgetProvider.ACTION_LIKE -> {
                        controlDelegate?.onToggleLike()
                    }
                }
            }
            return true
        }

        private fun buildCustomButtons(): List<CommandButton> {
            val likeBtn = CommandButton.Builder()
                .setDisplayName(if (isLikedState) "Unlike" else "Like")
                .setIconResId(if (isLikedState) R.drawable.ic_notif_heart_filled else R.drawable.ic_notif_heart_outline)
                .setSessionCommand(SessionCommand(ACTION_TOGGLE_LIKE, Bundle.EMPTY))
                .setEnabled(true)
                .build()

            val (repLabel, repIcon) = when (repeatModeState) {
                RepeatMode.OFF -> "Repeat Off" to R.drawable.ic_notif_repeat_off
                RepeatMode.ALL -> "Repeat All" to R.drawable.ic_notif_repeat
                RepeatMode.ONE -> "Repeat One" to R.drawable.ic_notif_repeat_one
            }
            val repeatBtn = CommandButton.Builder()
                .setDisplayName(repLabel)
                .setIconResId(repIcon)
                .setSessionCommand(SessionCommand(ACTION_CYCLE_REPEAT, Bundle.EMPTY))
                .setEnabled(true)
                .build()

            return listOf(likeBtn, repeatBtn)
        }
    }

    private fun attachLoudnessEnhancer(sessionId: Int) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId <= 0) return
        currentAudioSessionId = sessionId
        runCatching {
            loudnessEnhancer?.release()
            loudnessEnhancer = LoudnessEnhancer(sessionId).apply {
                setTargetGain(350) // Gentle +3.5 dB loudness lift with headroom
                enabled = normalizeAudioState
            }
            activeEnhancerRef = loudnessEnhancer
        }.onFailure {
            loudnessEnhancer = null
            activeEnhancerRef = null
        }
    }

    override fun onCreate() {
        super.onCreate()
        appContextRef = applicationContext
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // Shares NetworkClient.shared's HTTP/2 + TLS connection pool & DNS cache (no fresh handshake per track).
        // callTimeout(0) is CRITICAL so long audio streams or paused max-buffer sockets are never killed mid-song!
        val pooledHttpClient = NetworkClient.shared.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val pair = StreamHeaders.forUrl(chain.request().url.toString())
                val reqBuilder = chain.request().newBuilder()
                    .header("User-Agent", pair.userAgent)
                if (pair.origin.isNotBlank()) {
                    reqBuilder.header("Origin", pair.origin).header("Referer", "${pair.origin}/")
                }
                chain.proceed(reqBuilder.build())
            }
            .build()
        val okHttpFactory = OkHttpDataSource.Factory(pooledHttpClient)
        val defaultDsFactory = DefaultDataSource.Factory(this, okHttpFactory)
        val simpleCache = AudioCache.getSimpleCache(this)
        val dataSourceFactory: DataSource.Factory = if (simpleCache != null) {
            val cacheDsFactory = CacheDataSource.Factory()
                .setCache(simpleCache)
                .setUpstreamDataSourceFactory(defaultDsFactory)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            DataSource.Factory {
                SchemeRoutingDataSource(
                    httpCached = cacheDsFactory.createDataSource(),
                    direct = defaultDsFactory.createDataSource()
                )
            }
        } else {
            defaultDsFactory
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 35_000,
                /* bufferForPlaybackMs = */ 500,
                /* bufferForPlaybackAfterRebufferMs = */ 1_500
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(dataSourceFactory)
                    .setLoadErrorHandlingPolicy(FastFailLoadErrorPolicy())
            )
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        exoPlayer.volume = 1.0f
        runCatching { exoPlayer.setPlaybackSpeed(playbackSpeedState) }
        runCatching { exoPlayer.skipSilenceEnabled = skipSilenceState }
        rawPlayer = exoPlayer
        attachLoudnessEnhancer(exoPlayer.audioSessionId)
        exoPlayer.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachLoudnessEnhancer(audioSessionId)
            }
        })

        // Wrap ExoPlayer so MediaSession / Samsung OneUI / lock-screen notifications ALWAYS show
        // Previous AND Next controls even though PlayerController resolves streams one item at a time.
        val sessionPlayer = object : ForwardingPlayer(exoPlayer) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> true
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> hasNextState || super.isCommandAvailable(command)
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun hasPreviousMediaItem(): Boolean = true

            override fun hasNextMediaItem(): Boolean = hasNextState || super.hasNextMediaItem()

            override fun seekToNext() {
                val d = controlDelegate
                if (d != null) mainHandler.post { d.onSkipNext() }
                else super.seekToNext()
            }

            override fun seekToNextMediaItem() {
                val d = controlDelegate
                if (d != null) mainHandler.post { d.onSkipNext() }
                else super.seekToNextMediaItem()
            }

            override fun seekToPrevious() {
                val d = controlDelegate
                if (d != null) mainHandler.post { d.onSkipPrevious() }
                else super.seekToPrevious()
            }

            override fun seekToPreviousMediaItem() {
                val d = controlDelegate
                if (d != null) mainHandler.post { d.onSkipPrevious() }
                else super.seekToPreviousMediaItem()
            }
        }
        activePlayerRef = sessionPlayer

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                    .add(SessionCommand(ACTION_TOGGLE_LIKE, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_CYCLE_REPEAT, Bundle.EMPTY))
                    .build()
                val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setAvailablePlayerCommands(playerCommands)
                    .setCustomLayout(buildCustomButtons())
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                when (customCommand.customAction) {
                    ACTION_TOGGLE_LIKE -> mainHandler.post { controlDelegate?.onToggleLike() }
                    ACTION_CYCLE_REPEAT -> mainHandler.post { controlDelegate?.onCycleRepeat() }
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
        }

        mediaSession = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(openAppIntent)
            .setCallback(callback)
            .setCustomLayout(buildCustomButtons())
            .build()
        activeSessionRef = mediaSession
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = rawPlayer
        if (player == null ||
            !player.playWhenReady ||
            player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED ||
            player.playbackState == Player.STATE_IDLE
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        releaseTransitionWakeLock()
        activeSessionRef = null
        activePlayerRef = null
        currentAudioSessionId = 0
        activeEnhancerRef = null
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        mediaSession?.run {
            release()
            mediaSession = null
        }
        rawPlayer?.release()
        rawPlayer = null
        super.onDestroy()
    }
}
