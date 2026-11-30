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
}