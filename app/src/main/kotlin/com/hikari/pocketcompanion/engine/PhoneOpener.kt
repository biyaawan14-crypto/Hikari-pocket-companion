package com.hikari.pocketcompanion.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Menjalankan hasil [OpenParser]: hanya MEMBUKA aplikasi/situs/pengaturan, tidak mengirim atau menghapus apa pun. */
object PhoneOpener {
    private var cached: List<OpenParser.App> = emptyList()
    private var cachedAt = 0L

    /** Aplikasi yang punya ikon di layar utama. */
    @Synchronized
    fun apps(context: Context): List<OpenParser.App> {
        val now = System.currentTimeMillis()
        if (cached.isNotEmpty() && now - cachedAt < 5 * 60_000L) return cached
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        cached = try {
            pm.queryIntentActivities(launcher, 0).map {
                OpenParser.App(it.loadLabel(pm).toString(), it.activityInfo.packageName)
            }.filter { it.pkg != context.packageName }.distinctBy { it.pkg }
        } catch (_: Exception) {
            emptyList()
        }
        cachedAt = now
        return cached
    }

    /** @return kalimat jawaban Hikari, atau null bila bukan perintah buka. */
    fun handle(context: Context, text: String): Pair<String, Boolean>? {
        val list = OpenParser.parse(text, apps(context)) ?: return null
        return openAll(context, list) to list.any { it is OpenParser.Target.Play }
    }

    fun openAll(context: Context, list: List<OpenParser.Target>): String {
        val (ok, bad) = list.partition { open(context, it) }
        val parts = mutableListOf<String>()
        if (ok.isNotEmpty()) parts += OpenParser.sentence(ok)
        if (bad.isNotEmpty()) parts += "Maaf, ${bad.joinToString(" dan ") { it.label }} nggak mau kebuka."
        return parts.joinToString(" ")
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Exception) {
        false
    }

    private fun view(context: Context, url: String, packages: List<String>): Boolean {
        for (p in packages) {
            if (start(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(p))) return true
        }
        return start(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    private fun launch(context: Context, pkg: String): Boolean =
        context.packageManager.getLaunchIntentForPackage(pkg)?.let { start(context, it) } ?: false

    private fun open(context: Context, target: OpenParser.Target): Boolean = when (target) {
        is OpenParser.Target.Launch -> launch(context, target.pkg)
        is OpenParser.Target.Screen -> start(context, Intent(target.action))
        is OpenParser.Target.Web ->
            if (target.home) target.packages.any { launch(context, it) } || view(context, target.url, emptyList())
            else view(context, target.url, target.packages)
        is OpenParser.Target.Play -> {
            // Cari video teratas di latar (maks ±5 dtk); kalau gagal, buka halaman pencariannya.
            val app = context.applicationContext
            Thread {
                val search = "https://www.youtube.com/results?search_query=" + URLEncoder.encode(target.query, "UTF-8")
                view(app, firstVideo(search) ?: search, listOf("com.google.android.youtube"))
            }.start()
            true
        }
    }

    private fun firstVideo(search: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(search).openConnection() as HttpURLConnection
            conn.connectTimeout = 3_000
            conn.readTimeout = 4_000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/130.0 Safari/537.36")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            Regex("\"videoRenderer\":\\{\"videoId\":\"([\\w-]{11})\"").find(body)
                ?.let { "https://www.youtube.com/watch?v=" + it.groupValues[1] }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
