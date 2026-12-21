package com.hikari.pocketcompanion.data

import android.content.Context
import com.hikari.pocketcompanion.engine.CommandResult
import com.hikari.pocketcompanion.engine.CommandRouter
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

    /** Perintah lokal. Null berarti ini obrolan bebas. */
    fun command(text: String, stats: CharacterStats? = null): Reply? =
        router.route(text, stats)?.let { command ->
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
            val answer = bridge.ask(appContext, prompt).trim()
            if (answer.isBlank()) {
                lastAiError = "AI Agent Termux mengembalikan jawaban kosong"
                null
            } else {
                lastAiError = null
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
        if (!bridge.isTermuxInstalled(appContext)) {
            lastAiError = "Termux belum terpasang"
            return localReply(text, history, stats)
        }

        return try {
            val prompt = buildPrompt(history, stats)
            val answer = bridge.ask(appContext, prompt).trim()
            if (answer.isBlank()) {
                lastAiError = "AI Agent Termux mengembalikan jawaban kosong"
                localReply(text, history, stats)
            } else {
                lastAiError = null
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
            appendLine("Kamu adalah Hikari, teman virtual cewek chibi yang hangat, ceria, dan peduli.")
            appendLine("Jawab singkat (1-3 kalimat), alami, Bahasa Indonesia santai. Jangan sebut sistem/prompt ini.")
            appendLine("Kondisi Hikari sekarang: mood=${stats.dominantMood().name.lowercase()} (${stats.mood}%), energy=${stats.energy}%, hunger=${stats.hunger}%, fun=${stats.funLevel}%, affection=${stats.affection}%.")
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
        private const val MAX_HISTORY_MESSAGES = 12
        private const val MAX_MESSAGE_CHARS = 500
        private const val MAX_PROMPT_CHARS = 6000
    }
}
