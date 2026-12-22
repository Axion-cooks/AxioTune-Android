package com.axiotune.app.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.axiotune.app.MainActivity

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
 * Foreground Media3 service enabling true background playback, lock-screen controls,
 * Bluetooth/headset keys, automatic headphone-unplug pause, and dynamic stream headers.
 */
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val dynamicHttpFactory = DataSource.Factory {
            val http = DefaultHttpDataSource.Factory()
                .setUserAgent(StreamHeaders.userAgent)
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(20_000)
                .setAllowCrossProtocolRedirects(true)
            val org = StreamHeaders.origin
            if (org.isNotBlank()) {
                http.setDefaultRequestProperties(mapOf("Origin" to org, "Referer" to "$org/"))
            }
            http.createDataSource()
        }
        val dataSourceFactory = DefaultDataSource.Factory(this, dynamicHttpFactory)

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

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
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
