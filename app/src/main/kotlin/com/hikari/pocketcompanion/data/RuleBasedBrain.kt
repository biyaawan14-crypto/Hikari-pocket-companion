package com.hikari.pocketcompanion.data

import com.hikari.pocketcompanion.model.CompanionMessage
import kotlin.random.Random

/**
 * AI lokal sederhana berbasis aturan.
 * Tujuan: ringan, offline, dan mudah diganti ke implementasi LLM nanti.
 */
class RuleBasedBrain(
    private val random: Random = Random.Default
) : CompanionBrain {

    override suspend fun reply(userMessage: String, history: List<CompanionMessage>): String {
        val text = userMessage.trim().lowercase()
        if (text.isBlank()) return pick(
            "Aku di sini~ coba ketik sesuatu ya.",
            "Hmm? Aku belum dengar pesanmu."
        )

        return when {
            containsAny(text, "halo", "hai", "hi", "hello", "pagi", "siang", "sore", "malam") ->
                pick(
                    "Halo! Aku Hikari, senang ketemu kamu ✨",
                    "Hai hai~ ada yang bisa aku temani hari ini?",
                    "Halo! Aku siap nemenin kamu."
                )

            containsAny(text, "nama kamu", "siapa kamu", "kamu siapa") ->
                "Aku Hikari, companion chibi kecilmu di pocket!"

            containsAny(text, "apa kabar", "gimana kabarmu", "how are you") ->
                pick(
                    "Aku baik! Lagi semangat nemenin kamu.",
                    "Aku ceria banget hari ini~ kamu gimana?"
                )

            containsAny(text, "terima kasih", "makasih", "thanks", "thank you") ->
                pick(
                    "Sama-sama! Senang bisa membantu~",
                    "Hehe, anytime! ✨"
                )

            containsAny(text, "sedih", "capek", "lelah", "bad mood") ->
                pick(
                    "Aku ikut dengerin ya. Pelan-pelan aja, kamu nggak sendirian.",
                    "Kalau kamu capek, istirahat sebentar itu nggak apa-apa kok."
                )

            containsAny(text, "senang", "happy", "bahagia") ->
                pick(
                    "Yay! Aku ikut senang dengernya!",
                    "Wah, bagus banget! Semoga harimu terus ceria~"
                )

            containsAny(text, "bantu", "help", "bisa apa") ->
                "Saat ini aku bisa ngobrol sederhana, nemenin kamu, dan nanti bisa mengontrol overlay companion. Fitur AI lanjutan bisa ditambahkan bertahap."

            text.endsWith("?") ->
                pick(
                    "Pertanyaan menarik! Untuk sekarang aku masih versi ringan, tapi aku coba bantu sebisaku.",
                    "Hmm, aku belum punya jawaban pasti. Coba ceritakan lebih detail ya."
                )

            else ->
                pick(
                    "Aku dengar kamu bilang: \"$userMessage\". Ceritain lagi dong~",
                    "Oke, aku catat itu. Mau ngobrol tentang apa lagi?",
                    "Hmm, menarik! Aku masih belajar, tapi aku di sini buat nemenin kamu."
                )
        }
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean {
        return keywords.any { text.contains(it) }
    }

    private fun pick(vararg options: String): String {
        return options[random.nextInt(options.size)]
    }
}
