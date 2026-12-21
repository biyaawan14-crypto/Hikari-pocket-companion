package com.hikari.pocketcompanion.util

import android.content.Context
import com.hikari.pocketcompanion.model.FavoriteFood
import com.hikari.pocketcompanion.model.FoodCategory
import com.hikari.pocketcompanion.model.FoodEntry
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Riwayat makanan, koleksi favorit, dan pengaturan AI eksternal.
 * Memakai SharedPreferences + JSON agar tidak perlu database baru.
 */
class FoodRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "hikari_food_prefs", Context.MODE_PRIVATE
    )

    fun aiEndpoint(): String = prefs.getString(KEY_ENDPOINT, "").orEmpty()
    fun aiApiKey(): String = prefs.getString(KEY_API_KEY, "").orEmpty()

    fun saveAiSettings(endpoint: String, apiKey: String) {
        prefs.edit()
            .putString(KEY_ENDPOINT, endpoint.trim())
            .putString(KEY_API_KEY, apiKey.trim())
            .apply()
    }

    fun history(limit: Int = 30): List<FoodEntry> {
        val array = safeArray(prefs.getString(KEY_HISTORY, "").orEmpty())
        val out = mutableListOf<FoodEntry>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            out.add(
                FoodEntry(
                    label = obj.optString("label", "Makanan"),
                    category = categoryOf(obj.optString("category")),
                    confidence = obj.optDouble("confidence", 0.0).toFloat(),
                    timestampMs = obj.optLong("timestampMs", 0L),
                    source = obj.optString("source", "local")
                )
            )
        }
        return out.takeLast(limit)
    }

    fun favorites(): List<FavoriteFood> {
        val array = safeArray(prefs.getString(KEY_FAVORITES, "").orEmpty())
        val out = mutableListOf<FavoriteFood>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val label = obj.optString("label", "")
            if (label.isBlank()) continue
            out.add(
                FavoriteFood(
                    label = label,
                    category = categoryOf(obj.optString("category")),
                    count = obj.optInt("count", 0)
                )
            )
        }
        return out.sortedByDescending { it.count }
    }

    fun isFavorite(label: String): Boolean {
        val key = normalize(label)
        return favorites().any { normalize(it.label) == key && it.count >= FAVORITE_THRESHOLD }
    }

    /** Simpan riwayat dan naikkan counter. Return: apakah makanan ini sekarang favorit. */
    fun recordFeeding(entry: FoodEntry): Boolean {
        addHistory(entry)
        val count = incrementFavorite(entry.label, entry.category)
        return count >= FAVORITE_THRESHOLD
    }

    fun toggleFavorite(label: String, category: FoodCategory): Boolean {
        val key = normalize(label)
        val current = favorites().toMutableList()
        val existing = current.firstOrNull { normalize(it.label) == key }
        val nowFavorite: Boolean
        if (existing != null) {
            current.remove(existing)
            nowFavorite = false
        } else {
            current.add(FavoriteFood(label.trim(), category, FAVORITE_THRESHOLD))
            nowFavorite = true
        }
        saveFavorites(current)
        return nowFavorite
    }

    private fun addHistory(entry: FoodEntry) {
        val array = safeArray(prefs.getString(KEY_HISTORY, "").orEmpty())
        array.put(
            JSONObject()
                .put("label", entry.label)
                .put("category", entry.category.name)
                .put("confidence", entry.confidence.toDouble())
                .put("timestampMs", entry.timestampMs)
                .put("source", entry.source)
        )
        val trimmed = JSONArray()
        val start = (array.length() - MAX_HISTORY).coerceAtLeast(0)
        for (i in start until array.length()) trimmed.put(array.opt(i))
        prefs.edit().putString(KEY_HISTORY, trimmed.toString()).apply()
    }

    private fun incrementFavorite(label: String, category: FoodCategory): Int {
        val key = normalize(label)
        val current = favorites().toMutableList()
        val existing = current.firstOrNull { normalize(it.label) == key }
        val count: Int
        if (existing == null) {
            count = 1
            current.add(FavoriteFood(label.trim(), category, count))
        } else {
            count = existing.count + 1
            current.remove(existing)
            current.add(existing.copy(count = count))
        }
        saveFavorites(current)
        return count
    }

    private fun saveFavorites(items: List<FavoriteFood>) {
        val array = JSONArray()
        items.take(MAX_FAVORITES).forEach {
            array.put(
                JSONObject()
                    .put("label", it.label)
                    .put("category", it.category.name)
                    .put("count", it.count)
            )
        }
        prefs.edit().putString(KEY_FAVORITES, array.toString()).apply()
    }

    private fun safeArray(value: String): JSONArray = try {
        if (value.isBlank()) JSONArray() else JSONArray(value)
    } catch (_: Exception) {
        JSONArray()
    }

    private fun categoryOf(name: String): FoodCategory = try {
        FoodCategory.valueOf(name)
    } catch (_: Exception) {
        FoodCategory.OTHER
    }

    private fun normalize(value: String): String =
        value.trim().lowercase(Locale.US)

    private companion object {
        const val KEY_HISTORY = "food_history"
        const val KEY_FAVORITES = "food_favorites"
        const val KEY_ENDPOINT = "food_ai_endpoint"
        const val KEY_API_KEY = "food_ai_key"
        const val MAX_HISTORY = 40
        const val MAX_FAVORITES = 20
        const val FAVORITE_THRESHOLD = 2
    }
}
