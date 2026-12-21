package com.hikari.pocketcompanion.engine

import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.FoodCategory

/**
 * Satu tempat untuk perubahan kebutuhan Hikari. Dipakai oleh decay harian maupun feeding.
 */
object NeedsSystem {

    fun feed(stats: CharacterStats, category: FoodCategory, favorite: Boolean): CharacterStats {
        if (!category.isFeedable()) return stats
        val favoriteBonus = if (favorite) 2 else 0
        return stats.copy(
            hunger = stats.hunger + category.satiety,
            funLevel = stats.funLevel + category.joy + favoriteBonus,
            mood = stats.mood + (category.joy / 2) + favoriteBonus,
            affection = stats.affection + category.affection + if (favorite) 2 else 0
        ).clamped()
    }

    fun decay(stats: CharacterStats, idleMinutes: Int): CharacterStats {
        val steps = (idleMinutes / 15).coerceAtMost(24)
        if (steps <= 0) return stats
        return stats.copy(
            hunger = stats.hunger - steps * 2,
            funLevel = stats.funLevel - steps * 2,
            energy = stats.energy - steps,
            mood = stats.mood - steps
        ).clamped()
    }

    fun periodicDecay(stats: CharacterStats): CharacterStats = stats.copy(
        hunger = stats.hunger - 1,
        funLevel = stats.funLevel - 1,
        energy = stats.energy - 1,
        mood = if (stats.hunger < 20 || stats.funLevel < 20) stats.mood - 2 else stats.mood
    ).clamped()

    private fun FoodCategory.isFeedable(): Boolean = this != FoodCategory.UNKNOWN
}
