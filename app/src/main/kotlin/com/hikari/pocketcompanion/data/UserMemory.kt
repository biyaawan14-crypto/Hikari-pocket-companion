package com.hikari.pocketcompanion.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Hal yang Hikari ingat tentang pengguna (nama, hobi, cerita penting).
 *
 * Disimpan HANYA di perangkat (SharedPreferences). Yang ikut dikirim ke AI hanya
 * daftar singkat ini sebagai konteks obrolan. Data yang mirip rahasia (PIN, OTP,
 * password, nomor panjang) tidak pernah disimpan.
 */
object UserMemory {
    private const val PREFS = "hikari_user_memory"
    private const val KEY_FACTS = "facts"
    private const val KEY_NAME = "user_name"
    private const val MAX_FACTS = 30
    private const val MAX_FACT_CHARS = 140

    data class Fact(val id: Long, val text: String, val createdAt: Long)

    private val SECRET_HINT = Regex(
        "(password|kata sandi|sandi|\\bpin\\b|\\botp\\b|kode verifikasi|rekening|cvv|kartu kredit|nik\\b)",
        RegexOption.IGNORE_CASE
    )
    private val LONG_NUMBER = Regex("\\d[\\d\\s-]{5,}\\d")

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun looksSensitive(text: String): Boolean =
        SECRET_HINT.containsMatchIn(text) || LONG_NUMBER.containsMatchIn(text)

    fun all(context: Context): List<Fact> {
        val raw = prefs(context).getString(KEY_FACTS, "[]").orEmpty()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                Fact(o.optLong("id"), o.optString("text"), o.optLong("at"))
            }.filter { it.text.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** @return false bila ditolak (kosong / sensitif / sudah ada). */
    fun add(context: Context, text: String): Boolean {
        val clean = text.trim().trimEnd('.', '!', '~').take(MAX_FACT_CHARS)
        if (clean.length < 3 || looksSensitive(clean)) return false
        val facts = all(context).toMutableList()
        if (facts.any { it.text.equals(clean, ignoreCase = true) }) return false
        val now = System.currentTimeMillis()
        facts.add(Fact(now, clean, now))
        while (facts.size > MAX_FACTS) facts.removeAt(0)
        save(context, facts)
        return true
    }

    fun remove(context: Context, id: Long) {
        save(context, all(context).filterNot { it.id == id })
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_FACTS).remove(KEY_NAME).apply()
    }

    fun userName(context: Context): String = prefs(context).getString(KEY_NAME, "").orEmpty()

    fun setUserName(context: Context, name: String) {
        val clean = name.trim().split(Regex("\\s+")).take(3).joinToString(" ")
            .replaceFirstChar { it.uppercase() }.take(30)
        if (clean.isBlank() || looksSensitive(clean)) return
        prefs(context).edit().putString(KEY_NAME, clean).apply()
    }

    /** Blok konteks untuk prompt AI; kosong bila belum ada yang diingat. */
    fun promptBlock(context: Context): String {
        val name = userName(context)
        val facts = all(context).takeLast(15)
        if (name.isBlank() && facts.isEmpty()) return ""
        val sb = StringBuilder("Yang Hikari ingat tentang User:\n")
        if (name.isNotBlank()) sb.append("- Nama User: ").append(name).append('\n')
        facts.forEach { sb.append("- ").append(it.text).append('\n') }
        return sb.toString()
    }

    private fun save(context: Context, facts: List<Fact>) {
        val arr = JSONArray()
        facts.forEach {
            arr.put(JSONObject().put("id", it.id).put("text", it.text).put("at", it.createdAt))
        }
        prefs(context).edit().putString(KEY_FACTS, arr.toString()).apply()
    }
}

/**
 * Riwayat chat yang tersimpan HANYA di HP (obrolan ala SMS + halaman Riwayat), maks 2.000 pesan.
 * Pesan panjang disimpan utuh (mis. caption buatan Hikari) supaya bisa disalin.
 */
object ChatLog {
    private const val PREFS = "hikari_chat_log"
    private const val KEY = "messages"
    private const val MAX = 2000
    private const val MAX_CHARS = 20_000

    data class Entry(val fromUser: Boolean, val text: String, val at: Long)

    @Volatile private var cache: List<Entry>? = null

    fun all(context: Context): List<Entry> {
        cache?.let { return it }
        val loaded = load(context)
        cache = loaded
        return loaded
    }

    private fun load(context: Context): List<Entry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]").orEmpty()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                Entry(o.optBoolean("u"), o.optString("t"), o.optLong("a"))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun append(context: Context, fromUser: Boolean, text: String) {
        if (text.isBlank()) return
        val list = all(context).toMutableList()
        list.add(Entry(fromUser, text.take(MAX_CHARS), System.currentTimeMillis()))
        while (list.size > MAX) list.removeAt(0)
        cache = list
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("u", it.fromUser).put("t", it.text).put("a", it.at)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    fun clear(context: Context) {
        cache = emptyList()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}
