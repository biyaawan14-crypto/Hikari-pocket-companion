package com.hikari.pocketcompanion.engine

import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.HikariActivity

/**
 * Otak perintah lokal yang selalu jalan di overlay.
 *
 * Perintah eksplisit tidak pernah dikirim ke AI eksternal: responsnya instan,
 * offline, dan hasilnya dibatasi hanya pada aktivitas yang sudah dikenal Hikari.
 */
data class CommandResult(
    val intent: String,
    val activity: HikariActivity? = null,
    val reply: String,
    val expression: String? = null,
    val cause: String,
    val result: String,
    val confidence: Float = 1f
)

class CommandRouter {

    companion object {
        const val INTENT_ACTIVITY = "activity"
        const val INTENT_VOICE_OFF = "voice_off"
        const val INTENT_VOICE_ON = "voice_on"
        const val INTENT_SCREEN_PAUSE = "screen_pause"
        const val INTENT_SCREEN_STOP = "screen_stop"
        const val INTENT_SETTINGS = "settings"

        /** Hanya aksi yang benar-benar ada di hikari3d.html yang boleh dipakai AI. */
        private val SAFE_EXPRESSIONS = setOf(
            "idle", "walk", "eat", "drink", "sleep", "play", "dance", "read",
            "sit", "wave", "clean", "exercise", "think", "talk", "jump",
            "happy", "hungry", "sleepy", "blink", "cheer", "hug", "surprised",
            "wakeup", "lookaround", "sing", "daydream", "wait"
        )

        fun sanitizeExpression(value: String?): String? =
            value?.trim()?.lowercase()?.takeIf { it in SAFE_EXPRESSIONS }

        fun activityFromName(value: String?): HikariActivity? {
            val name = value?.trim().orEmpty()
            if (name.equals("NONE", ignoreCase = true) || name.isBlank()) return null
            return HikariActivity.values().firstOrNull {
                it.name.equals(name, ignoreCase = true)
            }
        }
    }

    /** Dipakai overlay sebelum memulai animasi:TALK supaya perintah tidak terselipi ngobrol. */
    fun route(text: String, stats: CharacterStats? = null): CommandResult? {
        val raw = text.trim()
        if (raw.isBlank()) return null
        val lower = raw.lowercase()

        // Negasi sederhana: "jangan makan" tidak boleh memicu EAT.
        if (listOf("jangan", "janganlah", "ga usah", "gak usah", "tidak usah", "batal")
                .any { lower.contains(it) }
        ) return null

        when {
            hits(lower, "matikan suara", "suara mati", "stop tts", "diam dulu", "jangan bicara") ->
                return simple(
                    INTENT_VOICE_OFF, "Oke, aku diam dulu ya. Mic masih bisa dipakai kalau kamu panggil~",
                    "perintah pengguna: matikan suara", "TTS dimatikan", "talk"
                )

            hits(lower, "nyalakan suara", "suara on", "hidupkan suara", "bicara lagi") ->
                return simple(
                    INTENT_VOICE_ON, "Oke, suaraku aktif lagi~",
                    "perintah pengguna: nyalakan suara", "TTS diaktifkan", "happy"
                )

            hits(lower, "jeda layar", "pause layar", "pause screen", "jeda analisis layar") ->
                return simple(
                    INTENT_SCREEN_PAUSE, "Oke, analisis layar dijeda. Aku nggak ngintip~",
                    "perintah pengguna: jeda screen awareness", "analisis visual dijeda", "idle"
                )

            hits(lower, "hentikan analisis layar", "stop layar", "matikan analisis layar") ->
                return simple(
                    INTENT_SCREEN_STOP, "Analisis layar dihentikan ya.",
                    "perintah pengguna: hentikan screen awareness", "analisis visual dihentikan", "idle"
                )

            hits(lower, "pengaturan", "settings", "atur suara", "atur ai") ->
                return simple(
                    INTENT_SETTINGS, "Buka tombol ⚙ di chat bar ya, semua pengaturan ada di sana~",
                    "perintah pengguna: pengaturan", "panel pengaturan disarankan", "think"
                )

            hits(lower, "status", "kabar", "gimana kabarnya", "keadaan kamu") ->
                return simple(
                    INTENT_ACTIVITY, statusLine(stats),
                    "perintah pengguna: minta status", "status kebutuhan dibacakan", "think"
                )
        }

        // Urutan penting: "bangun tidur" harus cocok dengan WAKE_UP, bukan SLEEP.
        val activity = when {
            hits(lower, "bangun", "wake up", "bangun tidur") -> HikariActivity.WAKE_UP
            hits(lower, "makan", "lapar", "feed", "suruh makan") -> HikariActivity.EAT
            hits(lower, "minum", "haus", "drink") -> HikariActivity.DRINK
            hits(lower, "tidur", "istirahat", "zzz", "sleep", "ngantuk banget") -> HikariActivity.SLEEP
            hits(lower, "main", "play", "games", "bermain") -> HikariActivity.PLAY
            hits(lower, "nari", "tari", "dance", "menari", "joget", "gaya lain") -> HikariActivity.DANCE
            hits(lower, "baca", "bukuin", "read", "membaca") -> HikariActivity.READ
            hits(lower, "jalan", "walk", "jelajah", "berjalan") -> HikariActivity.WALK
            hits(lower, "duduk", "sit", "duduk dulu") -> HikariActivity.SIT
            hits(lower, "bersih", "clean", "rapikan") -> HikariActivity.CLEAN
            hits(lower, "olahraga", "workout", "senam") -> HikariActivity.EXERCISE
            hits(lower, "pikir", "mikir", "think", "pikirin") -> HikariActivity.THINK
            hits(lower, "ngobrol", "bicara", "talk", "temani ngobrol") -> HikariActivity.TALK
            hits(lower, "lompat", "jump", "meloncat") -> HikariActivity.JUMP
            hits(lower, "nyanyi", "bern yanyi", "sing", "menyanyi") -> HikariActivity.SING
            hits(lower, "melamun", "daydream", "lamun") -> HikariActivity.DAYDREAM
            hits(lower, "lihat sekeliling", "look around", "lihatin sekeliling") ->
                HikariActivity.LOOK_AROUND
            hits(lower, "sapa", "wave", "melambaikan tangan", "halo hikari") -> HikariActivity.WAVE
            else -> return null
        }

        val reply = when (activity) {
            HikariActivity.EAT -> "Oke, aku makan~ 🍙"
            HikariActivity.DRINK -> "Minum dulu ya~ 🥤"
            HikariActivity.SLEEP -> "Oke... aku tidur sebentar 💤"
            HikariActivity.WAKE_UP -> "Hmm... aku bangun~ Ada apa? ☀️"
            HikariActivity.PLAY -> "Asik, ayo main! 🎮"
            HikariActivity.DANCE -> "Gas nari! 💃"
            HikariActivity.READ -> "Aku baca buku dulu ya~ 📖"
            HikariActivity.WALK -> "Yuk, jalan-jalan kecil~ 🚶"
            HikariActivity.SIT -> "Oke, aku duduk dulu."
            HikariActivity.WATCH -> "Aku ikut nonton ya~"
            HikariActivity.CLEAN -> "Aku rapikan sekarang~ 🧹"
            HikariActivity.EXERCISE -> "Semangat! Aku olahraga~ 💪"
            HikariActivity.THINK -> "Hmm, aku pikirin dulu ya~"
            HikariActivity.TALK -> "Aku dengerin, cerita dong~"
            HikariActivity.JUMP -> "Weee! ⬆️"
            HikariActivity.SING -> "Lagu apa ya~ 🎶 Aku nyanyi dulu!"
            HikariActivity.DAYDREAM -> "Aku melamun sebentar~ ✨"
            HikariActivity.LOOK_AROUND -> "Aku lihat sekeliling dulu ya~"
            HikariActivity.WAVE -> "Haihai~ 👋"
            else -> "Oke, aku ${activity.label} ya~"
        }

        return CommandResult(
            intent = INTENT_ACTIVITY,
            activity = activity,
            reply = reply,
            expression = expressionFor(activity),
            cause = "perintah pengguna: $raw",
            result = "aktivitas ${activity.label} berjalan ${activity.durationMs / 1000}s; kebutuhan diperbarui"
        )
    }

    private fun simple(
        intent: String,
        reply: String,
        cause: String,
        result: String,
        expression: String?
    ) = CommandResult(
        intent = intent,
        reply = reply,
        expression = sanitizeExpression(expression),
        cause = cause,
        result = result
    )

    private fun statusLine(stats: CharacterStats?): String {
        if (stats == null) return "Aku di sini~"
        return "Statusku: kenyang ${stats.hunger}%, senang ${stats.funLevel}%, " +
            "energi ${stats.energy}%, mood ${stats.mood}%."
    }

    private fun expressionFor(activity: HikariActivity): String = when (activity) {
        HikariActivity.EAT, HikariActivity.DRINK -> "eat"
        HikariActivity.SLEEP, HikariActivity.SLEEPY -> "sleepy"
        HikariActivity.WAKE_UP -> "wakeup"
        HikariActivity.PLAY, HikariActivity.DANCE, HikariActivity.SING -> "happy"
        HikariActivity.READ, HikariActivity.THINK, HikariActivity.DAYDREAM -> "think"
        HikariActivity.WALK -> "walk"
        HikariActivity.JUMP -> "jump"
        HikariActivity.WAVE, HikariActivity.GREET -> "wave"
        HikariActivity.SIT -> "sit"
        HikariActivity.WATCH -> "watch"
        HikariActivity.CLEAN -> "clean"
        HikariActivity.EXERCISE -> "exercise"
        else -> "talk"
    }

    private fun hits(lower: String, vararg words: String): Boolean =
        words.any { lower.contains(it) }
}
