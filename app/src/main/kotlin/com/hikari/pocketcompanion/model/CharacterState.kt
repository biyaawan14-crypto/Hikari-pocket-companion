package com.hikari.pocketcompanion.model

enum class CharacterMood {
    IDLE,
    HAPPY,
    THINKING,
    TALKING
}

data class CharacterState(
    val mood: CharacterMood = CharacterMood.IDLE,
    val lastMessage: String? = null
)
