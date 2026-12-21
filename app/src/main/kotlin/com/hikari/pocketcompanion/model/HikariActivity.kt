package com.hikari.pocketcompanion.model

/**
 * Daftar aktivitas yang bisa dilakukan Hikari.
 * Durasi dipakai oleh BehaviorScheduler/OverlayService untuk berpindah otomatis.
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
    JUMP("lompat", 1_200L),

    // Autonomous Daily Life System
    WAKE_UP("bangun tidur", 4_500L),
    SLEEPY("mengantuk", 5_000L),
    LOOK_AROUND("lihat sekeliling", 5_500L),
    SING("bern yanyi", 6_500L),
    DAYDREAM("melamun", 7_500L),
    WAIT("menunggu", 10_000L),
    GREET("menyapa", 3_500L),

    // Ikut nonton saat User membuka TikTok/YouTube (balik badan, jongkok menghadap layar).
    WATCH("nonton", 60L * 60 * 1000)
}
