package com.hikari.pocketcompanion.model

/**
 * Daftar aktivitas yang bisa dilakukan Hikari.
 * Durasi dipakai oleh ActivityBrain/OverlayService untuk berpindah otomatis.
 */
enum class HikariActivity(val label: String, val durationMs: Long) {
    IDLE("diam", 6_000L),
    WALK("jalan", 12_000L),
    EAT("makan", 5_000L),
    DRINK("minum", 3_500L),
    SLEEP("tidur", 15_000L),
    PLAY("main", 8_000L),
    DANCE("tari", 7_000L),
    READ("baca", 10_000L),
    SIT("duduk", 7_000L),
    WAVE("sapa", 3_500L),
    CLEAN("bersih", 9_000L),
    EXERCISE("olahraga", 8_000L),
    THINK("pikir", 7_000L),
    TALK("ngobrol", 6_000L),
    JUMP("lompat", 1_200L)
}
