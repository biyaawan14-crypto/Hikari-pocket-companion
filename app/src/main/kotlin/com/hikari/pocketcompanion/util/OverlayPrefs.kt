package com.hikari.pocketcompanion.util

import android.content.Context
import com.hikari.pocketcompanion.model.CharacterStats

object OverlayPrefs {
    private const val NAME = "overlay_prefs"
    private const val KEY_X = "overlay_x"
    private const val KEY_Y = "overlay_y"
    private const val KEY_LAST_MESSAGE = "last_message"
    private const val KEY_MINIMIZED = "minimized"
    private const val KEY_HUNGER = "stat_hunger"
    private const val KEY_FUN = "stat_fun"
    private const val KEY_ENERGY = "stat_energy"
    private const val KEY_MOOD = "stat_mood"
    private const val KEY_AFFECTION = "stat_affection"
    private const val KEY_LAST_DECAY = "last_decay"
    private const val KEY_LAST_INTERACTION = "last_interaction"
    private const val KEY_CHARACTER_SCALE = "character_scale"
    private const val KEY_DEBUG_VISIBLE = "debug_visible"
    private const val KEY_LAST_WAKE_DAY = "last_wake_day"

    // Voice Companion System
    private const val KEY_VOICE_ENABLED = "voice_enabled"
    private const val KEY_VOICE_VOLUME = "voice_volume"
    private const val KEY_VOICE_RATE = "voice_rate"
    private const val KEY_VOICE_PITCH = "voice_pitch"
    private const val KEY_TTS_VOICE_NAME = "tts_voice_name"

    // Hybrid AI Brain
    private const val KEY_EXTERNAL_AI_ENABLED = "external_ai_enabled"
    private const val KEY_AI_ENDPOINT = "chat_ai_endpoint"
    private const val KEY_AI_API_KEY = "chat_ai_api_key"
    private const val KEY_AI_MODEL = "chat_ai_model"
    private const val KEY_AI_PROVIDER = "chat_ai_provider"

    // Screen Awareness System
    private const val KEY_SCREEN_AWARENESS_ENABLED = "screen_awareness_enabled"
    private const val KEY_SCREEN_VISUAL_ENABLED = "screen_visual_enabled"
    private const val KEY_SCREEN_CAPTURE_ACTIVE = "screen_capture_active"
    private const val KEY_SCREEN_CAPTURE_PAUSED = "screen_capture_paused"
    private const val KEY_ALLOWED_APPS = "screen_allowed_apps"

    private fun prefs(context: Context) =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun savePosition(context: Context, x: Int, y: Int) {
        prefs(context).edit().putInt(KEY_X, x).putInt(KEY_Y, y).apply()
    }

    fun getX(context: Context, default: Int): Int = prefs(context).getInt(KEY_X, default)
    fun getY(context: Context, default: Int): Int = prefs(context).getInt(KEY_Y, default)

    fun saveLastMessage(context: Context, message: String) {
        prefs(context).edit().putString(KEY_LAST_MESSAGE, message).apply()
    }

    fun getLastMessage(context: Context): String =
        prefs(context).getString(KEY_LAST_MESSAGE, "Halo! Aku Hikari~") ?: "Halo! Aku Hikari~"

    fun setMinimized(context: Context, minimized: Boolean) {
        prefs(context).edit().putBoolean(KEY_MINIMIZED, minimized).apply()
    }

    fun isMinimized(context: Context): Boolean = prefs(context).getBoolean(KEY_MINIMIZED, false)

    fun saveStats(context: Context, stats: CharacterStats) {
        prefs(context).edit()
            .putInt(KEY_HUNGER, stats.hunger)
            .putInt(KEY_FUN, stats.funLevel)
            .putInt(KEY_ENERGY, stats.energy)
            .putInt(KEY_MOOD, stats.mood)
            .putInt(KEY_AFFECTION, stats.affection)
            .apply()
        // Widget layar utama ikut diperbarui (tidak melakukan apa-apa bila tidak dipasang).
        com.hikari.pocketcompanion.ui.HikariWidgetProvider.refresh(context)
    }

    fun getStats(context: Context): CharacterStats = CharacterStats(
        hunger = prefs(context).getInt(KEY_HUNGER, 70),
        funLevel = prefs(context).getInt(KEY_FUN, 70),
        energy = prefs(context).getInt(KEY_ENERGY, 70),
        mood = prefs(context).getInt(KEY_MOOD, 70),
        affection = prefs(context).getInt(KEY_AFFECTION, 50)
    )

    fun saveLastDecay(context: Context, timeMs: Long) {
        prefs(context).edit().putLong(KEY_LAST_DECAY, timeMs).apply()
    }

    fun getLastDecay(context: Context): Long = prefs(context).getLong(KEY_LAST_DECAY, 0L)

    fun saveLastInteraction(context: Context, timeMs: Long) {
        prefs(context).edit().putLong(KEY_LAST_INTERACTION, timeMs).apply()
    }

    fun getLastInteraction(context: Context): Long = prefs(context).getLong(KEY_LAST_INTERACTION, 0L)

    fun setCharacterScale(context: Context, scale: Float) {
        prefs(context).edit().putFloat(KEY_CHARACTER_SCALE, scale.coerceIn(0.6f, 2.0f)).apply()
    }

    fun getCharacterScale(context: Context): Float =
        prefs(context).getFloat(KEY_CHARACTER_SCALE, 1.0f).coerceIn(0.6f, 2.0f)

    fun setDebugVisible(context: Context, visible: Boolean) {
        prefs(context).edit().putBoolean(KEY_DEBUG_VISIBLE, visible).apply()
    }

    fun isDebugVisible(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DEBUG_VISIBLE, false)

    /** Hari dalam tahun terakhir kali Hikari "bangun tidur", supaya tidak berulang. */
    fun getLastWakeDay(context: Context): Int = prefs(context).getInt(KEY_LAST_WAKE_DAY, -1)

    fun setLastWakeDay(context: Context, dayOfYear: Int) {
        prefs(context).edit().putInt(KEY_LAST_WAKE_DAY, dayOfYear).apply()
    }

    // ---- Voice Companion ----

    fun isVoiceEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VOICE_ENABLED, true)

    fun setVoiceEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_VOICE_ENABLED, enabled).apply()
    }

    fun getVoiceVolume(context: Context): Float =
        prefs(context).getFloat(KEY_VOICE_VOLUME, 0.9f).coerceIn(0f, 1f)

    fun setVoiceVolume(context: Context, volume: Float) {
        prefs(context).edit().putFloat(KEY_VOICE_VOLUME, volume.coerceIn(0f, 1f)).apply()
    }

    fun getVoiceRate(context: Context): Float =
        prefs(context).getFloat(KEY_VOICE_RATE, 1.0f).coerceIn(0.5f, 1.5f)

    fun setVoiceRate(context: Context, rate: Float) {
        prefs(context).edit().putFloat(KEY_VOICE_RATE, rate.coerceIn(0.5f, 1.5f)).apply()
    }

    /** Pitch dasar sedikit di atas normal supaya terdengar lebih ceria/anime. */
    fun getVoicePitch(context: Context): Float =
        prefs(context).getFloat(KEY_VOICE_PITCH, 1.08f).coerceIn(0.7f, 1.4f)

    fun setVoicePitch(context: Context, pitch: Float) {
        prefs(context).edit().putFloat(KEY_VOICE_PITCH, pitch.coerceIn(0.7f, 1.4f)).apply()
    }

    fun getTtsVoiceName(context: Context): String =
        prefs(context).getString(KEY_TTS_VOICE_NAME, "").orEmpty()

    fun setTtsVoiceName(context: Context, name: String) {
        prefs(context).edit().putString(KEY_TTS_VOICE_NAME, name).apply()
    }

    // ---- Hybrid AI Brain ----

    /**
     * Default aktif untuk server LLM lokal di perangkat (llama-server Termux).
     * Perintah lokal tetap jalan; hanya obrolan bebas yang dikirim ke endpoint.
     * Provider cloud (Groq/Gemini/OpenAI) meminta persetujuan ulang lewat sakelar.
     */
    fun isExternalAiEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_EXTERNAL_AI_ENABLED, true)

    fun setExternalAiEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_EXTERNAL_AI_ENABLED, enabled).apply()
    }

    fun getAiEndpoint(context: Context): String =
        prefs(context)
            .getString(KEY_AI_ENDPOINT, "http://127.0.0.1:8080/v1/chat/completions")
            .orEmpty()
            .trim()

    fun setAiEndpoint(context: Context, endpoint: String) {
        prefs(context).edit().putString(KEY_AI_ENDPOINT, endpoint.trim()).apply()
    }

    // ---- Bar chat dari mana saja & ngobrol terus ----
    private const val KEY_EDGE_BUTTON = "edge_button_enabled"
    private const val KEY_CHAT_THREAD = "chat_thread_visible"

    /** Deretan obrolan ala SMS di atas bar chat: tampil (default) / disembunyikan. */
    fun isChatThreadVisible(context: Context): Boolean = prefs(context).getBoolean(KEY_CHAT_THREAD, true)

    fun setChatThreadVisible(context: Context, visible: Boolean) {
        prefs(context).edit().putBoolean(KEY_CHAT_THREAD, visible).apply()
    }
    private const val KEY_EDGE_Y = "edge_button_y"
    private const val KEY_BARGE_IN = "barge_in_enabled"

    fun isEdgeButtonEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_EDGE_BUTTON, true)
    fun setEdgeButtonEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_EDGE_BUTTON, enabled).apply()
    }
    fun getEdgeY(context: Context, default: Int): Int = prefs(context).getInt(KEY_EDGE_Y, default)
    fun setEdgeY(context: Context, y: Int) {
        prefs(context).edit().putInt(KEY_EDGE_Y, y).apply()
    }
    fun isBargeInEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_BARGE_IN, true)
    fun setBargeInEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BARGE_IN, enabled).apply()
    }

    /** Hapus sisa endpoint/API key versi lama: otak AI sekarang di Termux. */
    fun clearLegacyAiSecrets(context: Context) {
        prefs(context).edit().remove(KEY_AI_API_KEY).remove(KEY_AI_ENDPOINT).apply()
    }

    fun getAiApiKey(context: Context): String =
        prefs(context).getString(KEY_AI_API_KEY, "").orEmpty().trim()

    fun setAiApiKey(context: Context, apiKey: String) {
        prefs(context).edit().putString(KEY_AI_API_KEY, apiKey.trim()).apply()
    }

    /** Model OpenAI-compatible. Kosong = pakai default server (llama-server lokal). */
    fun getAiModel(context: Context): String =
        prefs(context).getString(KEY_AI_MODEL, "").orEmpty().trim()

    fun setAiModel(context: Context, model: String) {
        prefs(context).edit().putString(KEY_AI_MODEL, model.trim()).apply()
    }

    /** Preset provider: local / groq / gemini / openai / custom. */
    fun getAiProvider(context: Context): String =
        prefs(context).getString(KEY_AI_PROVIDER, "local").orEmpty().ifBlank { "local" }

    fun setAiProvider(context: Context, providerId: String) {
        prefs(context).edit().putString(KEY_AI_PROVIDER, providerId.trim()).apply()
    }

    // ---- Screen Awareness System ----

    fun isScreenAwarenessEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SCREEN_AWARENESS_ENABLED, false)

    fun setScreenAwarenessEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SCREEN_AWARENESS_ENABLED, enabled).apply()
    }

    fun isScreenVisualEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SCREEN_VISUAL_ENABLED, false)

    fun setScreenVisualEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SCREEN_VISUAL_ENABLED, enabled).apply()
    }

    fun isScreenCaptureActive(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SCREEN_CAPTURE_ACTIVE, false)

    fun setScreenCaptureActive(context: Context, active: Boolean) {
        prefs(context).edit().putBoolean(KEY_SCREEN_CAPTURE_ACTIVE, active).apply()
    }

    fun isScreenCapturePaused(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SCREEN_CAPTURE_PAUSED, false)

    fun setScreenCapturePaused(context: Context, paused: Boolean) {
        prefs(context).edit().putBoolean(KEY_SCREEN_CAPTURE_PAUSED, paused).apply()
    }

    /** Daftar packageName yang boleh dikomentari saat dibuka. */
    fun getAllowedApps(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_ALLOWED_APPS, emptySet())
            .orEmpty()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toSet()

    fun setAllowedApps(context: Context, packages: Collection<String>) {
        val cleaned = packages.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        prefs(context).edit().putStringSet(KEY_ALLOWED_APPS, cleaned).apply()
    }

    fun addAllowedApp(context: Context, packageName: String) {
        val trimmed = packageName.trim()
        if (trimmed.isBlank()) return
        setAllowedApps(context, getAllowedApps(context) + trimmed)
    }

    // ---- Suara Edge TTS (Gadis) ----
    const val ENGINE_EDGE = "edge"
    const val ENGINE_ANDROID = "android"
    private const val KEY_VOICE_ENGINE = "voice_engine"
    private const val KEY_VOICE_PRESET = "voice_preset"
    private const val KEY_VOICE_PITCH_OFFSET = "voice_pitch_offset_hz"

    fun getVoiceEngine(context: Context): String =
        prefs(context).getString(KEY_VOICE_ENGINE, ENGINE_EDGE).orEmpty().ifBlank { ENGINE_EDGE }

    fun setVoiceEngine(context: Context, engine: String) {
        prefs(context).edit().putString(KEY_VOICE_ENGINE, engine).apply()
    }

    fun getVoicePreset(context: Context): String =
        prefs(context).getString(KEY_VOICE_PRESET, "imut").orEmpty().ifBlank { "imut" }

    fun setVoicePreset(context: Context, preset: String) {
        prefs(context).edit().putString(KEY_VOICE_PRESET, preset).apply()
    }

    /** Nada tambahan di atas preset, -20..+20 Hz. */
    fun getVoicePitchOffset(context: Context): Int =
        prefs(context).getInt(KEY_VOICE_PITCH_OFFSET, 0).coerceIn(-20, 20)

    fun setVoicePitchOffset(context: Context, hz: Int) {
        prefs(context).edit().putInt(KEY_VOICE_PITCH_OFFSET, hz.coerceIn(-20, 20)).apply()
    }

    // ---- Mode respons ----
    const val MODE_FAST = "fast"
    const val MODE_HYBRID = "hybrid"
    const val MODE_AI = "ai"
    private const val KEY_RESPONSE_MODE = "response_mode"

    fun getResponseMode(context: Context): String =
        prefs(context).getString(KEY_RESPONSE_MODE, MODE_HYBRID).orEmpty().ifBlank { MODE_HYBRID }

    fun setResponseMode(context: Context, mode: String) {
        prefs(context).edit().putString(KEY_RESPONSE_MODE, mode).apply()
    }

    // ---- Sapaan otomatis harian ----
    private const val KEY_GREETINGS_ENABLED = "greetings_enabled"

    fun isGreetingsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_GREETINGS_ENABLED, true)

    fun setGreetingsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_GREETINGS_ENABLED, enabled).apply()
    }

    /** Hari (dayOfYear*10000+tahun) terakhir sapaan [slot] diucapkan. */
    fun getGreetingDay(context: Context, slot: String): Int =
        prefs(context).getInt("greet_day_$slot", -1)

    fun setGreetingDay(context: Context, slot: String, day: Int) {
        prefs(context).edit().putInt("greet_day_$slot", day).apply()
    }

    // ---- Cuaca, usil, joget, istirahat ----
    const val PRANK_OFF = "off"
    const val PRANK_RARE = "jarang"
    const val PRANK_OFTEN = "sering"

    /** Kota untuk cuaca. Kosong = cuaca mati. */
    fun getWeatherCity(context: Context): String = prefs(context).getString("weather_city", "").orEmpty().trim()
    fun setWeatherCity(context: Context, city: String) {
        prefs(context).edit().putString("weather_city", city.trim().take(60)).apply()
    }
    fun wasWeatherAsked(context: Context): Boolean = prefs(context).getBoolean("weather_asked", false)
    fun setWeatherAsked(context: Context) = prefs(context).edit().putBoolean("weather_asked", true).apply()

    fun getPrankMode(context: Context): String =
        prefs(context).getString("prank_mode", PRANK_RARE).orEmpty().ifBlank { PRANK_RARE }
    fun setPrankMode(context: Context, mode: String) = prefs(context).edit().putString("prank_mode", mode).apply()

    /** Joget saat HP memutar suara media. Default mati: Android tidak membedakan musik dan video. */
    fun isMusicDanceEnabled(context: Context): Boolean = prefs(context).getBoolean("music_dance", false)
    fun setMusicDanceEnabled(context: Context, on: Boolean) = prefs(context).edit().putBoolean("music_dance", on).apply()

    fun isBreakReminderEnabled(context: Context): Boolean = prefs(context).getBoolean("break_reminder", true)
    fun setBreakReminderEnabled(context: Context, on: Boolean) = prefs(context).edit().putBoolean("break_reminder", on).apply()

    // ---- Lemari: baju & aksesori ----
    private const val KEY_OUTFIT = "outfit_id"
    private const val KEY_ACCESSORY = "accessory_id"

    fun getOutfit(context: Context): String =
        prefs(context).getString(KEY_OUTFIT, "asli").orEmpty().ifBlank { "asli" }

    fun setOutfit(context: Context, id: String) {
        prefs(context).edit().putString(KEY_OUTFIT, id).apply()
    }

    fun getAccessory(context: Context): String =
        prefs(context).getString(KEY_ACCESSORY, "none").orEmpty().ifBlank { "none" }

    fun setAccessory(context: Context, id: String) {
        prefs(context).edit().putString(KEY_ACCESSORY, id).apply()
    }

    // ---- Bagikan Layar Live ----
    const val LIVE_MODE_ASK = "ask"
    const val LIVE_MODE_COMPANION = "companion"
    private const val KEY_LIVE_CONSENT = "live_consent_v1"
    private const val KEY_LIVE_MODE = "live_mode"
    private const val KEY_LIVE_GAP_S = "live_comment_gap_s"
    private const val KEY_LIVE_BLOCKED = "live_blocked_apps"
    private const val KEY_LIVE_USAGE_DAY = "live_usage_day"
    private const val KEY_LIVE_USAGE_COUNT = "live_usage_count"

    fun hasLiveConsent(context: Context): Boolean = prefs(context).getBoolean(KEY_LIVE_CONSENT, false)

    fun setLiveConsent(context: Context, ok: Boolean) {
        prefs(context).edit().putBoolean(KEY_LIVE_CONSENT, ok).apply()
    }

    fun getLiveMode(context: Context): String =
        prefs(context).getString(KEY_LIVE_MODE, LIVE_MODE_ASK).orEmpty().ifBlank { LIVE_MODE_ASK }

    fun setLiveMode(context: Context, mode: String) {
        prefs(context).edit().putString(KEY_LIVE_MODE, mode).apply()
    }

    /** Jeda minimal antar komentar otomatis (detik), 30..300. */
    fun getLiveCommentGapSeconds(context: Context): Int =
        prefs(context).getInt(KEY_LIVE_GAP_S, 60).coerceIn(30, 300)

    fun setLiveCommentGapSeconds(context: Context, seconds: Int) {
        prefs(context).edit().putInt(KEY_LIVE_GAP_S, seconds.coerceIn(30, 300)).apply()
    }

    /** Aplikasi tambahan (packageName) yang tidak boleh dilihat saat Live. */
    fun getLiveBlockedApps(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_LIVE_BLOCKED, emptySet()).orEmpty()
            .map { it.trim() }.filter { it.isNotBlank() }.toSet()

    fun setLiveBlockedApps(context: Context, packages: Collection<String>) {
        prefs(context).edit()
            .putStringSet(KEY_LIVE_BLOCKED, packages.map { it.trim() }.filter { it.isNotBlank() }.toSet())
            .apply()
    }

    /** Jumlah gambar layar yang dikirim ke AI hari ini. */
    fun getLiveUsageToday(context: Context): Int {
        val today = todayKey()
        return if (prefs(context).getInt(KEY_LIVE_USAGE_DAY, -1) == today) {
            prefs(context).getInt(KEY_LIVE_USAGE_COUNT, 0)
        } else 0
    }

    fun incrementLiveUsage(context: Context) {
        val today = todayKey()
        val count = getLiveUsageToday(context) + 1
        prefs(context).edit()
            .putInt(KEY_LIVE_USAGE_DAY, today)
            .putInt(KEY_LIVE_USAGE_COUNT, count)
            .apply()
    }

    fun todayKey(): Int {
        val cal = java.util.Calendar.getInstance()
        return cal.get(java.util.Calendar.YEAR) * 1000 + cal.get(java.util.Calendar.DAY_OF_YEAR)
    }
}
