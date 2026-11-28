package com.hikari.pocketcompanion.data

import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.HikariActivity
import kotlin.random.Random

/**
 * "Otak" aktivitas harian Hikari.
 *
 * Memilih aktivitas berikutnya berdasarkan kebutuhan (lapar/capek/bosan),
 * jam hari, dan sedikit keacakan supaya tidak terasa seperti loop robot.
 * Kelas ini sengaja tidak tahu apa pun soal UI/3D, jadi bisa dipakai ulang
 * kalau nanti karakter dirender sebagai model 3D.
 */
class ActivityBrain(private val random: Random = Random.Default) {

    fun choose(stats: CharacterStats, last: HikariActivity, hour: Int): HikariActivity {
        val urgent = mutableListOf<HikariActivity>()
        if (stats.energy < 22) urgent += HikariActivity.SLEEP
        if (stats.hunger < 25) urgent += HikariActivity.EAT
        if (stats.funLevel < 25) urgent += HikariActivity.PLAY
        if (urgent.isNotEmpty()) return urgent.random(random)

        val pool = mutableListOf<HikariActivity>()
        pool += HikariActivity.WALK
        pool += HikariActivity.WALK
        pool += listOf(
            HikariActivity.READ,
            HikariActivity.SIT,
            HikariActivity.WAVE,
            HikariActivity.CLEAN,
            HikariActivity.EXERCISE,
            HikariActivity.THINK,
            HikariActivity.DANCE,
            HikariActivity.DRINK,
            HikariActivity.JUMP
        ).filter { it != last }

        if (hour in 22..23 || hour in 0..5) {
            pool += HikariActivity.SLEEP
            pool += HikariActivity.SLEEP
        }
        if (hour in 6..8 || hour in 12..13 || hour in 18..19) {
            pool += HikariActivity.EAT
        }
        if (stats.affection > 65) pool += HikariActivity.WAVE

        return pool.random(random)
    }

    fun effects(activity: HikariActivity, stats: CharacterStats): CharacterStats = when (activity) {
        HikariActivity.IDLE -> stats.copy(funLevel = stats.funLevel + 1)
        HikariActivity.WALK -> stats.copy(funLevel = stats.funLevel + 5, energy = stats.energy - 3)
        HikariActivity.EAT -> stats.copy(
            hunger = stats.hunger + 25, mood = stats.mood + 5, affection = stats.affection + 2
        )
        HikariActivity.DRINK -> stats.copy(
            hunger = stats.hunger + 6, energy = stats.energy + 8, mood = stats.mood + 3
        )
        HikariActivity.SLEEP -> stats.copy(
            energy = stats.energy + 25, mood = stats.mood + 3, hunger = stats.hunger - 3
        )
        HikariActivity.PLAY -> stats.copy(
            funLevel = stats.funLevel + 20, energy = stats.energy - 5,
            mood = stats.mood + 8, affection = stats.affection + 3
        )
        HikariActivity.DANCE -> stats.copy(
            funLevel = stats.funLevel + 18, energy = stats.energy - 8, mood = stats.mood + 10
        )
        HikariActivity.READ -> stats.copy(
            funLevel = stats.funLevel + 10, energy = stats.energy - 2, mood = stats.mood + 4
        )
        HikariActivity.SIT -> stats.copy(energy = stats.energy + 8, funLevel = stats.funLevel + 2)
        HikariActivity.WAVE -> stats.copy(affection = stats.affection + 4, mood = stats.mood + 5)
        HikariActivity.CLEAN -> stats.copy(
            funLevel = stats.funLevel + 6, energy = stats.energy - 6, mood = stats.mood + 4
        )
        HikariActivity.EXERCISE -> stats.copy(
            funLevel = stats.funLevel + 12, energy = stats.energy - 10, mood = stats.mood + 6
        )
        HikariActivity.THINK -> stats.copy(funLevel = stats.funLevel + 4, mood = stats.mood + 2)
        HikariActivity.TALK -> stats.copy(
            funLevel = stats.funLevel + 6, affection = stats.affection + 3, mood = stats.mood + 4
        )
        HikariActivity.JUMP -> stats.copy(funLevel = stats.funLevel + 4, energy = stats.energy - 2)
    }.clamped()
}
