package com.hikari.pocketcompanion.data

import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.CompanionMessage

/**
 * Kontrak AI companion.
 * Implementasi awal: rule-based lokal.
 * Implementasi masa depan: API LLM online.
 */
interface CompanionBrain {
    suspend fun reply(
        userMessage: String,
        history: List<CompanionMessage>,
        stats: CharacterStats = CharacterStats()
    ): String
}