package com.axiotune.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.widget.RemoteViews
import com.axiotune.app.MainActivity
import com.axiotune.app.R
import com.axiotune.app.data.NetworkClient
import com.axiotune.app.player.PlaybackService
import okhttp3.Request
import java.util.concurrent.Executors

/**
 * Non-exported receiver for widget button taps so external apps cannot spoof
 * playback actions against the exported [AxioTuneWidgetProvider].
 */
class AxioTuneWidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AxioTuneWidgetProvider.ACTION_PREV,
            AxioTuneWidgetProvider.ACTION_TOGGLE,
            AxioTuneWidgetProvider.ACTION_NEXT,
            AxioTuneWidgetProvider.ACTION_LIKE -> {
                val handled = PlaybackService.dispatchWidgetAction(intent.action.orEmpty())
                if (!handled) {
                    val open = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                    runCatching { context.startActivity(open) }
                }
            }
        }
    }
}

class AxioTuneWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val title = prefs.getString("title", "AxioTune").orEmpty().ifBlank { "AxioTune" }
        val artist = prefs.getString("artist", "Tap to open player").orEmpty().ifBlank { "Tap to open player" }
        val playing = prefs.getBoolean("playing", false)
        val liked = prefs.getBoolean("liked", false)
        val coverUrl = prefs.getString("cover", "").orEmpty()
        val art = if (coverUrl == cachedArtUrl) cachedArtBitmap else null
        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, buildViews(context, title, artist, playing, liked, art))
        }
        if (coverUrl.isNotBlank() && art == null) {
            loadArtAsync(context.applicationContext, coverUrl, title, artist, playing, liked)
        }
    }

    companion object {
        private const val PREFS = "axiotune_widget"
        const val ACTION_PREV = "com.axiotune.app.widget.ACTION_PREV"
        const val ACTION_TOGGLE = "com.axiotune.app.widget.ACTION_TOGGLE"
        const val ACTION_NEXT = "com.axiotune.app.widget.ACTION_NEXT"
        const val ACTION_LIKE = "com.axiotune.app.widget.ACTION_LIKE"

        private val artExecutor = Executors.newSingleThreadExecutor()
        @Volatile private var cachedArtUrl: String = ""
        @Volatile private var cachedArtBitmap: Bitmap? = null

        fun refreshAll(
            context: Context,
            title: String,
            artist: String,
            isPlaying: Boolean,
            coverUrl: String = "",
            isLiked: Boolean = false
        ) {
            runCatching {
                val appCtx = context.applicationContext
                val safeTitle = title.ifBlank { "AxioTune" }
                val safeArtist = artist.ifBlank { "Tap to open player" }
                appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString("title", safeTitle)
                    .putString("artist", safeArtist)
                    .putBoolean("playing", isPlaying)
                    .putBoolean("liked", isLiked)
                    .putString("cover", coverUrl)
                    .apply()
                val mgr = AppWidgetManager.getInstance(appCtx)
                val ids = mgr.getAppWidgetIds(ComponentName(appCtx, AxioTuneWidgetProvider::class.java))
                if (ids.isEmpty()) return
                val readyArt = if (coverUrl.isNotBlank() && coverUrl == cachedArtUrl) cachedArtBitmap else null
                val views = buildViews(appCtx, safeTitle, safeArtist, isPlaying, isLiked, readyArt)
                for (id in ids) mgr.updateAppWidget(id, views)
                if (coverUrl.startsWith("https://") && readyArt == null) {
                    loadArtAsync(appCtx, coverUrl, safeTitle, safeArtist, isPlaying, isLiked)
                }
            }
        }

        private fun loadArtAsync(
            context: Context,
            url: String,
            title: String,
            artist: String,
            isPlaying: Boolean,
            isLiked: Boolean
        ) {
            artExecutor.execute {
                val bmp = runCatching {
                    val req = Request.Builder().url(url).build()
                    NetworkClient.shared.newCall(req).execute().use { res ->
                        if (!res.isSuccessful) return@use null
                        val bytes = res.body?.bytes() ?: return@use null
                        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@use null
                        val size = 128
                        val scaled = Bitmap.createScaledBitmap(raw, size, size, true)
                        if (raw !== scaled) raw.recycle()
                        roundBitmap(scaled, 22f).also { if (it !== scaled) scaled.recycle() }
                    }
                }.getOrNull() ?: return@execute
                cachedArtUrl = url
                cachedArtBitmap = bmp
                runCatching {
                    val mgr = AppWidgetManager.getInstance(context)
                    val ids = mgr.getAppWidgetIds(ComponentName(context, AxioTuneWidgetProvider::class.java))
                    if (ids.isEmpty()) return@runCatching
                    val views = buildViews(context, title, artist, isPlaying, isLiked, bmp)
                    for (id in ids) mgr.updateAppWidget(id, views)
                }
            }
        }

        private fun roundBitmap(src: Bitmap, radius: Float): Bitmap {
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val path = Path().apply {
                addRoundRect(RectF(0f, 0f, src.width.toFloat(), src.height.toFloat()), radius, radius, Path.Direction.CW)
            }
            canvas.clipPath(path)
            canvas.drawBitmap(src, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            return out
        }

        private fun buildViews(
            context: Context,
            title: String,
            artist: String,
            isPlaying: Boolean,
            isLiked: Boolean,
            art: Bitmap?
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.axiotune_widget)
            views.setTextViewText(R.id.widget_title, title)
            views.setTextViewText(R.id.widget_artist, artist)
            views.setTextViewText(R.id.widget_play, if (isPlaying) "❚❚" else "▶")
            views.setTextViewText(R.id.widget_like, if (isLiked) "♥" else "♡")
            views.setTextColor(R.id.widget_like, if (isLiked) 0xFFFA243C.toInt() else 0xFF9898A3.toInt())
            if (art != null) {
                views.setImageViewBitmap(R.id.widget_art, art)
            } else {
                views.setImageViewResource(R.id.widget_art, R.mipmap.ic_launcher_round)
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            views.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(context, 0, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
            views.setOnClickPendingIntent(
                R.id.widget_prev,
                PendingIntent.getBroadcast(
                    context, 3,
                    Intent(context, AxioTuneWidgetActionReceiver::class.java).setAction(ACTION_PREV),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_play,
                PendingIntent.getBroadcast(
                    context, 1,
                    Intent(context, AxioTuneWidgetActionReceiver::class.java).setAction(ACTION_TOGGLE),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_next,
                PendingIntent.getBroadcast(
                    context, 2,
                    Intent(context, AxioTuneWidgetActionReceiver::class.java).setAction(ACTION_NEXT),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_like,
                PendingIntent.getBroadcast(
                    context, 4,
                    Intent(context, AxioTuneWidgetActionReceiver::class.java).setAction(ACTION_LIKE),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            return views
        }
    }
}
