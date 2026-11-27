package com.hikari.pocketcompanion.data

import com.hikari.pocketcompanion.model.CompanionMessage
import com.hikari.pocketcompanion.model.MessageSender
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

        val lastUser = history.lastOrNull { it.sender == MessageSender.USER }?.text?.lowercase().orEmpty()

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
                "Aku bisa nemenin chat sederhana, tampil sebagai overlay, digeser, dan disimpan posisinya. Nanti aku bisa dihubungkan ke AI yang lebih pintar."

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

            containsAny(text, "overlay", "layar", "mengambang") ->
                "Aku bisa tampil mengambang di atas aplikasi lain. Kamu bisa geser aku, tekan Chat, atau tutup dari tombol X."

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
