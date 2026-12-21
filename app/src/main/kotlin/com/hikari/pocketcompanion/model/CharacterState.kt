package com.hikari.pocketcompanion.model

enum class CharacterMood {
    IDLE,
    HAPPY,
    PLAYFUL,
    HUNGRY,
    BORED,
    SLEEPY,
    THINKING,
    TALKING
}

data class CharacterStats(
    val hunger: Int = 70,    // 0 lapar parah, 100 kenyang
    val funLevel: Int = 70,  // 0 bosan, 100 senang
    val energy: Int = 70,    // 0 lelah, 100 segar
    val mood: Int = 70,      // 0 bad mood, 100 ceria
    val affection: Int = 50  // 0 jauh, 100 dekat
) {
    fun clamped(): CharacterStats = copy(
        hunger = hunger.coerceIn(0, 100),
        funLevel = funLevel.coerceIn(0, 100),
        energy = energy.coerceIn(0, 100),
        mood = mood.coerceIn(0, 100),
        affection = affection.coerceIn(0, 100)
    )

    fun dominantMood(): CharacterMood = when {
        hunger < 30 -> CharacterMood.HUNGRY
        funLevel < 30 -> CharacterMood.BORED
        energy < 30 -> CharacterMood.SLEEPY
        mood >= 75 && funLevel >= 60 -> CharacterMood.PLAYFUL
        mood >= 60 -> CharacterMood.HAPPY
        else -> CharacterMood.IDLE
    }
}

data class CharacterState(
    val mood: CharacterMood = CharacterMood.IDLE,
    val lastMessage: String? = null,
    val stats: CharacterStats = CharacterStats()
)