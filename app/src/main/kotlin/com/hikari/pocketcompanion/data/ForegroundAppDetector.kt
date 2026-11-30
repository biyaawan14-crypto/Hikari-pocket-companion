package com.hikari.pocketcompanion.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import com.hikari.pocketcompanion.model.ForegroundApp
import com.hikari.pocketcompanion.model.ScreenCategory

/**
 * Mendeteksi aplikasi depan memakai API publik UsageStatsManager.
 * Izin "Usage access" harus diberikan pengguna lewat Pengaturan; tidak ada
 * akses ke isi layar, pesan, atau password di sini.
 */
class ForegroundAppDetector(private val context: Context) {

    private val packageManager: PackageManager = context.packageManager
    private val usageStats: UsageStatsManager? =
        context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

    /** Paket yang tidak boleh dianalisis visual walau pengguna menyetujui MediaProjection. */
    val sensitivePackages: Set<String> = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger",
        "org.telegram.messenger.web", "com.facebook.orca", "com.facebook.messenger",
        "com.instagram.android", "com.discord", "com.linecorp.line",
        "com.google.android.gm", "com.android.email", "com.microsoft.outlook",
        "com.lastpass", "com.onepassword.android", "com.microsoft.authenticator",
        "com.mobile.bni", "id.co.bri", "com.bri.mobile", "com.bca",
        "com.mandiri", "id.co.bni.syariah", "com.cimbniaga.cimbclicks"
    )

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isSensitive(packageName: String): Boolean {
        val p = packageName.lowercase()
        return sensitivePackages.any { p == it || p.startsWith("$it.") }
    }

    fun currentApp(nowMs: Long = System.currentTimeMillis()): ForegroundApp? {
        val manager = usageStats ?: return null
        if (!hasUsageAccess()) return null

        val start = nowMs - 10L * 60 * 1000
        var packageName: String? = null
        var lastTime = -1L

        try {
            val events: UsageEvents? = manager.queryEvents(start, nowMs)
            if (events != null) {
                val event = UsageEvents.Event()
                while (events.hasNextEvent()) {
                    events.getNextEvent(event)
                    if (event.eventType != UsageEvents.Event.ACTIVITY_RESUMED) continue
                    val candidate = event.packageName ?: continue
                    if (!isTrackable(candidate) || event.timeStamp <= lastTime) continue
                    packageName = candidate
                    lastTime = event.timeStamp
                }
            }
        } catch (_: SecurityException) {
            return null
        } catch (_: Exception) {
            // Format events lama/perangkat tertentu: pakai fallback di bawah.
        }

        if (packageName == null) {
            try {
                val stats = manager.queryUsageStats(
                    UsageStatsManager.INTERVAL_DAILY,
                    start,
                    nowMs
                ).orEmpty()
                val recent = stats
                    .filter { isTrackable(it.packageName.orEmpty()) }
                    .maxByOrNull { it.lastTimeUsed }
                packageName = recent?.packageName
            } catch (_: SecurityException) {
                return null
            } catch (_: Exception) {
                return null
            }
        }

        val resolved = packageName ?: return null
        return buildApp(resolved)
    }

    private fun isTrackable(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        if (packageName == context.packageName) return false
        if (packageName == "com.android.systemui") return false
        val p = packageName.lowercase()
        return !p.contains("launcher") && !p.contains("keyguard")
    }

    private fun buildApp(packageName: String): ForegroundApp {
        val label = try {
            val info = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName
        } catch (_: Exception) {
            packageName
        }
        return ForegroundApp(packageName, label, categorize(packageName, label))
    }

    companion object {
        /** Kategori dari nama paket + label aplikasi. Tidak membaca konten apa pun. */
        fun categorize(packageName: String, label: String): ScreenCategory {
            val p = "$packageName ${label.lowercase()}".lowercase()

            return when {
                p.contains("youtube.music") || p.contains("spotify") ||
                    p.contains("joox") || p.contains("apple.music") ||
                    p.has("musik", "music", "lagu") -> ScreenCategory.MUSIC

                p.has("wattpad", "kindle", "books", "reader", "comik", "komik", "baca", "book") ->
                    ScreenCategory.READING

                p.has("whatsapp", "telegram", "messenger", "discord", "line", "instagram", "chat", "pesan") ->
                    ScreenCategory.MESSAGING

                p.has("youtube", "netflix", "tiktok", "video", "nonton", "streaming", "disney", "vlc") ->
                    ScreenCategory.VIDEO

                p.has("game", "mobilelegends", "mlbb", "freefire", "pubg", "roblox",
                    "minecraft", "clash", "genshin", "valorant", "coc", "playstation") ->
                    ScreenCategory.GAME

                p.has("shopee", "tokopedia", "lazada", "blibli", "bukalapak", "belanja", "shop", "marketplace") ->
                    ScreenCategory.SHOPPING

                p.has("maps", "waze", "navigasi", "peta", "gps") ->
                    ScreenCategory.MAPS

                p.has("chrome", "firefox", "browser", "edge", "duckduckgo", "brave") ->
                    ScreenCategory.BROWSING

                p.has("gmail", "drive", "docs", "sheets", "slides", "notion", "trello",
                    "slack", "zoom", "meet", "office", "mail", "kerja", "workspace") ->
                    ScreenCategory.WORK

                else -> ScreenCategory.OTHER
            }
        }

        private fun String.has(vararg words: String): Boolean = words.any { contains(it) }
    }
}
