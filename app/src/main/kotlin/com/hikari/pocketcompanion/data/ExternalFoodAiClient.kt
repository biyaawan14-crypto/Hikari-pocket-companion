package com.hikari.pocketcompanion.data

import com.hikari.pocketcompanion.model.FoodLabelConfidence
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Kirim JPEG ke AI eksternal HANYA jika pengguna sudah menyetujui pengiriman foto ini.
 * Tidak ada retry otomatis dan tidak ada upload diam-diam.
 */
class ExternalFoodAiClient(
    private val endpoint: String,
    private val apiKey: String = ""
) {
    suspend fun classify(jpeg: ByteArray): List<FoodLabelConfidence> = withContext(Dispatchers.IO) {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.useCaches = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("Content-Type", "image/jpeg")
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("X-Hikari-Food-AI", "1")
            if (apiKey.isNotBlank()) {
                connection.setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            }
            connection.setFixedLengthStreamingMode(jpeg.size)
            connection.outputStream.use { it.write(jpeg) }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.let { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
                    val buffer = StringBuilder()
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        if (buffer.length > MAX_RESPONSE_CHARS) break
                        buffer.append(line).append('\n')
                    }
                    buffer.toString()
                }
            }.orEmpty()

            if (code !in 200..299) {
                throw IllegalStateException("AI eksternal HTTP $code: ${body.take(120)}")
            }
            parse(body)
        } finally {
            connection.disconnect()
        }
    }

    fun isConfigured(): Boolean = endpoint.startsWith("http://", true) ||
        endpoint.startsWith("https://", true)

    private fun parse(body: String): List<FoodLabelConfidence> {
        if (body.isBlank()) return emptyList()
        val root = JSONObject(body)
        if (root.has("error") && !root.isNull("error")) {
            throw IllegalStateException(root.optString("error"))
        }

        val result = mutableListOf<FoodLabelConfidence>()
        val array = when {
            root.has("labels") -> root.optJSONArray("labels")
            root.has("predictions") -> root.optJSONArray("predictions")
            root.has("results") -> root.optJSONArray("results")
            else -> null
        }

        if (array != null) {
            readArray(array, result)
        } else if (root.has("label") || root.has("text") || root.has("name")) {
            val text = root.optString("label", root.optString("text", root.optString("name")))
            val confidence = confidenceOf(root)
            if (text.isNotBlank()) result.add(FoodLabelConfidence(text, confidence))
        } else {
            // Format ringkas: {"donut":0.91,"pizza":0.12}
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = root.opt(key)
                if (value is Number) {
                    result.add(FoodLabelConfidence(key, value.toFloat()))
                }
            }
        }
        return result
    }

    private fun readArray(array: JSONArray, out: MutableList<FoodLabelConfidence>) {
        for (i in 0 until array.length()) {
            when (val item = array.opt(i)) {
                is JSONObject -> {
                    val text = item.optString(
                        "label",
                        item.optString("text", item.optString("name", item.optString("className", "")))
                    )
                    if (text.isNotBlank()) {
                        out.add(FoodLabelConfidence(text, confidenceOf(item)))
                    }
                }
                is String -> out.add(FoodLabelConfidence(item, 0.8f))
                is Number -> out.add(FoodLabelConfidence("food", item.toFloat()))
            }
        }
    }

    private fun confidenceOf(item: JSONObject): Float {
        val raw = item.optDouble("confidence",
            item.optDouble("score", item.optDouble("probability", 0.8)))
        return raw.toFloat().coerceIn(0f, 1f)
    }

    private companion object {
        const val MAX_RESPONSE_CHARS = 65_536
    }
}
