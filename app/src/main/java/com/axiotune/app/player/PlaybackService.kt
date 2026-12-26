package com.axiotune.app.player

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.LoudnessEnhancer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.axiotune.app.MainActivity
import com.axiotune.app.data.AudioCache
import com.axiotune.app.data.NetworkClient
import java.util.concurrent.TimeUnit

/**
 * Shared live HTTP header holder so PlaybackService's ExoPlayer ALWAYS sends the exact
 * User-Agent matched to the InnerTube client that issued the googlevideo stream URL.
 * Fixes silent HTTP 403 failures when controlling playback via MediaController.
 */
object StreamHeaders {
    @Volatile
    var userAgent: String =
        "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
    @Volatile
    var origin: String = ""
}

/**
 * Fails immediately on terminal HTTP errors (401/403/404/410) instead of burning
 * ~7 seconds per client inside ExoPlayer's default exponential retry backoff.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class FastFailLoadErrorPolicy : DefaultLoadErrorHandlingPolicy(/* minimumLoadableRetryCount = */ 1) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val ex = loadErrorInfo.exception
        if (ex is HttpDataSource.InvalidResponseCodeException &&
            ex.responseCode in intArrayOf(401, 403, 404, 410)
        ) {
            return C.TIME_UNSET
        }
        return if (loadErrorInfo.errorCount <= 1) 600L else C.TIME_UNSET
    }
}

/**
 * Foreground Media3 service enabling true background playback, lock-screen controls,
 * Bluetooth/headset keys, automatic headphone-unplug pause, and dynamic stream headers.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    private fun attachLoudnessEnhancer(sessionId: Int) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId <= 0) return
        runCatching {
            loudnessEnhancer?.release()
            loudnessEnhancer = LoudnessEnhancer(sessionId).apply {
                setTargetGain(350) // Gentle +3.5 dB loudness lift with headroom
                enabled = true
            }
        }.onFailure { loudnessEnhancer = null }
    }

    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // Shares NetworkClient.shared's HTTP/2 + TLS connection pool & DNS cache (no fresh handshake per track)
        val pooledHttpClient = NetworkClient.shared.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val reqBuilder = chain.request().newBuilder()
                    .header("User-Agent", StreamHeaders.userAgent)
                val org = StreamHeaders.origin
                if (org.isNotBlank()) {
                    reqBuilder.header("Origin", org).header("Referer", "$org/")
                }
                chain.proceed(reqBuilder.build())
            }
            .build()
        val okHttpFactory = OkHttpDataSource.Factory(pooledHttpClient)
        val defaultDsFactory = DefaultDataSource.Factory(this, okHttpFactory)
        val simpleCache = AudioCache.getSimpleCache(this)
        val dataSourceFactory: DataSource.Factory = if (simpleCache != null) {
            CacheDataSource.Factory()
                .setCache(simpleCache)
                .setUpstreamDataSourceFactory(defaultDsFactory)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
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

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(dataSourceFactory)
                    .setLoadErrorHandlingPolicy(FastFailLoadErrorPolicy())
            )
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.volume = 1.0f
        attachLoudnessEnhancer(player.audioSessionId)
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachLoudnessEnhancer(audioSessionId)
            }
        })

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openAppIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
