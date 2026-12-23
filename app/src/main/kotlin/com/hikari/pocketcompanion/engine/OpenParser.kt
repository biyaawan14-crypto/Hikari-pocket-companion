package com.hikari.pocketcompanion.engine

import java.net.URLEncoder

/**
 * Buka-buka: "buka youtube", "putar lagu X", "cari Y di tiktok", "buka capcut dan wa".
 * Murni (tanpa Android) supaya bisa diuji terpisah. HANYA mengenali perintah membuka;
 * null berarti bukan perintah buka yang jelas, serahkan ke otak Hikari.
 */
object OpenParser {
    data class App(val label: String, val pkg: String)

    sealed class Target {
        abstract val label: String

        /** [packages]: aplikasi yang diutamakan bila terpasang, kalau tidak ada dibuka di browser. */
        data class Web(override val label: String, val url: String, val packages: List<String> = emptyList(), val home: Boolean = false) : Target()
        data class Launch(override val label: String, val pkg: String) : Target()
        data class Play(override val label: String, val query: String) : Target()

        /** Halaman pengaturan HP atau kamera; [action] = aksi Intent Android. */
        data class Screen(override val label: String, val action: String) : Target()
    }

    private class Site(
        val name: String, val aliases: List<String>, val url: String,
        val packages: List<String> = emptyList(), val search: String? = null
    )

    private const val YT = "com.google.android.youtube"
    private val TIKTOK = listOf("com.ss.android.ugc.trill", "com.zhiliaoapp.musically")

    private val SITES = listOf(
        Site("YouTube Music", listOf("youtube music", "yt music", "musik", "music"), "https://music.youtube.com", listOf("com.google.android.apps.youtube.music")),
        Site("YouTube", listOf("youtube", "yt", "yutub", "yutup", "you tube"), "https://www.youtube.com", listOf(YT), "https://www.youtube.com/results?search_query="),
        Site("TikTok", listOf("tiktok", "tik tok", "tictoc"), "https://www.tiktok.com", TIKTOK, "https://www.tiktok.com/search?q="),
        Site("Instagram", listOf("instagram", "ig", "insta"), "https://www.instagram.com", listOf("com.instagram.android")),
        Site("Facebook", listOf("facebook", "fb"), "https://www.facebook.com", listOf("com.facebook.katana", "com.facebook.lite")),
        Site("WhatsApp", listOf("whatsapp", "whats app", "wa"), "https://web.whatsapp.com", listOf("com.whatsapp", "com.whatsapp.w4b")),
        Site("Telegram", listOf("telegram", "tele"), "https://web.telegram.org", listOf("org.telegram.messenger")),
        Site("X", listOf("twitter"), "https://x.com", listOf("com.twitter.android"), "https://x.com/search?q="),
        Site("Pinterest", listOf("pinterest"), "https://www.pinterest.com", listOf("com.pinterest"), "https://www.pinterest.com/search/pins/?q="),
        Site("Google Maps", listOf("google maps", "gmaps", "maps", "peta"), "https://www.google.com/maps", listOf("com.google.android.apps.maps"), "https://www.google.com/maps/search/?api=1&query="),
        Site("Google Drive", listOf("google drive", "gdrive"), "https://drive.google.com", listOf("com.google.android.apps.docs")),
        Site("Google Translate", listOf("google translate", "translate", "terjemahan"), "https://translate.google.com", listOf("com.google.android.apps.translate")),
        Site("Gmail", listOf("gmail", "email"), "https://mail.google.com", listOf("com.google.android.gm")),
        Site("Google", listOf("google", "gugel", "internet"), "https://www.google.com", emptyList(), "https://www.google.com/search?q="),
        Site("Shopee", listOf("shopee", "shopi"), "https://shopee.co.id", listOf("com.shopee.id"), "https://shopee.co.id/search?keyword="),
        Site("Tokopedia", listOf("tokopedia", "tokped"), "https://www.tokopedia.com", listOf("com.tokopedia.tkpd"), "https://www.tokopedia.com/search?q="),
        Site("Spotify", listOf("spotify"), "https://open.spotify.com", listOf("com.spotify.music"), "https://open.spotify.com/search/"),
        Site("Netflix", listOf("netflix"), "https://www.netflix.com", listOf("com.netflix.mediaclient")),
        Site("Canva", listOf("canva", "kanva"), "https://www.canva.com", listOf("com.canva.editor")),
        Site("ChatGPT", listOf("chatgpt", "chat gpt"), "https://chatgpt.com", listOf("com.openai.chatgpt")),
        Site("GitHub", listOf("github", "git hub"), "https://github.com", listOf("com.github.android"))
    )

    private val SCREENS = listOf(
        Triple(Regex("^(pengaturan|setelan|setting(s)?) (hp|ponsel|android|sistem)$"), "pengaturan HP", "android.settings.SETTINGS"),
        Triple(Regex("^((pengaturan|setelan|setting) )?wi ?-?fi$"), "pengaturan WiFi", "android.settings.WIFI_SETTINGS"),
        Triple(Regex("^((pengaturan|setelan|setting) )?bluetooth$"), "pengaturan Bluetooth", "android.settings.BLUETOOTH_SETTINGS"),
        Triple(Regex("^(pengaturan|setelan|setting) (suara|volume)( hp)?$"), "pengaturan suara", "android.settings.SOUND_SETTINGS"),
        Triple(Regex("^(pengaturan|setelan|setting) (layar|kecerahan)( hp)?$"), "pengaturan layar", "android.settings.DISPLAY_SETTINGS"),
        Triple(Regex("^(pengaturan|setelan|setting) (baterai|batre|baterei)$"), "pengaturan baterai", "android.intent.action.POWER_USAGE_SUMMARY"),
        Triple(Regex("^(pengaturan|setelan|setting) (lokasi|gps)$"), "pengaturan lokasi", "android.settings.LOCATION_SOURCE_SETTINGS"),
        Triple(Regex("^(pengaturan|setelan|setting) (penyimpanan|memori)$"), "pengaturan penyimpanan", "android.settings.INTERNAL_STORAGE_SETTINGS"),
        Triple(Regex("^(kamera|camera)$"), "kamera", "android.media.action.STILL_IMAGE_CAMERA")
    )

    /** Sebutan sehari-hari -> kemungkinan nama aplikasi (beda-beda tiap merek/bahasa HP). */
    private val APP_ALIAS = mapOf(
        "kalkulator" to listOf("kalkulator", "calculator"),
        "galeri" to listOf("galeri", "gallery", "foto", "photos", "google foto"),
        "jam" to listOf("jam", "clock"), "alarm" to listOf("jam", "clock"),
        "telepon" to listOf("telepon", "phone"), "telpon" to listOf("telepon", "phone"),
        "kontak" to listOf("kontak", "contacts"), "kalender" to listOf("kalender", "calendar", "google kalender"),
        "catatan" to listOf("catatan", "notes", "google keep"),
        "file" to listOf("file", "files", "file manager", "manajer file", "file saya"),
        "file manager" to listOf("file manager", "manajer file", "files", "file saya"),
        "playstore" to listOf("google play store", "play store"), "play store" to listOf("google play store", "play store"),
        "chrome" to listOf("chrome", "google chrome"), "krom" to listOf("chrome"),
        "cap cut" to listOf("capcut"), "capkat" to listOf("capcut"), "kapkat" to listOf("capcut"), "kapkut" to listOf("capcut"),
        "ml" to listOf("mobile legends", "mobile legends: bang bang"), "epep" to listOf("free fire")
    )

    /** Kata yang sudah punya arti di Hikari sendiri: jangan direbut aplikasi lain. */
    private val RESERVED = setOf(
        "pengaturan", "settings", "setting", "setelan", "lemari", "baju", "aksesori", "pengingat", "daftar pengingat",
        "mini game", "minigame", "game", "chat", "riwayat", "riwayat chat", "live", "termux tugas"
    )

    private val LEAD = Regex("^(?:(?:hai|halo|hey|hei|eh|oke|ok|nah|hikari|hikaru|hik|tolong|tolongin|coba|bisa|boleh|minta|ayo|yuk|sekarang|dong|(?:aku|gue|gw|gua) (?:mau|minta|pengen)|kamu)[\\s,]+)+")
    private val TRAIL = Regex("(?:[\\s,]+(?:dong|ya|yah|yaa|deh|nih|sih|please|hikari|hik|sekarang|coba|aja|kan|nggak|enggak|gak|ga|buat (?:aku|gue|gw)))+$")
    private val OPEN = Regex("^(?:buka(?: ?(?:in|kan))?|open|bukak|bukakan)\\s+")
    private val PLAY = Regex("^(?:putar|puter|play|setel|nyalain|mainin)(?:in|kan)?\\s+")
    private val FIND_AT = Regex("^(?:cari(?:in|kan)?|search|nonton)\\s+(.+?)\\s+(?:di|lewat)\\s+([a-z ]+)$")
    private val OPEN_FIND = Regex("^(?:buka(?: ?(?:in|kan))?|open)\\s+(.+?)[\\s,]+(?:(?:terus|lalu|dan|trus|habis itu)\\s+)?(?:cari(?:in|kan)?|search)\\s+(.+)$")
    private val SONG = Regex("^(?:(lagu|musik|music|video)(?:nya)?\\s+)?(.+?)(\\s+di (?:youtube|yt|yutub))?$")
    private val SPLIT = Regex("\\s*,\\s*(?:(?:dan|sama|terus|lalu)\\s+)?|\\s+(?:dan|sama|terus|lalu|trus|habis itu)\\s+")
    private val DOMAIN = Regex("^(?:situs |web |website )?(?:https?://)?((?:[a-z0-9-]+\\.)+(?:com|id|net|org|io|dev|app|tv|ai|me|co|info))(/\\S*)?$")

    private fun enc(q: String) = URLEncoder.encode(q, "UTF-8").replace("+", "%20")
    private fun norm(s: String) = s.lowercase().replace(Regex("[“”\"'!?~]"), " ")
        .replace(Regex("[.;:]+(?=\\s|$)"), " ").replace(Regex("\\s+"), " ").replace(" ,", ",").trim().trimEnd(',', ' ')

    private fun lev(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 2) return 9
        var p = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val c = IntArray(b.length + 1); c[0] = i
            for (j in 1..b.length) c[j] = minOf(p[j] + 1, c[j - 1] + 1, p[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            p = c
        }
        return p[b.length]
    }

    /** Mirip (salah dengar): 1 huruf untuk kata >= 6 huruf, 2 huruf untuk >= 9. */
    private fun near(a: String, b: String): Boolean {
        val n = minOf(a.length, b.length)
        return a == b || (n >= 6 && lev(a, b) <= if (n >= 9) 2 else 1)
    }

    private fun site(t: String, fuzzy: Boolean): Site? =
        SITES.firstOrNull { t in it.aliases } ?: if (fuzzy) SITES.firstOrNull { s -> s.aliases.any { near(it, t) } } else null

    private fun app(t: String, apps: List<App>, fuzzy: Boolean): Target? {
        for (q in APP_ALIAS[t] ?: listOf(t)) {
            val hit = apps.firstOrNull { norm(it.label) == q }
                ?: if (q.length >= 4) apps.filter { norm(it.label).startsWith("$q ") }.minByOrNull { it.label.length } else null
            if (hit != null) return Target.Launch(hit.label, hit.pkg)
        }
        return if (fuzzy) apps.firstOrNull { near(norm(it.label), t) }?.let { Target.Launch(it.label, it.pkg) } else null
    }

    private fun home(s: Site) = Target.Web(s.name, s.url, s.packages, home = true)
    private fun find(name: String, q: String): Target? {
        val s = site(name.trim(), true) ?: return null
        return s.search?.takeIf { q.isNotBlank() }?.let { Target.Web("${s.name}, nyari \"$q\"", it + enc(q), s.packages) }
    }

    /** @param userText diisi bila [raw] berasal dari AI: alamat situs asing harus disebut sendiri oleh User. */
    fun target(raw: String, apps: List<App>, userText: String? = null): Target? {
        val t = norm(raw)
        if (t.isBlank() || t in RESERVED) return null
        SCREENS.firstOrNull { it.first.matches(t) }?.let { return Target.Screen(it.second, it.third) }
        DOMAIN.find(t)?.let { m ->
            val host = m.groupValues[1]
            val known = SITES.any { it.url.removePrefix("https://").removePrefix("www.").substringBefore('/') == host.removePrefix("www.") }
            if (userText != null && !known && !norm(userText).contains(host.removePrefix("www."))) return null
            return Target.Web(host, "https://$host" + m.groupValues[2])
        }
        Regex("^(?:aplikasi|app|game) (.+)$").find(t)?.let { m ->
            return app(m.groupValues[1], apps, true) ?: site(m.groupValues[1], true)?.let { home(it) }
        }
        site(t, false)?.let { return home(it) }
        return app(t, apps, false) ?: site(t, true)?.let { home(it) } ?: app(t, apps, true)
    }

    fun parse(text: String, apps: List<App>): List<Target>? {
        var t = norm(text)
        if (t.isBlank() || t.length > 200) return null
        t = t.replace(LEAD, "").replace(TRAIL, "").trim()
        FIND_AT.find(t)?.let { m -> return find(m.groupValues[2], m.groupValues[1])?.let { listOf(it) } }
        OPEN_FIND.find(t)?.let { m -> return find(m.groupValues[1], m.groupValues[2])?.let { listOf(it) } }
        if (PLAY.containsMatchIn(t)) {
            val rest = t.replace(PLAY, "")
            if (rest in listOf("lagu", "musik", "music")) return listOf(home(SITES.first()))
            val m = SONG.find(rest) ?: return null
            val kind = m.groupValues[1]
            if (kind.isBlank() && m.groupValues[3].isBlank()) return null
            val q = (if (kind.isNotBlank() && kind != "video") "lagu " else "") + m.groupValues[2]
            return listOf(Target.Play(m.groupValues[2], q))
        }
        if (!OPEN.containsMatchIn(t)) return null
        t = t.replace(OPEN, "")
        target(t, apps)?.let { return listOf(it) }
        val parts = t.split(SPLIT).map { it.replace(OPEN, "").replace(TRAIL, "").trim() }.filter { it.isNotBlank() }
        if (parts.size !in 2..5) return null
        // Satu saja tidak jelas -> jangan buka setengah-setengah.
        return parts.map { target(it, apps) ?: return null }
    }

    fun sentence(list: List<Target>): String {
        (list.singleOrNull() as? Target.Play)?.let { return "Oke, aku putar ${it.label} ya~" }
        val names = list.map { it.label }
        val joined = if (names.size > 1) names.dropLast(1).joinToString(", ") + " dan " + names.last() else names.first()
        return "Oke, aku buka $joined ya~"
    }

    // ---- Tag dari AI: [[BUKA: ...]] ----
    private val TAG = Regex("\\[\\[\\s*BUKA\\s*:\\s*([^\\]]+)]]", RegexOption.IGNORE_CASE)
    private val INTENT = Regex("\\b(buka\\w*|open|putar\\w*|puter\\w*|play|setel\\w*|nonton|denger\\w*|cari\\w*)\\b", RegexOption.IGNORE_CASE)
    private val NEGATED = Regex("\\b(jangan|nggak usah|gak usah|ga usah|tidak usah)\\b", RegexOption.IGNORE_CASE)

    data class Tagged(val text: String, val targets: List<Target>, val missing: List<String>)

    /** Tag hanya dituruti kalau pesan terakhir User memang meminta membuka/memutar sesuatu. */
    fun fromTags(reply: String, userText: String, apps: List<App>): Tagged {
        val names = TAG.findAll(reply).map { it.groupValues[1].trim() }.take(3).toList()
        val clean = reply.replace(TAG, "").trim()
        if (names.isEmpty() || !INTENT.containsMatchIn(userText) || NEGATED.containsMatchIn(userText)) return Tagged(clean, emptyList(), emptyList())
        val ok = mutableListOf<Target>(); val miss = mutableListOf<String>()
        for (n in names) {
            val t = if (Regex("^(cari|putar)", RegexOption.IGNORE_CASE).containsMatchIn(n)) parse(n, apps)?.firstOrNull() else target(n, apps, userText)
            if (t != null) ok += t else miss += n
        }
        return Tagged(clean, ok, miss)
    }

    const val HINT = "Kamu bisa membuka aplikasi dan situs di HP User. Kalau di pesan terakhir User minta itu, jawab singkat lalu tambahkan di akhir " +
        "[[BUKA: nama]], contoh [[BUKA: tiktok]], [[BUKA: capcut]], [[BUKA: cari kucing lucu di youtube]], [[BUKA: putar lagu hujan]]. Jangan pakai tag itu kalau tidak diminta."
}
