package com.axiotune.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.axiotune.app.MainActivity
import com.axiotune.app.R
import com.axiotune.app.player.PlaybackService

/**
 * Non-exported receiver for widget button taps so external apps cannot spoof
 * playback actions against the exported [AxioTuneWidgetProvider].
 */
class AxioTuneWidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AxioTuneWidgetProvider.ACTION_TOGGLE,
            AxioTuneWidgetProvider.ACTION_NEXT -> {
                val handled = PlaybackService.dispatchWidgetAction(intent.action.orEmpty())
                if (!handled) {
                    // If service isn't active yet, open the app cleanly instead of controlling other apps.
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
        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, buildViews(context, title, artist, playing))
        }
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
                    Intent(context, AxioTuneWidgetActionReceiver::class.java).setAction(ACTION_TOGGLE),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_next,
                PendingIntent.getBroadcast(
                    context,
                    2,
                    Intent(context, AxioTuneWidgetActionReceiver::class.java).setAction(ACTION_NEXT),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            return views
        }
    }
}
