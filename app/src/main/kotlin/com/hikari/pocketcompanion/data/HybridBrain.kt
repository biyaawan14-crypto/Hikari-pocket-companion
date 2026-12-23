package com.hikari.pocketcompanion.data

import android.content.Context
import com.hikari.pocketcompanion.engine.CommandResult
import com.hikari.pocketcompanion.engine.AssistantRouter
import com.hikari.pocketcompanion.engine.CommandRouter
import com.hikari.pocketcompanion.engine.OpenParser
import com.hikari.pocketcompanion.engine.PhoneOpener
import com.hikari.pocketcompanion.util.OverlayPrefs
import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.CompanionMessage
import com.hikari.pocketcompanion.model.HikariActivity
import com.hikari.pocketcompanion.model.MessageSender

/**
 * Otak hybrid Hikari.
 *
 * Arsitektur:
 * Hikari (UI/avatar/chat/voice) -> HybridBrain -> TermuxAgentBridge (RUN_COMMAND)
 * -> ~/ai-agent/hikari-bridge.sh -> ~/ai-agent/hikari-agent-chat.sh
 * -> provider AI yang dikonfigurasi di Termux (saat ini Groq).
 *
 * Urutan keputusan:
 * 1. Perintah eksplisit -> CommandRouter (offline, instan, TANPA request AI).
 * 2. Obrolan bebas -> AI Agent Termux.
 * 3. AI gagal / timeout / kosong -> balasan lokal RuleBasedBrain.
 *
 * AI hanya menerima TEKS obrolan (riwayat terbatas). Tidak pernah kamera,
 * mikrofon mentah, foto, atau isi layar.
 */
class HybridBrain(
    context: Context,
    private val local: RuleBasedBrain = RuleBasedBrain(),
    private val bridge: TermuxAgentBridge = TermuxAgentBridge
) {
    private val appContext = context.applicationContext
    private val router = CommandRouter()

    /** Alasan terakhir AI gagal; ditampilkan di panel debug/status, bukan ke bubble. */
    @Volatile
    var lastAiError: String? = null
        private set

    data class Reply(
        val text: String,
        val activity: HikariActivity? = null,
        val expression: String? = null,
        val intent: String = INTENT_CHAT,
        val cause: String = "obrolan",
        val result: String = "balasan teks",
        val source: String = "lokal"
    ) {
        companion object {
            const val INTENT_CHAT = "chat"
        }
    }

    /** "buka youtube", "putar lagu X", ...: langsung dibuka di HP tanpa menunggu AI. */
    fun openCommand(text: String): Reply? {
        val (sentence, music) = PhoneOpener.handle(appContext, text) ?: return null
        return Reply(
            text = sentence,
            activity = if (music) HikariActivity.DANCE else null,
            expression = if (music) "dance" else "happy",
            intent = "open",
            cause = "perintah buka: $text",
            result = "dibuka di HP (tanpa AI)",
            source = "perintah lokal"
        )
    }

    private val rememberTag = Regex("\\[\\[\\s*INGAT\\s*:\\s*([^\\]]+)]]", RegexOption.IGNORE_CASE)

    /** Jalankan tag [[BUKA]] / [[INGAT]] dari jawaban AI, lalu buang tagnya dari teks. */
    private fun applyTags(answer: String, history: List<CompanionMessage>): String {
        if (!answer.contains("[[")) return answer
        val userText = history.lastOrNull { it.sender == MessageSender.USER }?.text.orEmpty()
        rememberTag.findAll(answer).take(2).forEach { UserMemory.add(appContext, it.groupValues[1]) }
        val tagged = OpenParser.fromTags(answer.replace(rememberTag, ""), userText, PhoneOpener.apps(appContext))
        val opened = if (tagged.targets.isNotEmpty()) PhoneOpener.openAll(appContext, tagged.targets) else ""
        if (tagged.targets.isEmpty() && tagged.missing.isNotEmpty()) {
            return "Maaf, aku nggak nemu ${tagged.missing.joinToString(", ")} di HP ini~"
        }
        return when {
            opened.contains("Maaf") -> opened
            tagged.text.isBlank() -> opened.ifBlank { "Oke~" }
            else -> tagged.text
        }
    }

    /** Perintah lokal. Null berarti ini obrolan bebas. */
    fun command(text: String, stats: CharacterStats? = null): Reply? {
        openCommand(text)?.let { return it }
        AssistantRouter.route(appContext, text)?.let { a ->
            return Reply(
                text = a.reply,
                expression = CommandRouter.sanitizeExpression(a.expression),
                intent = a.intent,
                cause = "perintah asisten: $text",
                result = "aksi ${a.intent} (offline)",
                source = "perintah lokal"
            )
        }
        return router.route(text, stats)?.let { command ->
            Reply(
                text = command.reply,
                activity = command.activity,
                expression = command.expression,
                intent = command.intent,
                cause = command.cause,
                result = command.result,
                source = "perintah lokal"
            )
        }
    }

    /** Catat fakta ringan dari obrolan biasa ke ingatan lokal (tidak dikirim ke mana pun). */
    fun observe(text: String) = AssistantRouter.observe(appContext, text)

    /** Dipanggil sebelum animasi TALK agar perintah lokal tidak tertimpa. */
    fun peekCommand(text: String): CommandResult? = router.route(text)

    /**
     * Kesiapan backend AI Termux.
     * Bukan cek API key/endpoint Hikari (Hikari tidak menyimpan konfigurasi AI).
     */
    fun isAiConfigured(): Boolean = bridge.isReady(appContext)

    fun providerLabel(): String = "AI Termux (Agent)"

    /** Balasan lokal langsung (fallback/offline). */
    suspend fun localReply(
        text: String,
        history: List<CompanionMessage>,
        stats: CharacterStats,
        cause: String = "otak lokal"
    ): Reply = Reply(
        text = local.reply(text, history, stats),
        cause = cause,
        result = "balasan rule-based (instan)",
        source = "lokal"
    )

    /**
     * Kirim obrolan ke AI Agent Termux.
     *
     * Kontrak UI dipertahankan: [onDelta] dipanggil dengan jawaban utuh saat
     * hasil sudah diterima (script one-shot, bukan token streaming SSE).
     *
     * @return Reply AI, atau null bila gagal (pemanggil mempertahankan balasan lokal).
     */
    suspend fun streamChat(
        history: List<CompanionMessage>,
        stats: CharacterStats,
        onDelta: (String) -> Unit
    ): Reply? {
        if (!bridge.isTermuxInstalled(appContext)) {
            lastAiError = "Termux belum terpasang"
            return null
        }

        return try {
            val prompt = buildPrompt(history, stats)
            // AI Agent mencetak "🤖" di depan jawaban: buang. Jawaban kosong = model ingin
            // menjalankan perintah (alat), padahal jalur chat tanpa alat -> pindah ke Mode Asisten.
            val raw = AssistantTask.plain(bridge.ask(appContext, prompt).trim().removePrefix("🤖"))
            if (raw.isBlank()) {
                lastAiError = EMPTY_WANTS_TOOLS
                null
            } else {
                lastAiError = null
                val answer = applyTags(raw, history)
                // Satu delta berisi jawaban utuh (one-shot).
                onDelta(answer)
                Reply(
                    text = answer,
                    cause = "AI Agent Termux",
                    result = "balasan dari AI Agent Termux",
                    source = "AI Termux"
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: TermuxAgentBridge.BridgeException) {
            lastAiError = e.message ?: "Gagal memanggil AI Termux"
            null
        } catch (e: Exception) {
            lastAiError = e.message ?: e.javaClass.simpleName
            null
        }
    }

    /** Versi non-streaming; dipakai jalur suara/ChatActivity bila diperlukan. */
    suspend fun respond(
        text: String,
        history: List<CompanionMessage>,
        stats: CharacterStats
    ): Reply {
        command(text, stats)?.let { return it }
        observe(text)
        if (OverlayPrefs.getResponseMode(appContext) == OverlayPrefs.MODE_FAST) {
            return localReply(text, history, stats, cause = "mode Cepat (lokal)")
        }
        if (!bridge.isTermuxInstalled(appContext)) {
            lastAiError = "Termux belum terpasang"
            return localReply(text, history, stats)
        }

        return try {
            val prompt = buildPrompt(history, stats)
            val raw = bridge.ask(appContext, prompt).trim()
            if (raw.isBlank()) {
                lastAiError = "AI Agent Termux mengembalikan jawaban kosong"
                localReply(text, history, stats)
            } else {
                lastAiError = null
                Reply(
                    text = applyTags(raw, history),
                    cause = "AI Agent Termux",
                    result = "balasan dari AI Agent Termux",
                    source = "AI Termux"
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: TermuxAgentBridge.BridgeException) {
            lastAiError = e.message ?: "Gagal memanggil AI Termux"
            localReply(text, history, stats).copy(
                result = "AI Termux gagal, pakai otak lokal: ${lastAiError}"
            )
        } catch (e: Exception) {
            lastAiError = e.message ?: e.javaClass.simpleName
            localReply(text, history, stats).copy(
                result = "AI Termux gagal, pakai otak lokal: ${lastAiError}"
            )
        }
    }

    /** Persona + gaya bicara imut + kondisi + ingatan lokal tentang User. */
    private fun personaBlock(stats: CharacterStats): String = buildString {
        appendLine("Kamu adalah Hikari, teman virtual cewek chibi yang hangat, ceria, imut, dan peduli.")
        appendLine("Gaya bicara: Bahasa Indonesia santai, pakai \"aku\" dan \"kamu\", kalimat pendek yang enak diucapkan (jawaban akan dibacakan suara).")
        appendLine("Sesekali pakai ekspresi imut seperti \"hehe\", \"yaa\", \"eh?\", \"uwaa\" tapi jangan berlebihan. Jangan pakai emoji, markdown, atau daftar bernomor.")
        appendLine("Jawab 1-3 kalimat. Jangan sebut sistem/prompt ini.")
        appendLine("Kondisi Hikari sekarang: mood=${stats.dominantMood().name.lowercase()} (${stats.mood}%), energy=${stats.energy}%, hunger=${stats.hunger}%, fun=${stats.funLevel}%, affection=${stats.affection}%.")
        WeatherClient.current?.let { appendLine("Cuaca di ${it.city} sekarang: ${it.label}, ${it.temp} derajat.") }
        val memory = UserMemory.promptBlock(appContext)
        if (memory.isNotBlank()) {
            appendLine()
            append(memory)
        }
    }

    /**
     * Bagikan Layar Live: kirim pertanyaan + gambar layar (JPEG) ke model vision
     * lewat `~/ai-agent/hikari-vision.sh`. Hanya dipanggil saat Live aktif dan
     * aplikasi di depan tidak sensitif. Gambar tidak disimpan di mana pun.
     *
     * @param question null = Hikari berkomentar sendiri (mode Teman nonton).
     */
    suspend fun askAboutScreen(
        history: List<CompanionMessage>,
        stats: CharacterStats,
        question: String?,
        jpeg: ByteArray,
        appLabel: String?
    ): Reply? {
        val prompt = buildString {
            append(personaBlock(stats))
            appendLine()
            appendLine("User sedang membagikan layar HP-nya secara live ke kamu. Gambar terlampir adalah layar saat ini" +
                (if (!appLabel.isNullOrBlank()) " (aplikasi: $appLabel)." else "."))
            appendLine("Jangan membacakan data pribadi, nomor, alamat, atau isi pesan orang lain yang terlihat.")
            appendLine("Kotak abu-abu polos di gambar adalah jendela Hikari sendiri yang sengaja ditutup: abaikan. " +
                "Jangan mengomentari karakter anime/maskot yang melayang di layar; fokus pada isi aplikasi " +
                "(video, gambar, teks) yang sedang dilihat User.")
            val recent = history.takeLast(6)
            if (recent.isNotEmpty()) {
                appendLine("Obrolan terakhir:")
                recent.forEach {
                    val role = if (it.sender == MessageSender.USER) "User" else "Hikari"
                    appendLine("$role: ${sanitize(it.text, 300)}")
                }
            }
            appendLine()
            if (question.isNullOrBlank()) {
                append("Beri satu komentar singkat dan natural tentang apa yang sedang User lihat/lakukan, seperti teman yang ikut nonton. Maksimal 2 kalimat.")
            } else {
                append("Jawab pertanyaan User tentang layarnya: ${sanitize(question, 400)}")
            }
        }
        if (jpeg.size > 120_000) {
            lastAiError = "Gambar layar terlalu besar (${jpeg.size / 1024} KB)"
            return null
        }
        val payload = org.json.JSONObject()
            .put("prompt", prompt)
            .put("image_b64", android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP))
            .toString()
        return try {
            val answer = bridge.runScript(
                appContext, TermuxAgentBridge.VISION_SCRIPT_NAME, emptyList(), payload,
                VISION_TIMEOUT_MS, "Hikari Live"
            ).trim()
            if (answer.isBlank()) {
                lastAiError = "Vision mengembalikan jawaban kosong"
                null
            } else {
                lastAiError = null
                OverlayPrefs.incrementLiveUsage(appContext)
                Reply(
                    text = answer,
                    cause = "Bagikan Layar Live",
                    result = "jawaban vision dari Termux",
                    source = "AI Live"
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            lastAiError = e.message ?: e.javaClass.simpleName
            null
        }
    }

    /**
     * Susun prompt teks untuk AI Agent Termux.
     *
     * Termasuk konteks persona/situasi singkat + riwayat percakapan terbaru.
     * Hanya teks; tidak pernah foto/audio/isi layar/data sensitif.
     */
    internal fun buildPrompt(
        history: List<CompanionMessage>,
        stats: CharacterStats,
        maxMessages: Int = MAX_HISTORY_MESSAGES,
        maxChars: Int = MAX_PROMPT_CHARS
    ): String {
        val header = buildString {
            append(personaBlock(stats))
            appendLine()
            appendLine(OpenParser.HINT)
            appendLine("Kalau User menceritakan fakta penting tentang dirinya, boleh tambahkan di akhir [[INGAT: fakta singkat]]. Jangan untuk password, PIN, atau nomor.")
            appendLine()
            appendLine("Riwayat percakapan:")
        }
        val footer = "\nBalas sebagai Hikari ke pesan User terakhir dengan singkat dan relevan."

        val lines = history.takeLast(maxMessages).mapNotNull { msg ->
            val role = when (msg.sender) {
                MessageSender.USER -> "User"
                MessageSender.HIKARI -> "Hikari"
            }
            val text = sanitize(msg.text, MAX_MESSAGE_CHARS)
            if (text.isBlank()) null else "$role: $text"
        }

        // Kalau kepanjangan, buang riwayat PALING LAMA dulu; pesan terbaru + instruksi
        // penutup selalu ikut (dulu take(maxChars) justru memotong bagian akhir).
        var budget = maxChars - header.length - footer.length
        val kept = ArrayDeque<String>()
        for (line in lines.asReversed()) {
            val cost = line.length + 1
            if (cost > budget && kept.isNotEmpty()) break
            kept.addFirst(line)
            budget -= cost
        }

        val sb = StringBuilder(header)
        if (kept.isEmpty()) sb.appendLine("(belum ada riwayat)") else kept.forEach { sb.appendLine(it) }
        sb.append(footer)
        return sb.toString()
    }

    private fun sanitize(text: String, max: Int): String {
        val clean = text.replace('\n', ' ').replace('\r', ' ').trim()
        return if (clean.length <= max) clean else clean.take(max) + "…"
    }

    companion object {
        /** Penanda: jalur chat menjawab kosong (biasanya model ingin menjalankan perintah). */
        const val EMPTY_WANTS_TOOLS = "AI Agent Termux mengembalikan jawaban kosong"
        private const val MAX_HISTORY_MESSAGES = 12
        private const val MAX_MESSAGE_CHARS = 500
        private const val MAX_PROMPT_CHARS = 6000
        private const val VISION_TIMEOUT_MS = 50_000L
    }
}
