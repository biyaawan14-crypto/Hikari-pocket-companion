package com.hikari.pocketcompanion.data

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

/** Cuaca dari Open-Meteo (gratis, tanpa API key). Yang dikirim hanya nama kota dari Pengaturan, bukan lokasi GPS. */
object WeatherClient {
    data class Weather(val kind: String, val label: String, val temp: Int, val city: String)

    const val REFRESH_MS = 30 * 60_000L

    @Volatile
    var current: Weather? = null
        private set
    private var place: Triple<String, String, Pair<Double, Double>>? = null // (yang dicari, nama, koordinat)
    private var lastTryAt = 0L
    private var lastCity = ""

    fun isDue(city: String, now: Long = System.currentTimeMillis()): Boolean {
        if (city.isBlank()) { current = null; return false }
        return city != lastCity || now - lastTryAt >= REFRESH_MS
    }

    /** Panggil di thread IO. null = gagal / kota tidak ditemukan. */
    fun refresh(city: String): Weather? {
        if (city != lastCity) current = null
        lastCity = city
        lastTryAt = System.currentTimeMillis()
        return try {
            val spot = place?.takeIf { it.first == city } ?: geocode(city)?.also { place = it } ?: return null
            val (lat, lon) = spot.third
            val c = JSONObject(get("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code,is_day&timezone=auto"))
                .getJSONObject("current")
            val temp = c.getDouble("temperature_2m")
            val kind = kindOf(c.getInt("weather_code"), temp, c.optInt("is_day") == 1)
            Weather(kind, LABEL.getValue(kind), Math.round(temp).toInt(), spot.second).also { current = it }
        } catch (_: Exception) {
            null
        }
    }

    private fun geocode(city: String): Triple<String, String, Pair<Double, Double>>? {
        val r = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=id&name=" + URLEncoder.encode(city, "UTF-8")))
            .optJSONArray("results")?.optJSONObject(0) ?: return null
        return Triple(city, r.getString("name"), r.getDouble("latitude") to r.getDouble("longitude"))
    }

    private fun kindOf(code: Int, temp: Double, day: Boolean): String = when {
        code >= 95 -> "storm"
        code in 51..67 || code in 80..82 -> "rain"
        code == 45 || code == 48 -> "fog"
        temp >= 33 && day -> "hot"
        code <= 1 -> if (day) "clear" else "night"
        else -> "cloudy"
    }

    private val LABEL = mapOf("storm" to "hujan petir", "rain" to "hujan", "fog" to "berkabut", "hot" to "panas terik",
        "clear" to "cerah", "night" to "cerah", "cloudy" to "berawan")

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8_000
            conn.readTimeout = 8_000
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
