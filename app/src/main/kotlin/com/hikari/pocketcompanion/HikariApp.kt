package com.hikari.pocketcompanion

import android.app.Application
import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Mencatat crash terakhir ke file lokal (hanya di HP) supaya penyebab "aplikasi tiba-tiba
 * tertutup" bisa dibaca di layar utama dan disalin. Tidak dikirim ke mana pun.
 */
class HikariApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val version = try {
                    packageManager.getPackageInfo(packageName, 0).let { "${it.versionName} (${it.longVersionCode})" }
                } catch (_: Exception) { "?" }
                crashFile(this).writeText("$stamp • versi $version • thread ${thread.name}\n$sw".take(12_000))
            } catch (_: Throwable) {}
            previous?.uncaughtException(thread, error)
        }
    }

    companion object {
        fun crashFile(context: Context): File = File(context.filesDir, "last_crash.txt")

        fun lastCrash(context: Context): String? =
            crashFile(context).takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }

        fun clearCrash(context: Context) {
            crashFile(context).delete()
        }
    }
}
