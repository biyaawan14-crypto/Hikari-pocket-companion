package com.hikari.pocketcompanion.ui

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.model.CharacterMood
import com.hikari.pocketcompanion.util.OverlayPrefs

/** Widget layar utama: status Hikari, pesan terakhir, tombol Chat & Bicara. */
class HikariWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, build(context)) }
    }

    companion object {
        private var lastRefresh = 0L

        /** Dipanggil saat status disimpan; dibatasi supaya tidak boros baterai. */
        fun refresh(context: Context, force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!force && now - lastRefresh < 15_000L) return
            lastRefresh = now
            try {
                val manager = AppWidgetManager.getInstance(context) ?: return
                val ids = manager.getAppWidgetIds(ComponentName(context, HikariWidgetProvider::class.java))
                if (ids.isEmpty()) return
                val views = build(context)
                ids.forEach { manager.updateAppWidget(it, views) }
            } catch (_: Exception) {}
        }

        private fun build(context: Context): RemoteViews {
            val stats = OverlayPrefs.getStats(context)
            val mood = when (stats.dominantMood()) {
                CharacterMood.HUNGRY -> "Lapar"
                CharacterMood.BORED -> "Bosan"
                CharacterMood.SLEEPY -> "Ngantuk"
                CharacterMood.PLAYFUL -> "Semangat"
                CharacterMood.HAPPY -> "Senang"
                else -> "Santai"
            }
            val views = RemoteViews(context.packageName, R.layout.widget_hikari)
            views.setTextViewText(R.id.widgetStatus, "$mood • ♥ ${stats.affection}%")
            val last = OverlayPrefs.getLastMessage(context)
            views.setTextViewText(R.id.widgetMessage, last.ifBlank { "Ketuk untuk ngobrol~" })
            views.setOnClickPendingIntent(R.id.widgetRoot, open(context, "", 40))
            views.setOnClickPendingIntent(R.id.widgetChat, open(context, "chat", 41))
            views.setOnClickPendingIntent(R.id.widgetVoice, open(context, "voice", 42))
            return views
        }

        private fun open(context: Context, action: String, code: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (action.isNotBlank()) putExtra(MainActivity.EXTRA_WIDGET_ACTION, action)
            }
            return PendingIntent.getActivity(context, code, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
