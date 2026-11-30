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

    /**
     * Intonasi + ekspresi untuk kalimat yang akan dibacakan TTS.
     * pitch/rate adalah pengali terhadap pengaturan volume/kecepatan pengguna.
     */
    data class VoiceTone(
        val expression: String,
        val pitch: Float,
        val rate: Float,
        val label: String
    )

    fun toneForSpeech(text: String, stats: CharacterStats): VoiceTone {
        val lower = text.lowercase()
        return when {
            lower.contains("sedih") || lower.contains("capek") ||
                lower.contains("lelah") || lower.contains("stres") ||
                lower.contains("duka") || lower.contains("menyesal") ->
                // "hungry" memakai clip Emotion_Sad di model 3D.
                VoiceTone("hungry", 0.94f, 0.92f, "sedih")

            lower.contains("ngantuk") || lower.contains("tidur") ||
                lower.contains("istirahat") || lower.contains("zzz") ->
                VoiceTone("sleepy", 0.92f, 0.88f, "ngantuk")

            lower.contains("lapar") || lower.contains("kenyang") ->
                VoiceTone("hungry", 0.96f, 1.0f, "lapar")

            lower.contains("senang") || lower.contains("happy") ||
                lower.contains("bahagia") || lower.contains("asyik") ||
                lower.contains("seru") || lower.contains("haha") ||
                lower.contains("hehe") || lower.contains("yay") ||
                lower.contains("makasih") || lower.contains("terima kasih") ->
                VoiceTone("happy", 1.08f, 1.08f, "senang")

            lower.contains("?") || lower.contains("apa ") ||
                lower.contains("kenapa") || lower.contains("gimana") ||
                lower.contains("hmm") || lower.contains("penasaran") ->
                VoiceTone("think", 1.0f, 0.96f, "penasaran")

            else -> when (stats.dominantMood()) {
                CharacterMood.HUNGRY -> VoiceTone("hungry", 0.96f, 1.0f, "lapar")
                CharacterMood.SLEEPY -> VoiceTone("sleepy", 0.92f, 0.9f, "ngantuk")
                CharacterMood.BORED -> VoiceTone("think", 1.0f, 0.96f, "bosan")
                CharacterMood.PLAYFUL, CharacterMood.HAPPY ->
                    VoiceTone("happy", 1.06f, 1.06f, "ceria")
                CharacterMood.TALKING -> VoiceTone("talk", 1.02f, 1.0f, "ngobrol")
                CharacterMood.THINKING -> VoiceTone("think", 1.0f, 0.96f, "mikir")
                else -> VoiceTone("talk", 1.02f, 1.0f, "ramah")
            }
        }
    }
}
