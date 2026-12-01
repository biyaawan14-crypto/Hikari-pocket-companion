package com.hikari.pocketcompanion.data

import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.CompanionMessage
import com.hikari.pocketcompanion.model.MessageSender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Client chat OpenAI-compatible yang ringan.
 *
 * Prinsip:
 * - Perintah tidak pernah lewat sini (ditangani CommandRouter lokal).
 * - Hanya obrolan bebas yang dikirim, dalam bentuk teks.
 * - Prompt pendek, history 6 pesan, max_tokens kecil supaya cepat di HP.
 * - [streamReply] memakai `stream=true` agar bubble bisa diisi bertahap.
 *
 * Endpoint, model, dan API key tidak di-hard-code; pengguna memilih preset
 * (Groq/Gemini/OpenAI) atau mengisi endpoint sendiri lewat panel pengaturan.
 */
class QwenChatClient {

    data class Provider(
        val id: String,
        val label: String,
        val endpoint: String,
        val model: String
    )

    companion object {
        const val DEFAULT_ENDPOINT = "http://127.0.0.1:8080/v1/chat/completions"

        /** Preset yang sudah diuji kompatibel dengan format OpenAI chat completions. */
        val PROVIDERS = listOf(
            Provider("local", "Lokal (llama-server)", DEFAULT_ENDPOINT, ""),
            Provider(
                "groq",
                "Groq (gratis, cepat)",
                "https://api.groq.com/openai/v1/chat/completions",
                "openai/gpt-oss-20b"
            ),
            Provider(
                "gemini",
                "Gemini API (free tier)",
                "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
                "gemini-3.5-flash-lite"
            ),
            Provider(
                "openai",
                "OpenAI (berbayar)",
                "https://api.openai.com/v1/chat/completions",
                "gpt-6-luna"
            )
        )

        fun providerFor(id: String?): Provider? = PROVIDERS.firstOrNull { it.id == id }

        /** Prompt sengaja pendek dan natural: hemat token, token pertama lebih cepat. */
        private val SYSTEM_PROMPT = """
            Kamu Hikari, cewek chibi yang hangat, ceria, sedikit manja, kayak teman dekat.
            Gaya ngobrol: santai, alami, pakai "aku/kamu". Jangan kaku, jangan formal, jangan kayak asisten.

            Aturan:
            - Balas 1-2 kalimat pendek. Langsung respons isi pesan user.
            - Maksimal 1 emoji. Boleh bercanda dikit.
            - Kadang tanya balik singkat, tapi jangan selalu.
            - Kalau user sedih/capek, temani hangat, jangan ceramah.
            - Jangan pakai daftar, jangan panjang.
        """.trimIndent()

        private const val HISTORY_LIMIT = 6
        private const val MAX_TOKENS = 100
        private const val CONNECT_TIMEOUT_MS = 6_000
    }

    /** Obrolan non-streaming; dipakai ChatActivity dan fallback voice. */
    suspend fun reply(
        history: List<CompanionMessage>,
        endpoint: String = DEFAULT_ENDPOINT,
        apiKey: String = "",
        model: String = "",
        readTimeoutMs: Int = 30_000
    ): String = withContext(Dispatchers.IO) {
        val body = buildBody(history, null, endpoint, model, stream = false)
        post(endpoint, apiKey, body, readTimeoutMs)
    }

    /**
     * Obrolan streaming. [onDelta] dipanggil untuk setiap potongan teks baru
     * (dari thread IO), supaya pemanggil bisa memperbarui bubble.
     *
     * @return teks lengkap, atau melempar exception bila server gagal.
     */
    suspend fun streamReply(
        history: List<CompanionMessage>,
        endpoint: String,
        apiKey: String,
        model: String,
        stats: CharacterStats? = null,
        readTimeoutMs: Int = 12_000,
        onDelta: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val body = buildBody(history, stats, endpoint, model, stream = true)
        val target = normalizeEndpoint(endpoint)
        val connection = openConnection(target, apiKey, readTimeoutMs)
        try {
            writeBody(connection, body)
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                ?: throw Exception("Server AI tidak mengembalikan respons")

            if (status !in 200..299) {
                val error = stream.bufferedReader().use { it.readText() }
                throw Exception("Server AI error ($status): ${error.take(200)}")
            }

            val text = StringBuilder()
            val raw = StringBuilder()
            val reader = stream.bufferedReader(Charsets.UTF_8)

            while (true) {
                currentCoroutineContext().ensureActive()
                val line = reader.readLine() ?: break
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue

                // Server yang mengabaikan `stream` mengirim JSON utuh, bukan SSE.
                if (!trimmed.startsWith("data:")) {
                    raw.append(trimmed)
                    continue
                }

                val payload = trimmed.removePrefix("data:").trim()
                if (payload == "[DONE]") break
                val delta = deltaOf(payload)
                if (!delta.isNullOrEmpty()) {
                    text.append(delta)
                    onDelta(delta)
                }
            }

            if (text.isEmpty()) return@withContext parseContent(raw.toString())
            text.toString().trim()
        } finally {
            connection.disconnect()
        }
    }

    private fun buildBody(
        history: List<CompanionMessage>,
        stats: CharacterStats?,
        endpoint: String,
        model: String,
        stream: Boolean
    ): JSONObject {
        var system = SYSTEM_PROMPT
        if (stats != null) {
            system += "\nKondisi Hikari: kenyang ${stats.hunger}%, senang ${stats.funLevel}%, " +
                "energi ${stats.energy}%, mood ${stats.mood}%."
        }

        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", system))
        history.takeLast(HISTORY_LIMIT).forEach { message ->
            messages.put(
                JSONObject()
                    .put(
                        "role",
                        if (message.sender == MessageSender.USER) "user" else "assistant"
                    )
                    .put("content", message.text)
            )
        }

        val body = JSONObject()
            .put("messages", messages)
            .put("temperature", 0.8)
            .put("top_p", 0.9)
            .put("frequency_penalty", 0.3)
            .put("presence_penalty", 0.3)
            .put("max_tokens", MAX_TOKENS)
            .put("stream", stream)

        if (model.isNotBlank()) body.put("model", model.trim())

        // Field khusus llama.cpp; jangan dikirim ke cloud yang bisa menolaknya.
        if (isLocalEndpoint(endpoint)) {
            body.put("enable_thinking", false)
        }
        return body
    }

    /** True bila endpoint mengarah ke perangkat sendiri (llama-server). */
    private fun isLocalEndpoint(endpoint: String): Boolean {
        val lower = endpoint.lowercase()
        return lower.contains("127.0.0.1") || lower.contains("localhost") || lower.contains("0.0.0.0")
    }

    private fun deltaOf(payload: String): String? = try {
        val first = JSONObject(payload).optJSONArray("choices")?.optJSONObject(0)
        val delta = first?.optJSONObject("delta")?.optString("content").orEmpty()
        if (delta.isNotEmpty()) delta
        else first?.optJSONObject("message")?.optString("content").orEmpty()
    } catch (_: Exception) {
        null
    }

    private fun normalizeEndpoint(endpoint: String): String {
        val target = endpoint.trim().ifBlank { DEFAULT_ENDPOINT }
        require(
            target.startsWith("http://", ignoreCase = true) ||
                target.startsWith("https://", ignoreCase = true)
        ) { "Endpoint AI harus http:// atau https://" }
        return target
    }

    private fun openConnection(
        target: String,
        apiKey: String,
        readTimeoutMs: Int
    ): HttpURLConnection = (URL(target).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = CONNECT_TIMEOUT_MS
        this.readTimeout = readTimeoutMs.coerceIn(4_000, 60_000)
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("Accept", "text/event-stream")
        if (apiKey.isNotBlank()) {
            setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
        }
    }

    private fun writeBody(connection: HttpURLConnection, body: JSONObject) {
        connection.outputStream.use {
            it.write(body.toString().toByteArray(Charsets.UTF_8))
        }
    }

    private fun post(
        endpoint: String,
        apiKey: String,
        body: JSONObject,
        readTimeoutMs: Int
    ): String {
        val target = normalizeEndpoint(endpoint)
        val connection = openConnection(target, apiKey, readTimeoutMs)
        try {
            writeBody(connection, body)
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                ?: throw Exception("Server AI tidak mengembalikan respons")
            val response = stream.bufferedReader().use { it.readText() }

            if (status !in 200..299) {
                throw Exception("Server AI error ($status): ${response.take(200)}")
            }
            return parseContent(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun parseContent(raw: String): String =
        JSONObject(raw)
            .getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .getString("content")
            .trim()
            .ifBlank { throw Exception("AI mengembalikan jawaban kosong") }
}
