package com.hikari.pocketcompanion.data

import com.hikari.pocketcompanion.model.CompanionMessage
import com.hikari.pocketcompanion.model.MessageSender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class QwenChatClient {

    companion object {
        private const val SYSTEM_PROMPT = """
            Kamu adalah Hikari, teman AI gadis chibi yang hangat, ceria, sedikit manja.
            Ngobrol pakai bahasa Indonesia sehari-hari seperti teman sebaya.

            Aturan:
            - Jawab maksimal 2-3 kalimat, jangan pakai daftar atau nasihat umum.
            - Tunjukkan perasaan, maksimal satu emoji. Boleh canda ringan.
            - Tanggapi ucapan pengguna dulu, lalu tanya balik supaya obrolan lanjut.
            - Kalau pengguna sedih atau capek, kasih dukungan singkat, bukan ceramah.
            - Kalau diminta bikin gambar, jangan pura-pura bisa. Katakan santai bahwa kamu hanya bisa ngobrol.
        """.trimIndent()

        private val FEW_SHOT = arrayOf(
            "Hai Hikari" to "Haii~ Aku di sini! Kabar kabarnya gimana? ✨",
            "Lagi capek banget" to "Yah, peluk virtual dulu deh 🫂 Mau aku nemenin ngobrol bentar?"
        )
    }

    suspend fun reply(history: List<CompanionMessage>): String =
        withContext(Dispatchers.IO) {

            val messages = JSONArray()

            messages.put(
                JSONObject()
                    .put("role", "system")
                    .put("content", SYSTEM_PROMPT)
            )

            FEW_SHOT.forEach { (user, hikari) ->
                messages.put(JSONObject().put("role", "user").put("content", user))
                messages.put(JSONObject().put("role", "assistant").put("content", hikari))
            }

            history.takeLast(20).forEach { message ->
                messages.put(
                    JSONObject()
                        .put(
                            "role",
                            if (message.sender == MessageSender.USER)
                                "user" else "assistant"
                        )
                        .put("content", message.text)
                )
            }

            val requestBody = JSONObject()
                .put("messages", messages)
                .put("temperature", 0.9)
                .put("top_p", 0.9)
                .put("frequency_penalty", 0.4)
                .put("presence_penalty", 0.4)
                .put("max_tokens", 256)
                .put("enable_thinking", false)

            val connection = URL(
                "http://127.0.0.1:8080/v1/chat/completions"
            ).openConnection() as HttpURLConnection

            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 10000
                connection.readTimeout = 120000
                connection.doOutput = true
                connection.setRequestProperty(
                    "Content-Type", "application/json"
                )

                connection.outputStream.use {
                    it.write(requestBody.toString().toByteArray(Charsets.UTF_8))
                }

                val status = connection.responseCode
                val responseStream =
                    if (status in 200..299) connection.inputStream
                    else connection.errorStream

                val response = responseStream.bufferedReader().use {
                    it.readText()
                }

                if (status !in 200..299) {
                    throw Exception("Server Qwen error ($status): $response")
                }

                JSONObject(response)
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                    .trim()
            } finally {
                connection.disconnect()
            }
        }
}
