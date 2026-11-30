package com.hikari.pocketcompanion.data

import android.content.Context
import com.hikari.pocketcompanion.engine.CommandResult
import com.hikari.pocketcompanion.engine.CommandRouter
import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.CompanionMessage
import com.hikari.pocketcompanion.model.HikariActivity
import com.hikari.pocketcompanion.util.OverlayPrefs
import org.json.JSONObject

/**
 * Otak hybrid Hikari.
 *
 * Urutan keputusan:
 * 1. Perintah eksplisit → CommandRouter (offline, instan, aman).
 * 2. Obrolan bebas → AI eksternal HANYA bila pengguna mengaktifkan & mengisi endpoint.
 * 3. AI gagal / mati → RuleBasedBrain lokal supaya Hikari tetap merespons.
 *
 * AI eksternal tidak pernah mengakses kamera, mikrofon, layar, atau izin sensitif.
 */
class HybridBrain(
    context: Context,
    private val local: RuleBasedBrain = RuleBasedBrain(),
    private val client: QwenChatClient = QwenChatClient()
) {
    private val appContext = context.applicationContext
    private val router = CommandRouter()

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

    /** Dipanggil sebelum animasi TALK agar perintah lokal tidak tertimpa. */
    fun peekCommand(text: String): CommandResult? = router.route(text)

    suspend fun respond(
        text: String,
        history: List<CompanionMessage>,
        stats: CharacterStats
    ): Reply {
        router.route(text, stats)?.let { command ->
            return Reply(
                text = command.reply,
                activity = command.activity,
                expression = command.expression,
                intent = command.intent,
                cause = command.cause,
                result = command.result,
                source = "perintah lokal"
            )
        }

        if (!OverlayPrefs.isExternalAiEnabled(appContext)) return localReply(text, history, stats)

        val endpoint = OverlayPrefs.getAiEndpoint(appContext).trim()
        if (endpoint.isBlank()) {
            return localReply(text, history, stats).copy(
                result = "AI eksternal aktif tapi endpoint masih kosong"
            )
        }

        return try {
            val raw = client.replyStructured(
                history = history,
                endpoint = endpoint,
                apiKey = OverlayPrefs.getAiApiKey(appContext),
                stats = stats
            )
            val json = JSONObject(extractJson(raw))

            val aiText = safeText(json.optString("reply", "").ifBlank { raw })
            val activity = CommandRouter.activityFromName(json.optString("activity", "NONE"))
            val confidence = json.optDouble("confidence", 0.0).toFloat().coerceIn(0f, 1f)
            val confidenceLabel = "%.0f".format(confidence * 100)
            val safeActivity = activity?.takeIf { confidence >= 0.55f }
            val expression = CommandRouter.sanitizeExpression(json.optString("expression", ""))

            Reply(
                text = aiText.ifBlank { local.reply(text, history, stats) },
                activity = safeActivity,
                expression = expression,
                intent = Reply.INTENT_CHAT,
                cause = "keputusan AI eksternal (keyakinan $confidenceLabel%)",
                result = if (safeActivity != null) {
                    "AI mengusulkan ${safeActivity.label}; validator menyetujui"
                } else {
                    "AI hanya mengembalikan balasan teks"
                },
                source = "AI eksternal"
            )
        } catch (e: Exception) {
            localReply(text, history, stats).copy(
                result = "AI eksternal gagal, pakai otak lokal: ${e.message ?: "coba lagi ya"}"
            )
        }
    }

    private suspend fun localReply(
        text: String,
        history: List<CompanionMessage>,
        stats: CharacterStats
    ) = Reply(
        text = local.reply(text, history, stats),
        cause = "otak lokal",
        result = "balasan rule-based",
        source = "lokal"
    )

    /** Model kecil kadang membungkus JSON dalam kalimat; ambil objek pertamanya saja. */
    private fun extractJson(raw: String): String {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        return if (start >= 0 && end > start) raw.substring(start, end + 1) else raw
    }

    private fun safeText(value: String): String =
        value.trim().take(280).ifBlank { "Aku di sini~" }
}
