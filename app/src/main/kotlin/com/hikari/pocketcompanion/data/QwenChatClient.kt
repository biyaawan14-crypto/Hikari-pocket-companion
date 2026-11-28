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

    suspend fun reply(history: List<CompanionMessage>): String =
        withContext(Dispatchers.IO) {

            val messages = JSONArray()

            messages.put(
                JSONObject()
                    .put("role", "system")
                    .put(
                        "content",
                        """
                        Namamu Hikari. Kamu adalah teman AI yang ramah,
                        hangat, ceria, dan sedikit manja.
                        Kamu berbicara dalam bahasa Indonesia yang santai.
                        Panggil pengguna dengan gaya akrab seperti teman.
                        Jawab dengan jelas dan jangan terlalu panjang
                        kecuali pengguna meminta penjelasan detail.
                        """.trimIndent()
                    )
            )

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
                .put("temperature", 0.7)
                .put("max_tokens", 512)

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
