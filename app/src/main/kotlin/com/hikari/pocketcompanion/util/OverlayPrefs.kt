package com.hikari.pocketcompanion.util

import android.content.Context

object OverlayPrefs {
    private const val NAME = "overlay_prefs"
    private const val KEY_X = "overlay_x"
    private const val KEY_Y = "overlay_y"
    private const val KEY_LAST_MESSAGE = "last_message"

    fun savePosition(context: Context, x: Int, y: Int) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_X, x)
            .putInt(KEY_Y, y)
            .apply()
    }

    fun getX(context: Context, default: Int): Int =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getInt(KEY_X, default)

    fun getY(context: Context, default: Int): Int =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getInt(KEY_Y, default)

    fun saveLastMessage(context: Context, message: String) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_MESSAGE, message)
            .apply()
    }

    fun getLastMessage(context: Context): String =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_MESSAGE, "Halo! Aku Hikari~") ?: "Halo! Aku Hikari~"
}
