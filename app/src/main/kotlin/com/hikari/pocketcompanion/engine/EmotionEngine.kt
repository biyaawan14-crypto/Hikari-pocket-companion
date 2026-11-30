package com.hikari.pocketcompanion.engine

import com.hikari.pocketcompanion.model.CharacterMood
import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.FoodCategory
import com.hikari.pocketcompanion.model.FoodRecognitionResult
import com.hikari.pocketcompanion.model.HikariActivity
import com.hikari.pocketcompanion.model.RecognitionStatus

/**
 * Menentukan ekspresi 3D, bubble, dan hati berdasarkan hasil pengenalan makanan.
 */
object EmotionEngine {

    data class Reaction(
        val expression: String,
        val bubble: String,
        val hearts: String,
        val activity: HikariActivity = HikariActivity.EAT
    )

    fun forFood(
        result: FoodRecognitionResult,
        isFavorite: Boolean,
        stats: CharacterStats
    ): Reaction = when {
        result.status == RecognitionStatus.UNAVAILABLE -> Reaction(
            expression = "think",
            bubble = result.message.ifBlank { "AI belum siap, coba lagi ya~" },
            hearts = "",
            activity = HikariActivity.IDLE
        )

        result.status == RecognitionStatus.ERROR -> Reaction(
            expression = "think",
            bubble = result.message.ifBlank { "Analisis gagal. Coba lagi ya." },
            hearts = "",
            activity = HikariActivity.IDLE
        )

        result.status == RecognitionStatus.NOT_FOOD -> Reaction(
            expression = "talk",
            bubble = "Kayaknya bukan makanan. Hikari belum mau makan~",
            hearts = "",
            activity = HikariActivity.IDLE
        )

        isFavorite -> Reaction(
            expression = "cheer",
            bubble = "Favorit Hikari lagi! ${result.category.emoji} Senang banget~",
            hearts = "♥♥♥"
        )

        else -> when (result.category) {
            FoodCategory.DONUT -> Reaction("happy", "Donat! Manisnya bikin Hikari senang~ 🍩", "♥♥")
            FoodCategory.PIZZA -> Reaction("happy", "Pizza! Hikari antusias banget! 🍕", "♥♥")
            FoodCategory.VEGETABLES -> Reaction("think", "Sayur... Hikari: 'Ini rumput atau salad?' 😆", "✨")
            FoodCategory.FRUIT -> Reaction("happy", "Buah segar! Hikari suka~ 🍎", "♥")
            FoodCategory.RICE -> Reaction("happy", "Nasi! Enak, kenyang~ 🍚", "♥")
            FoodCategory.BREAD -> Reaction("happy", "Roti! Wangi banget~ 🍞", "♥")
            FoodCategory.MEAT -> Reaction("play", "Daging! Hikari makin semangat~ 🍗", "♥♥")
            FoodCategory.DESSERT -> Reaction("happy", "Manisnya... Hikari senang~ 🍰", "♥♥")
            FoodCategory.DRINK -> Reaction("happy", "Minuman! Hikari haus~ 🥤", "♥")
            FoodCategory.OTHER -> Reaction("talk", "Makanan apa ini? Hikari penasaran~ 🤔", "✨")
            FoodCategory.UNKNOWN -> Reaction("think", "Hmm... Hikari belum kenal makanan ini.", "")
        }
    }

    fun expressionFor(mood: CharacterMood): String = when (mood) {
        CharacterMood.HUNGRY -> "hungry"
        CharacterMood.SLEEPY -> "sleepy"
        CharacterMood.HAPPY, CharacterMood.PLAYFUL -> "happy"
        CharacterMood.TALKING -> "talk"
        CharacterMood.THINKING -> "think"
        else -> "idle"
    }

    fun isHungry(stats: CharacterStats): Boolean = stats.hunger < 30
}
