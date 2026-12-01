package com.hikari.pocketcompanion.data

import android.content.Context
import com.hikari.pocketcompanion.engine.CommandResult
import com.hikari.pocketcompanion.engine.CommandRouter
import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.CompanionMessage
import com.hikari.pocketcompanion.model.HikariActivity
import com.hikari.pocketcompanion.util.OverlayPrefs

/**
 * Otak hybrid Hikari.
 *
 * Urutan keputusan:
 * 1. Perintah eksplisit → CommandRouter (offline, instan, TANPA request AI).
 * 2. Obrolan bebas → balasan lokal instan + AI eksternal (streaming) menyusul.
 * 3. AI gagal / lambat / mati → balasan lokal dipertahankan.
 *
 * AI eksternal hanya menerima teks obrolan. Tidak pernah kamera, mikrofon,
 * foto, atau isi layar.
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

    /** AI eksternal siap dipakai? Butuh saklar aktif + endpoint terisi. */
    fun isAiConfigured(): Boolean =
        OverlayPrefs.isExternalAiEnabled(appContext) &&
            OverlayPrefs.getAiEndpoint(appContext).isNotBlank()

    fun providerLabel(): String {
        val id = OverlayPrefs.getAiProvider(appContext)
        return QwenChatClient.providerFor(id)?.label ?: "AI eksternal"
    }

    /** Balasan lokal yang langsung tampil, sebelum AI menjawab. */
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
     * Streaming obrolan bebas. Mengembalikan null bila AI tidak dipakai/gagal,
     * supaya pemanggil mempertahankan balasan lokal yang sudah tampil.
     */
    suspend fun streamChat(
        history: List<CompanionMessage>,
        stats: CharacterStats,
        onDelta: (String) -> Unit
    ): Reply? {
        if (!isAiConfigured()) return null

        return try {
            val answer = client.streamReply(
                history = history,
                endpoint = OverlayPrefs.getAiEndpoint(appContext),
                apiKey = OverlayPrefs.getAiApiKey(appContext),
                model = OverlayPrefs.getAiModel(appContext),
                stats = stats,
                readTimeoutMs = 8_000,
                onDelta = onDelta
            )
            if (answer.isBlank()) {
                null
            } else {
                Reply(
                    text = answer,
                    cause = "AI eksternal (${providerLabel()})",
                    result = "balasan streaming dari AI",
                    source = "AI eksternal"
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** Versi non-streaming; dipakai VoiceActivity/ChatActivity. */
    suspend fun respond(
        text: String,
        history: List<CompanionMessage>,
        stats: CharacterStats
    ): Reply {
        command(text, stats)?.let { return it }
        if (!isAiConfigured()) return localReply(text, history, stats)

        return try {
            val answer = client.reply(
                history = history,
                endpoint = OverlayPrefs.getAiEndpoint(appContext),
                apiKey = OverlayPrefs.getAiApiKey(appContext),
                model = OverlayPrefs.getAiModel(appContext),
                readTimeoutMs = 20_000
            )
            Reply(
                text = answer,
                cause = "AI eksternal (${providerLabel()})",
                result = "balasan AI non-streaming",
                source = "AI eksternal"
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            localReply(text, history, stats).copy(
                result = "AI eksternal gagal, pakai otak lokal: ${e.message ?: "coba lagi ya"}"
            )
        }
    }
}
