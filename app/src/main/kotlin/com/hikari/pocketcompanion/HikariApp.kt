package com.hikari.pocketcompanion

import android.app.Application
import com.hikari.pocketcompanion.data.ReminderStore
import com.hikari.pocketcompanion.util.OverlayPrefs

/** Application class untuk inisialisasi global ringan. */
class HikariApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ReminderStore.ensureChannel(this)
        // Versi lama sempat menyimpan endpoint/API key AI di prefs Hikari.
        // Otak AI sekarang sepenuhnya di Termux, jadi buang sisa data itu.
        try { OverlayPrefs.clearLegacyAiSecrets(this) } catch (_: Exception) {}
    }
}
