package com.hikari.pocketcompanion.engine

import android.content.Context
import com.hikari.pocketcompanion.data.ChatLog
import com.hikari.pocketcompanion.data.ReminderParser
import com.hikari.pocketcompanion.data.ReminderStore
import com.hikari.pocketcompanion.data.UserMemory
import com.hikari.pocketcompanion.data.WeatherClient
import com.hikari.pocketcompanion.util.OverlayPrefs

/**
 * Perintah "asisten" lokal (offline, tidak dikirim ke AI):
 * ingatan tentang user, pengingat/alarm, mini game, lemari baju, dan Bagikan Layar Live.
 * Dicek SEBELUM [CommandRouter] supaya "ingetin aku makan jam 12" tidak dikira perintah makan.
 */
object AssistantRouter {
    const val INTENT_MEMORY = "memory"
    const val INTENT_REMINDER = "reminder"
    const val INTENT_OPEN_GAME = "open_game"
    const val INTENT_OPEN_WARDROBE = "open_wardrobe"
    const val INTENT_OPEN_REMINDERS = "open_reminders"
    const val INTENT_LIVE_START = "live_start"
    const val INTENT_LIVE_STOP = "live_stop"
    const val INTENT_LIVE_PAUSE = "live_pause"
    const val INTENT_LIVE_RESUME = "live_resume"
    const val INTENT_CHAT_CLEARED = "chat_cleared"
    const val INTENT_WEATHER = "weather"
    const val INTENT_PRANK = "prank"

    data class Result(val intent: String, val reply: String, val expression: String = "talk")

    /** Judul pengingat yang masih menunggu jam (mis. "ingetin aku minum obat" -> "jam berapa?"). */
    private var pendingTitle: String? = null
    private var pendingUntil = 0L

    private val REMEMBER = Regex(
        "^(?:hikari[,\\s]+)?(?:tolong\\s+)?(?:inget|ingat)(?:lah|in)?(?:\\s+ya)?[,:\\s]+(?:bahwa\\s+|kalau\\s+|kalo\\s+)?(.{3,})$",
        RegexOption.IGNORE_CASE
    )
    private val NAME = Regex(
        "(?:nama(?:ku|\\s+aku|\\s+saya)|panggil\\s+(?:aku|saya))\\s+(?:adalah\\s+|itu\\s+)?([a-zA-Z][\\w'-]*(?:\\s+[a-zA-Z][\\w'-]*)?)",
        RegexOption.IGNORE_CASE
    )
    private val PASSIVE = listOf(
        Regex("\\baku\\s+(suka|benci|takut|alergi|kerja|kuliah|sekolah|tinggal)\\s+(.{2,60})", RegexOption.IGNORE_CASE),
        Regex("\\bhobi(?:ku|\\s+aku)\\s+(?:itu\\s+|adalah\\s+)?(.{2,60})", RegexOption.IGNORE_CASE),
        Regex("\\bulang\\s+tahun(?:ku|\\s+aku)\\s+(?:itu\\s+|tanggal\\s+)?(.{2,40})", RegexOption.IGNORE_CASE)
    )

    private val CITY = Regex("^(?:hikari[,\\s]+)?(?:(?:ganti|atur|set)\\s+)?kota(?:ku|\\s+aku|\\s+cuaca)\\s+(?:di\\s+|ke\\s+|jadi\\s+|itu\\s+)?([a-zA-Z][a-zA-Z .'-]{2,40})$", RegexOption.IGNORE_CASE)
    private val WEATHER_ASK = Regex("(gimana|bagaimana|sekarang|hari ini|di luar|lagi apa|panas|hujan|\\?)", RegexOption.IGNORE_CASE)

    fun route(context: Context, text: String, now: Long = System.currentTimeMillis()): Result? {
        val raw = text.trim()
        if (raw.isBlank()) return null
        val lower = raw.lowercase()

        // --- Pengingat ---
        if (ReminderParser.isRequest(lower)) {
            val parsed = ReminderParser.parse(raw, now) ?: return null
            if (parsed.at == null) {
                pendingTitle = parsed.title
                pendingUntil = now + 3 * 60_000L
                return Result(INTENT_REMINDER, "Siap~ mau diingetin jam berapa? Contoh: jam 8 malam, atau 30 menit lagi.", "think")
            }
            val r = ReminderStore.add(context, parsed.title, parsed.at)
            pendingTitle = null
            return Result(INTENT_REMINDER, "Oke! Aku ingetin \"${r.title}\" ${ReminderStore.formatTime(r.at)} ya~", "happy")
        }
        pendingTitle?.let { title ->
            if (now < pendingUntil) {
                val at = ReminderParser.parseTime(lower, now)
                if (at != null) {
                    pendingTitle = null
                    val r = ReminderStore.add(context, title, at)
                    return Result(INTENT_REMINDER, "Sip, \"${r.title}\" ${ReminderStore.formatTime(r.at)}. Nanti aku panggil~", "happy")
                }
            } else {
                pendingTitle = null
            }
        }
        if (has(lower, "daftar pengingat", "lihat pengingat", "pengingat apa aja", "pengingatku", "alarm apa aja")) {
            val list = ReminderStore.all(context)
            val reply = if (list.isEmpty()) "Belum ada pengingat. Bilang aja \"ingetin aku ... jam ...\"~"
            else "Pengingatmu: " + list.take(5).joinToString("; ") { "${it.title} (${ReminderStore.formatTime(it.at)})" }
            return Result(INTENT_OPEN_REMINDERS, reply, "think")
        }
        if (has(lower, "hapus semua pengingat", "batalin semua pengingat", "hapus semua alarm")) {
            ReminderStore.clear(context)
            return Result(INTENT_REMINDER, "Semua pengingat sudah aku hapus.", "talk")
        }

        // --- Ingatan ---
        if (has(lower, "lupakan semua", "lupain semua", "hapus ingatan", "hapus semua ingatan")) {
            UserMemory.clear(context)
            return Result(INTENT_MEMORY, "Oke... semua yang aku ingat tentang kamu sudah aku hapus.", "think")
        }
        if (has(lower, "kamu ingat apa", "kamu inget apa", "apa yang kamu ingat", "apa yang kamu inget",
                "kamu tau apa tentang aku", "kamu tahu apa tentang aku")
        ) {
            val name = UserMemory.userName(context)
            val facts = UserMemory.all(context)
            val reply = if (name.isBlank() && facts.isEmpty()) {
                "Aku belum ingat apa-apa. Cerita dong, atau bilang \"ingat ya, ...\"~"
            } else {
                val parts = mutableListOf<String>()
                if (name.isNotBlank()) parts.add("namamu $name")
                parts.addAll(facts.takeLast(5).map { it.text })
                "Aku ingat: " + parts.joinToString("; ") + " hehe~"
            }
            return Result(INTENT_MEMORY, reply, "happy")
        }
        NAME.find(raw)?.let { m ->
            val name = m.groupValues[1].trim()
            if (name.length >= 2 && !UserMemory.looksSensitive(name)) {
                UserMemory.setUserName(context, name)
                return Result(INTENT_MEMORY, "Salam kenal, ${UserMemory.userName(context)}! Aku ingat namamu ya~", "happy")
            }
        }
        if (!lower.contains("?") && !has(lower, "ingat nggak", "inget nggak", "ingat gak", "inget gak", "ingat ga")) {
            REMEMBER.find(raw)?.let { m ->
                val fact = toThirdPerson(m.groupValues[1])
                return if (UserMemory.looksSensitive(fact)) {
                    Result(INTENT_MEMORY, "Yang itu kayaknya rahasia (PIN/password/nomor). Jangan disimpan di aku ya~", "think")
                } else if (UserMemory.add(context, fact)) {
                    Result(INTENT_MEMORY, "Oke, aku ingat: $fact~", "happy")
                } else {
                    Result(INTENT_MEMORY, "Itu sudah aku ingat kok~", "happy")
                }
            }
        }

        // --- Cuaca & usil ---
        CITY.find(raw.trimEnd('.', '!', '~', ' '))?.let { m ->
            val city = m.groupValues[1].trim()
            OverlayPrefs.setWeatherCity(context, city)
            return Result(INTENT_WEATHER, "Oke, aku pantau cuaca $city ya~", "happy")
        }
        if (Regex("\\bcuaca\\b").containsMatchIn(lower) && (lower.length < 16 || WEATHER_ASK.containsMatchIn(lower))) {
            val w = WeatherClient.current
            val reply = when {
                OverlayPrefs.getWeatherCity(context).isBlank() -> "Kotamu di mana? Bilang aja \"kotaku Bandung\", nanti aku pantau cuacanya~"
                w == null -> "Aku belum dapat info cuacanya, coba tanya lagi sebentar lagi ya~"
                else -> "Di ${w.city} sekarang ${w.label}, ${w.temp} derajat" + when (w.kind) {
                    "rain", "storm" -> ". Jangan lupa payung ya~"
                    "hot" -> ". Banyak minum ya~"
                    else -> "~"
                }
            }
            return Result(INTENT_WEATHER, reply, "talk")
        }
        if (has(lower, "jangan usil", "berhenti usil", "stop usil")) {
            OverlayPrefs.setPrankMode(context, OverlayPrefs.PRANK_OFF)
            return Result(INTENT_WEATHER, "Hehe, oke, aku nggak usil lagi~", "happy")
        }
        if (has(lower, "usilin aku", "usil dong", "cilukba")) return Result(INTENT_PRANK, "Hihi~ awas ya!", "happy")

        // --- Riwayat chat ---
        if (has(lower, "hapus riwayat chat", "hapus chat", "bersihkan chat")) {
            ChatLog.clear(context)
            return Result(INTENT_CHAT_CLEARED, "Riwayat chat sudah bersih~", "talk")
        }

        // --- Mini game ---
        if (has(lower, "mini game", "main game", "main suit", "suit yuk", "ayo suit", "tebak angka",
                "main kuis", "kuis yuk", "ayo kuis", "main tebak")
        ) return Result(INTENT_OPEN_GAME, "Yeay, ayo main! Aku buka mini game-nya ya~", "cheer")

        // --- Lemari ---
        if (has(lower, "ganti baju", "lemari", "aksesori", "baju baru", "ganti outfit")) {
            return Result(INTENT_OPEN_WARDROBE, "Mau aku pakai baju apa? Aku buka lemarinya~", "happy")
        }

        // --- Bagikan Layar Live ---
        if (has(lower, "stop live", "hentikan live", "matikan live", "berhenti lihat layar", "udahan live", "selesai live")) {
            return Result(INTENT_LIVE_STOP, "Oke, aku berhenti lihat layarmu.", "talk")
        }
        if (has(lower, "jeda live", "pause live")) {
            return Result(INTENT_LIVE_PAUSE, "Live dijeda, aku nggak ngintip dulu~", "talk")
        }
        if (has(lower, "lanjut live", "lanjutkan live", "resume live")) {
            return Result(INTENT_LIVE_RESUME, "Live lanjut~", "happy")
        }
        if (has(lower, "bagikan layar", "share layar", "share screen", "mulai live", "lihat layarku",
                "liat layarku", "lihat layar aku", "liat layar aku", "live layar")
        ) return Result(INTENT_LIVE_START, "Boleh! Setujui izin layarnya dulu ya~", "happy")

        return null
    }

    /**
     * Saat Live aktif, hanya perintah kontrol Live yang diproses lokal; pertanyaan lain
     * (termasuk yang mengandung kata "lihat", "main", "baca") dijawab AI vision.
     */
    fun liveControl(text: String): Result? {
        val lower = text.lowercase()
        if (has(lower, "stop live", "hentikan live", "matikan live", "berhenti lihat layar", "udahan live", "selesai live")) {
            return Result(INTENT_LIVE_STOP, "Oke, aku berhenti lihat layarmu.", "talk")
        }
        if (has(lower, "jeda live", "pause live")) return Result(INTENT_LIVE_PAUSE, "Live dijeda, aku nggak ngintip dulu~", "talk")
        return null
    }

    /** Simpan diam-diam fakta ringan dari obrolan biasa ("aku suka kopi"). */
    fun observe(context: Context, text: String) {
        if (text.contains("?")) return
        for (regex in PASSIVE) {
            val m = regex.find(text) ?: continue
            val fact = toThirdPerson(m.value)
            if (!UserMemory.looksSensitive(fact)) UserMemory.add(context, fact)
            return
        }
    }

    private fun toThirdPerson(text: String): String {
        var t = text.trim().trimEnd('.', '!', '~')
        t = t.replace(Regex("^(aku|saya|gue|gw)\\s+", RegexOption.IGNORE_CASE), "User ")
        t = t.replace(Regex("\\b(aku|saya|gue|gw)\\b", RegexOption.IGNORE_CASE), "User")
        if (!t.startsWith("User", ignoreCase = true)) t = "User: $t"
        return t
    }

    private fun has(lower: String, vararg words: String): Boolean = words.any { lower.contains(it) }
}
