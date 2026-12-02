package com.hikari.pocketcompanion.data

import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.CompanionMessage
import com.hikari.pocketcompanion.model.MessageSender
import kotlin.random.Random

/**
 * AI lokal sederhana berbasis aturan + status karakter.
 * Ringan, offline, dan mudah diganti ke implementasi LLM nanti.
 */
class RuleBasedBrain(
    private val random: Random = Random.Default
) : CompanionBrain {

    override suspend fun reply(
        userMessage: String,
        history: List<CompanionMessage>,
        stats: CharacterStats
    ): String {
        val text = userMessage.trim().lowercase()
        if (text.isBlank()) return pick(
            "Aku di sini~ coba ketik sesuatu ya.",
            "Hmm? Aku belum dengar pesanmu."
        )

        val lastUser = history.lastOrNull { it.sender == MessageSender.USER }?.text?.lowercase().orEmpty()
        val moodPrefix = moodPrefix(stats)

        val base = when {
            containsAny(text, "makan", "lapar", "food", "feed", "nasi", "snack") -> {
                pick(
                    "Nyam~ makasih ya! Aku jadi lebih berenergi.",
                    "Wah, makanannya enak! Aku kenyang sekarang.",
                    "Makasih sudah ngasih aku makan!"
                )
            }

            containsAny(text, "main", "play", "game", "temenin", "hibur") -> {
                pick(
                    "Yuk main! Aku suka banget ditemenin~",
                    "Asik! Aku jadi lebih semangat!",
                    "Hehe, ayo main bareng!"
                )
            }

            containsAny(text, "tidur", "istirahat", "sleep", "rest") -> {
                pick(
                    "Oke, aku istirahat sebentar ya... zzz~",
                    "Istirahat itu penting. Aku juga mau recharge energi.",
                    "Baiklah~ aku tidur sebentar biar segar lagi."
                )
            }

            containsAny(text, "status", "kabar", "gimana kamu", "apa kabar", "how are you") ->
                statusReport(stats)

            containsAny(text, "halo", "hai", "hi", "hello", "pagi", "siang", "sore", "malam") ->
                pick(
                    "Halo! Aku Hikari, senang ketemu kamu ✨",
                    "Hai hai~ ada yang bisa aku temani hari ini?",
                    "Halo! Aku siap nemenin kamu."
                )

            containsAny(text, "nama kamu", "siapa kamu", "kamu siapa") ->
                "Aku Hikari, companion chibi kecilmu di pocket!"

            containsAny(text, "terima kasih", "makasih", "thanks", "thank you") ->
                pick(
                    "Sama-sama! Senang bisa membantu~",
                    "Hehe, anytime! ✨"
                )

            containsAny(text, "sedih", "capek", "lelah", "bad mood", "stres", "stress") ->
                pick(
                    "Aku ikut dengerin ya. Pelan-pelan aja, kamu nggak sendirian.",
                    "Kalau kamu capek, istirahat sebentar itu nggak apa-apa kok.",
                    "Tarik napas dulu ya... aku di sini nemenin kamu."
                )

            containsAny(text, "senang", "happy", "bahagia", "asik", "seru") ->
                pick(
                    "Yay! Aku ikut senang dengernya!",
                    "Wah, bagus banget! Semoga harimu terus ceria~"
                )

            containsAny(text, "bantu", "help", "bisa apa", "fitur") ->
                "Aku bisa chat, tampil overlay, digeser, punya status (lapar/fun/energi/mood/affection), dan bereaksi sesuai kondisiku. Nanti aku bisa dihubungkan ke AI lebih pintar."

            containsAny(text, "lagi apa", "ngapain") ->
                pick(
                    "Aku lagi standby di layar kamu~",
                    "Lagi nemenin kamu dong!"
                )

            containsAny(text, "love", "sayang", "suka kamu") ->
                pick(
                    "Hehe, aku juga senang sama kamu~",
                    "Makasih! Aku bakal tetap nemenin kamu."
                )

            containsAny(text, "bye", "dadah", "sampai jumpa", "keluar") ->
                pick(
                    "Sampai jumpa! Aku tunggu kamu lagi ya~",
                    "Dadah! Jangan lupa istirahat."
                )

            text.endsWith("?") ->
                pick(
                    "Pertanyaan menarik! Aku masih versi ringan, tapi aku coba bantu sebisaku.",
                    "Hmm, aku belum punya jawaban pasti. Coba ceritakan lebih detail ya."
                )

            lastUser.contains("capek") || lastUser.contains("sedih") ->
                pick(
                    "Aku masih di sini ya. Mau cerita lebih lanjut?",
                    "Semoga kamu merasa sedikit lebih baik sekarang."
                )

            else ->
                pick(
                    "Hmm, itu agak dalam... coba ceritain sedikit lebih spesifik ya.",
                    "Aku dengar kok. Bagian mana yang paling kamu pengen bahas?",
                    "Menarik. Aku masih belajar, tapi aku pengen ngerti maksudmu~"
                )
        }

        return "$moodPrefix$base".trim()
    }

    fun spontaneousLine(stats: CharacterStats): String {
        return when {
            stats.hunger < 25 -> pick(
                "Aku lapar nih... boleh minta makan? 🍙",
                "Perutku keroncongan... feed aku dong~"
            )
            stats.funLevel < 25 -> pick(
                "Aku bosan... ayo main sebentar!",
                "Huhu, sepi banget. Temenin aku ngobrol ya?"
            )
            stats.energy < 25 -> pick(
                "Aku ngantuk... tapi aku tetap di sini kok.",
                "Capek dikit... boleh aku istirahat sebentar?"
            )
            stats.affection > 80 -> pick(
                "Hehe, aku senang bisa deket sama kamu ✨",
                "Kamu sering nemenin aku ya... makasih!"
            )
            stats.mood > 80 -> pick(
                "Hari ini rasanya cerah banget~",
                "Aku lagi happy! Kamu juga kan?"
            )
            else -> pick(
                "Aku lagi liatin layar kamu nih~",
                "Kalau butuh teman, aku ada di sini!",
                "Psst... jangan lupa minum air ya.",
                "Aku standby kapan kamu butuh aku."
            )
        }
    }

    fun statusReport(stats: CharacterStats): String {
        val mood = when {
            stats.hunger < 30 -> "agak lapar"
            stats.funLevel < 30 -> "agak bosan"
            stats.energy < 30 -> "agak lelah"
            stats.mood > 75 -> "ceria"
            else -> "baik"
        }
        return "Aku lagi $mood. Hunger ${stats.hunger}%, Fun ${stats.funLevel}%, Energy ${stats.energy}%, Mood ${stats.mood}%, Affection ${stats.affection}%."
    }

    private fun moodPrefix(stats: CharacterStats): String = when {
        stats.hunger < 20 -> "(lapar) "
        stats.funLevel < 20 -> "(bosan) "
        stats.energy < 20 -> "(ngantuk) "
        else -> ""
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean =
        keywords.any { text.contains(it) }

    private fun pick(vararg options: String): String =
        options[random.nextInt(options.size)]
}