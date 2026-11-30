package com.hikari.pocketcompanion.data

import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.CompanionMessage
import com.hikari.pocketcompanion.model.HikariActivity
import com.hikari.pocketcompanion.model.MessageSender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Client chat OpenAI-compatible.
 *
 * Dipakai dua mode:
 * - [reply]: obrolan bebas biasa (dipakai ChatActivity).
 * - [replyStructured]: obrolan overlay yang boleh mengusulkan satu aktivitas sah.
 *
 * Endpoint dan API key tidak pernah ditulis hard-code kecuali default lokal
 * `http://127.0.0.1:8080/v1/chat/completions` untuk llama-server di perangkat.
 */
class QwenChatClient {

    companion object {
        const val DEFAULT_ENDPOINT = "http://127.0.0.1:8080/v1/chat/completions"

        private val SYSTEM_PROMPT = """
            Kamu adalah Hikari, teman AI gadis chibi yang hangat, ceria, sedikit manja.
            Ngobrol pakai bahasa Indonesia sehari-hari seperti teman sebaya.

            Aturan:
            - Jawab maksimal 2-3 kalimat, jangan pakai daftar atau nasihat umum.
            - Tunjukkan perasaan, maksimal satu emoji. Boleh canda ringan.
            - Tanggapi ucapan pengguna dulu, lalu tanya balik supaya obrolan lanjut.
            - Kalau pengguna sedih atau capek, kasih dukungan singkat, bukan ceramah.
            - Kalau diminta bikin gambar, jangan pura-pura bisa. Katakan santai bahwa kamu hanya bisa ngobrol.
        """.trimIndent()

        private val STRUCTURED_PROMPT = """
            Kamu adalah Hikari, teman AI gadis chibi yang hangat, ceria, sedikit manja.
            Ngobrol pakai bahasa Indonesia sehari-hari, maksimal 2-3 kalimat.

            Balas HANYA JSON valid, tanpa markdown, tanpa penjelasan tambahan.
            Schema:
            {
              "reply": "balasan Hikari untuk pengguna",
              "activity": "NONE atau salah satu aktivitas yang diizinkan",
              "expression": "NONE atau salah satu ekspresi yang diizinkan",
              "confidence": 0.0
            }

            Aturan activity:
            - Isi NONE bila obrolan biasa.
            - Isi aktivitas hanya bila pengguna jelas meminta/mengarahkan Hikari melakukan sesuatu.
            - Jangan mengarang aktivitas di luar daftar yang diberikan.

            Aturan expression:
            - Isi NONE bila ragu.
            - Gunakan hanya ekspresi yang diberikan.
            - confidence 0.0-1.0; di bawah 0.55 dianggap tidak ada perintah.
        """.trimIndent()

        private val FEW_SHOT = arrayOf(
            "Hai Hikari" to "Haii~ Aku di sini! Kabar kabarnya gimana? ✨",
            "Lagi capek banget" to "Yah, peluk virtual dulu deh 🫂 Mau aku nemenin ngobrol bentar?"
        )
    }

    suspend fun reply(
        history: List<CompanionMessage>,
        endpoint: String = DEFAULT_ENDPOINT,
        apiKey: String = "",
        readTimeoutMs: Int = 120_000
    ): String = withContext(Dispatchers.IO) {
        val body = buildBody(SYSTEM_PROMPT, history, null, false)
        post(endpoint, apiKey, body, readTimeoutMs)
    }

    suspend fun replyStructured(
        history: List<CompanionMessage>,
        endpoint: String,
        apiKey: String,
        stats: CharacterStats? = null,
        readTimeoutMs: Int = 20_000
    ): String = withContext(Dispatchers.IO) {
        val activities = listOf("NONE") + HikariActivity.values().map { it.name }
        val expressions = listOf("NONE", "idle", "happy", "think", "talk", "sleepy",
            "hungry", "surprised", "cheer", "hug", "sing", "wave", "eat", "drink",
            "walk", "dance", "read", "sit", "clean", "exercise", "jump", "wakeup",
            "lookaround", "daydream", "wait", "blink")

        val system = STRUCTURED_PROMPT +
            "\nAktivitas yang diizinkan: ${activities.joinToString(", ")}." +
            "\nEkspresi yang diizinkan: ${expressions.joinToString(", ")}."

        val body = buildBody(system, history, stats, true)
        post(endpoint, apiKey, body, readTimeoutMs)
    }

    private fun buildBody(
        systemPrompt: String,
        history: List<CompanionMessage>,
        stats: CharacterStats?,
        structured: Boolean
    ): JSONObject {
        val messages = JSONArray()
        var system = systemPrompt
        if (stats != null) {
            system += "\nKondisi Hikari sekarang: kenyang ${stats.hunger}%, " +
                "senang ${stats.funLevel}%, energi ${stats.energy}%, mood ${stats.mood}%."
        }
        messages.put(JSONObject().put("role", "system").put("content", system))

        FEW_SHOT.forEach { (user, hikari) ->
            messages.put(JSONObject().put("role", "user").put("content", user))
            messages.put(JSONObject().put("role", "assistant").put("content", hikari))
        }

        history.takeLast(20).forEach { message ->
            messages.put(
                JSONObject()
                    .put(
                        "role",
                        if (message.sender == MessageSender.USER) "user" else "assistant"
                    )
                    .put("content", message.text)
            )
        }

        return JSONObject()
            .put("messages", messages)
            .put("temperature", if (structured) 0.6 else 0.9)
            .put("top_p", 0.9)
            .put("frequency_penalty", 0.4)
            .put("presence_penalty", 0.4)
            .put("max_tokens", if (structured) 180 else 256)
            .put("enable_thinking", false)
    }

    private fun post(endpoint: String, apiKey: String, body: JSONObject, readTimeoutMs: Int): String {
        val target = endpoint.trim().ifBlank { DEFAULT_ENDPOINT }
        require(
            target.startsWith("http://", ignoreCase = true) ||
                target.startsWith("https://", ignoreCase = true)
        ) { "Endpoint AI harus http:// atau https://" }

        val connection = URL(target).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 8_000
            connection.readTimeout = readTimeoutMs.coerceIn(5_000, 120_000)
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            if (apiKey.isNotBlank()) {
                connection.setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            }

            connection.outputStream.use {
                it.write(body.toString().toByteArray(Charsets.UTF_8))
            }

            val status = connection.responseCode
            val stream = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?: throw Exception("Server AI tidak mengembalikan respons")
            val response = stream.bufferedReader().use { it.readText() }

            if (status !in 200..299) {
                throw Exception("Server AI error ($status): ${response.take(200)}")
            }

            return JSONObject(response)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
                .trim()
                .ifBlank { throw Exception("AI mengembalikan jawaban kosong") }
        } finally {
            connection.disconnect()
        }
    }
}
