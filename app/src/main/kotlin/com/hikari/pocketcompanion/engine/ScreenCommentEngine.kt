package com.hikari.pocketcompanion.engine

import com.hikari.pocketcompanion.model.ForegroundApp
import com.hikari.pocketcompanion.model.HikariActivity
import com.hikari.pocketcompanion.model.ScreenCategory
import com.hikari.pocketcompanion.model.ScreenReaction
import com.hikari.pocketcompanion.model.VisualLabel
import kotlin.random.Random

/**
 * Otak komentar kontekstual. Murni Kotlin: tidak tahu Context, UI, atau jaringan.
 * Semua kalimat hanya memakai kategori aplikasi/label objek generik — bukan isi layar.
 */
class ScreenCommentEngine(private val random: Random = Random.Default) {

    private val lastCommentAt = mutableMapOf<String, Long>()
    private val lastCommentText = mutableMapOf<String, String>()
    private val optionIndex = mutableMapOf<String, Int>()

    fun canReact(key: String, nowMs: Long, gapMs: Long): Boolean =
        nowMs - (lastCommentAt[key] ?: 0L) >= gapMs

    fun note(key: String, comment: String, nowMs: Long) {
        lastCommentAt[key] = nowMs
        lastCommentText[key] = comment
    }

    /** Komentar saat aplikasi yang diizinkan dibuka / berpindah konteks. */
    fun commentForApp(app: ForegroundApp, nowMs: Long): ScreenReaction? {
        val knownLine = APP_LINES[app.packageName.lowercase()]
        val safeLabel = app.label.take(24)
        val comment = knownLine ?: vary("app:${app.category}", APP_TEMPLATES[app.category].orEmpty())
            .replace("{app}", safeLabel)
            .takeIf { it.isNotBlank() }
            ?: return null

        return reaction(
            key = "app:${app.packageName}",
            comment = comment,
            category = app.category,
            cause = "aplikasi ${safeLabel} dibuka (diizinkan pengguna)",
            result = "komentar kontekstual, tanpa membaca isi aplikasi",
            durationMs = 6_000L,
            nowMs = nowMs
        )
    }

    /**
     * Komentar dari label visual ML Kit. Label yang tidak dikenal/sensitif sengaja
     * diabaikan supaya Hikari tidak mengklaim "tahu" gambar yang gagal dikenali.
     */
    fun commentForVisual(
        labels: List<VisualLabel>,
        app: ForegroundApp?,
        nowMs: Long
    ): ScreenReaction? {
        val safe = labels.firstOrNull { label ->
            val text = label.text.lowercase()
            label.confidence >= 0.55f && text !in BLOCKED_VISUAL_LABELS
        } ?: return null

        val text = safe.text.lowercase()
        val mapping = VISUAL_MAP.entries.firstOrNull { (needle, _) -> text.contains(needle) }?.value
            ?: return null
        val (commentTemplate, category) = mapping
        val comment = commentTemplate.replace("{app}", app?.label?.take(24).orEmpty().ifBlank { "layar" })

        return reaction(
            key = "visual:${text}",
            comment = comment,
            category = category,
            cause = "analisis visual setelah izin pengguna (${safe.text})",
            result = "komentar kontekstual tanpa menyimpan frame",
            durationMs = 6_500L,
            nowMs = nowMs
        )
    }

    private fun reaction(
        key: String,
        comment: String,
        category: ScreenCategory,
        cause: String,
        result: String,
        durationMs: Long,
        nowMs: Long
    ): ScreenReaction? {
        if (lastCommentText[key] == comment) return null
        note(key, comment, nowMs)

        val (activity, expression) = when (category) {
            ScreenCategory.VIDEO -> HikariActivity.WATCH to "watch"
            ScreenCategory.GAME -> HikariActivity.PLAY to "cheer"
            ScreenCategory.READING -> HikariActivity.READ to "read"
            ScreenCategory.MESSAGING -> HikariActivity.IDLE to "idle"
            ScreenCategory.MUSIC -> HikariActivity.DANCE to "sing"
            ScreenCategory.BROWSING -> HikariActivity.LOOK_AROUND to "lookaround"
            ScreenCategory.SHOPPING -> HikariActivity.THINK to "think"
            ScreenCategory.MAPS -> HikariActivity.LOOK_AROUND to "lookaround"
            ScreenCategory.WORK -> HikariActivity.THINK to "think"
            ScreenCategory.OTHER -> HikariActivity.IDLE to "idle"
            ScreenCategory.UNKNOWN -> HikariActivity.IDLE to "idle"
        }

        return ScreenReaction(
            comment = comment,
            activity = activity,
            expression = expression,
            cause = cause,
            result = result,
            durationMs = durationMs
        )
    }

    private fun vary(key: String, options: List<String>): String {
        if (options.isEmpty()) return ""
        val index = optionIndex[key] ?: random.nextInt(options.size)
        optionIndex[key] = (index + 1) % options.size
        return options[index]
    }

    companion object {
        private val APP_LINES = mapOf(
            "com.google.android.youtube" to "Lagi nonton YouTube ya? Hikari duduk manis nemenin~",
            "com.netflix.mediaclient" to "Netflix lagi~ Hikari ikut nonton dari sini, ya!",
            "com.zhiliaoapp.musically" to "Lagi scroll TikTok? Hikari ikut penasaran~",
            "com.google.android.apps.youtube.music" to "Lagi dengerin lagu? Hikari pengen nyanyi~",
            "com.spotify.music" to "Spotify aktif! Hikari jadi pengen goyang~",
            "com.mobile.legends" to "Semangat main ML ya! Hikari kasih cheer~",
            "com.dts.freefireth" to "Free Fire lagi? Hikari dukung dari pinggir~",
            "com.wattpad.android" to "Lagi baca cerita? Hikari ikut diam supaya tidak ganggu~",
            "com.amazon.kindle" to "Lagi baca buku ya? Hikari ikut duduk tenang~",
            "com.android.chrome" to "Lagi jelajah web? Hati-hati, banyak hal menarik~",
            "com.google.android.apps.maps" to "Lagi navigasi ya? Hikari jadi penunjuk arah kecil~",
            "com.shopee.android" to "Lagi belanja? Hikari bantu mikir mana yang paling lucu~"
        )

        private val APP_TEMPLATES = mapOf(
            ScreenCategory.VIDEO to listOf(
                "Lagi nonton video ya? Hikari duduk manis nemenin~",
                "Video-nya seru? Hikari ikut penasaran dari sini~"
            ),
            ScreenCategory.GAME to listOf(
                "Lagi main game? Hikari kasih semangat ya!",
                "Semangat mainnya~ Hikari turun cheer dari sini!"
            ),
            ScreenCategory.READING to listOf(
                "Lagi baca ya? Hikari ikut baca diam-diam~",
                "Ada {app} terbuka. Hikari turut duduk tenang~"
            ),
            ScreenCategory.MESSAGING to listOf(
                "Lagi chat ya? Hikari tidak ikut membaca isinya, cuma manggung di sini~",
                "{app} aktif. Hikari jaga privasi, tetap di sini ya~"
            ),
            ScreenCategory.MUSIC to listOf(
                "Lagi dengerin musik? Hikari pengen nyanyi~",
                "Musiknya enak? Hikari ikut goyang kecil~"
            ),
            ScreenCategory.BROWSING to listOf(
                "Lagi jelajah web? Hikari penasaran sama {app}~",
                "Kamu buka {app}, Hikari ikut melihat sekeliling~"
            ),
            ScreenCategory.SHOPPING to listOf(
                "Lagi belanja? Hikari bantu mikir mana yang paling lucu~",
                "{app} lagi dibuka. Hikari penasaran pilihanmu~"
            ),
            ScreenCategory.MAPS to listOf(
                "Lagi navigasi ya? Hikari jadi penunjuk arah kecil~",
                "Kamu buka {app}. Hikari ikut lihat arahnya~"
            ),
            ScreenCategory.WORK to listOf(
                "Lagi kerja? Semangat ya, Hikari jaga mood dari sini~",
                "{app} aktif. Hikari diam-diam dukung kamu~"
            ),
            ScreenCategory.OTHER to listOf(
                "Kamu buka {app}, Hikari penasaran~",
                "Ada {app} di layar. Hikari manggung di sini ya~"
            )
        )

        /** Label ML Kit yang terlalu umum/privat sengaja tidak dikomentari. */
        private val BLOCKED_VISUAL_LABELS = setOf(
            "text", "document", "handwriting", "keyboard", "screen", "screenshot",
            "person", "human", "face", "money", "receipt", "credit card", "id card",
            "passport", "password", "phone", "cell phone", "smartphone", "mobile phone"
        )

        /**
         * Hanya objek generik yang aman. Kunci dicocokkan sebagai substring label ML Kit.
         * Kalau tidak ada yang cocok, fungsi mengembalikan null (tidak mengarang).
         */
        private val VISUAL_MAP: Map<String, Pair<String, ScreenCategory>> = mapOf(
            "book" to ("Sepertinya ada buku di layar. Hikari ikut baca tenang~" to ScreenCategory.READING),
            "television" to ("Sepertinya ada tayangan di layar. Hikari duduk nemenin~" to ScreenCategory.VIDEO),
            "tv" to ("Sepertinya ada tayangan di layar. Hikari duduk nemenin~" to ScreenCategory.VIDEO),
            "video game" to ("Kayaknya ada game di layar. Hikari kasih cheer~" to ScreenCategory.GAME),
            "game" to ("Kayaknya ada game di layar. Hikari kasih cheer~" to ScreenCategory.GAME),
            "controller" to ("Ada kontrol game, ya? Semangat mainnya~" to ScreenCategory.GAME),
            "computer" to ("Sepertinya kamu di depan komputer. Hikari jaga semangat~" to ScreenCategory.WORK),
            "laptop" to ("Sepertinya kamu pakai laptop. Semangat ya~" to ScreenCategory.WORK),
            "guitar" to ("Ada gitar! Hikari pengen ikut nyanyi~" to ScreenCategory.MUSIC),
            "headphones" to ("Kayaknya lagi dengerin audio. Hikari ikut goyang~" to ScreenCategory.MUSIC),
            "map" to ("Sepertinya ada peta. Hikari ikut cari arah~" to ScreenCategory.MAPS),
            "car" to ("Ada mobil di layar. Hikari penasaran mau ke mana~" to ScreenCategory.MAPS),
            "donut" to ("Ada donut di layar! Hikari jadi lapar~" to ScreenCategory.OTHER),
            "pizza" to ("Ada pizza, ya? Hikari jadi pengen makan~" to ScreenCategory.OTHER),
            "cat" to ("Ada kucing! Hikari senang banget~" to ScreenCategory.OTHER),
            "dog" to ("Ada anjing! Hikari senang banget~" to ScreenCategory.OTHER)
        )
    }
}
