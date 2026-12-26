package com.axiotune.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import android.widget.RemoteViews
import com.axiotune.app.MainActivity
import com.axiotune.app.R

class AxioTuneWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val title = prefs.getString("title", "AxioTune").orEmpty().ifBlank { "AxioTune" }
        val artist = prefs.getString("artist", "Tap to open player").orEmpty().ifBlank { "Tap to open player" }
        val playing = prefs.getBoolean("playing", false)
        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, buildViews(context, title, artist, playing))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TOGGLE -> dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            ACTION_NEXT -> dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT)
        }
    }

    private fun dispatchMediaKey(context: Context, keyCode: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager ?: return
        val down = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
        val up = KeyEvent(KeyEvent.ACTION_UP, keyCode)
        am.dispatchMediaKeyEvent(down)
        am.dispatchMediaKeyEvent(up)
    }

    companion object {
        private const val PREFS = "axiotune_widget"
        const val ACTION_TOGGLE = "com.axiotune.app.widget.ACTION_TOGGLE"
        const val ACTION_NEXT = "com.axiotune.app.widget.ACTION_NEXT"

        fun refreshAll(context: Context, title: String, artist: String, isPlaying: Boolean) {
            runCatching {
                val appCtx = context.applicationContext
                val safeTitle = title.ifBlank { "AxioTune" }
                val safeArtist = artist.ifBlank { "Tap to open player" }
                appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString("title", safeTitle)
                    .putString("artist", safeArtist)
                    .putBoolean("playing", isPlaying)
                    .apply()
                val mgr = AppWidgetManager.getInstance(appCtx)
                val ids = mgr.getAppWidgetIds(ComponentName(appCtx, AxioTuneWidgetProvider::class.java))
                if (ids.isEmpty()) return
                val views = buildViews(appCtx, safeTitle, safeArtist, isPlaying)
                for (id in ids) mgr.updateAppWidget(id, views)
            }
        }

        private fun buildViews(context: Context, title: String, artist: String, isPlaying: Boolean): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.axiotune_widget)
            views.setTextViewText(R.id.widget_title, title)
            views.setTextViewText(R.id.widget_artist, artist)
            views.setTextViewText(R.id.widget_play, if (isPlaying) "❚❚" else "▶")

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            views.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(context, 0, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
            views.setOnClickPendingIntent(
                R.id.widget_play,
                PendingIntent.getBroadcast(
                    context,
                    1,
                    Intent(context, AxioTuneWidgetProvider::class.java).setAction(ACTION_TOGGLE),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_next,
                PendingIntent.getBroadcast(
                    context,
                    2,
                    Intent(context, AxioTuneWidgetProvider::class.java).setAction(ACTION_NEXT),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            return views
        }
    }
}
