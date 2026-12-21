package com.hikari.pocketcompanion.engine

/**
 * Merapikan teks sebelum dibacakan supaya suara terdengar natural:
 * emoji, simbol, markdown, dan link dibuang; singkatan chat dibaca utuh;
 * kalimat panjang dipecah per kalimat (dipakai juga untuk chunk Edge TTS).
 */
object SpeechText {

    private val ABBREVIATIONS = linkedMapOf(
        "yg" to "yang", "gk" to "nggak", "ga" to "nggak", "gak" to "nggak",
        "tdk" to "tidak", "aq" to "aku", "km" to "kamu", "bgt" to "banget",
        "dgn" to "dengan", "utk" to "untuk", "krn" to "karena", "jd" to "jadi",
        "sm" to "sama", "tp" to "tapi", "udh" to "udah", "blm" to "belum",
        "lg" to "lagi", "dr" to "dari", "org" to "orang", "bs" to "bisa",
        "gpp" to "nggak apa-apa", "btw" to "ngomong-ngomong", "trs" to "terus",
        "sy" to "saya", "dlm" to "dalam", "pd" to "pada", "kalo" to "kalau",
        "emg" to "emang", "kyk" to "kayak", "thx" to "makasih", "ok" to "oke"
    )

    private val ABBR_REGEX = Regex(
        "\\b(" + ABBREVIATIONS.keys.joinToString("|") { Regex.escape(it) } + ")\\b",
        RegexOption.IGNORE_CASE
    )

    fun clean(text: String): String {
        var out = text
        out = out.replace(Regex("https?://\\S+"), " ")
        out = out.replace(Regex("\\([^)]*\\)"), " ")
        // Kaomoji / emotikon ASCII.
        out = out.replace(Regex("(?<![\\w])[:;=xX][-']?[)(DPpOo3]+"), " ")
        out = out.replace(Regex("\\^[_.-]?\\^|\\bxD\\b|<3"), " ")
        // Emoji (surrogate pair) dan simbol dekoratif.
        out = out.replace(Regex("[\\x{1F000}-\\x{1FAFF}]|\\p{So}|[\\x{FE0F}\\x{200D}]"), " ")
        out = out.replace(Regex("[✨♥♡♪♫★☆×↺~*_#`>|\\[\\]{}]"), " ")
        // Tawa chat: "wkwkwk" -> "hehehe".
        out = out.replace(Regex("\\b(wk)+\\b", RegexOption.IGNORE_CASE), "hehehe")
        // Huruf yang diulang berlebihan: "uwaaaaa" -> "uwaaa".
        out = out.replace(Regex("(\\p{L})\\1{3,}"), "$1$1$1")
        out = ABBR_REGEX.replace(out) { m ->
            ABBREVIATIONS[m.value.lowercase()] ?: m.value
        }
        out = out.replace("%", " persen").replace("&", " dan ")
        out = out.replace(Regex("\\.{2,}"), "… ")
        out = out.replace(Regex("([!?])\\1+"), "$1")
        out = out.replace("?", "? ").replace("!", "! ")
        return out.replace(Regex("\\s+"), " ").trim()
    }

    /** Pecah per kalimat, lalu per koma/spasi bila satu kalimat masih terlalu panjang. */
    fun split(text: String, maxChars: Int = 120): List<String> {
        val sentences = Regex("[^.!?…]+[.!?…]*").findAll(text)
            .map { it.value.trim() }
            .filter { it.isNotBlank() }
            .toList()
        val out = mutableListOf<String>()
        var buffer = ""
        fun flush() {
            if (buffer.isNotBlank()) out.add(buffer.trim())
            buffer = ""
        }
        for (sentence in sentences) {
            if (sentence.length > maxChars) {
                flush()
                out.addAll(splitLong(sentence, maxChars))
                continue
            }
            // Gabungkan kalimat pendek supaya jumlah panggilan TTS sedikit.
            if (buffer.length + sentence.length + 1 <= maxChars) {
                buffer = if (buffer.isBlank()) sentence else "$buffer $sentence"
            } else {
                flush()
                buffer = sentence
            }
        }
        flush()
        return out.ifEmpty { listOf(text.take(maxChars)) }
    }

    private fun splitLong(sentence: String, maxChars: Int): List<String> {
        val parts = mutableListOf<String>()
        var current = StringBuilder()
        for (word in sentence.split(Regex("(?<=,)\\s+|\\s+"))) {
            if (word.isBlank()) continue
            if (current.length + word.length + 1 > maxChars && current.isNotEmpty()) {
                parts.add(current.toString().trim())
                current = StringBuilder()
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(word)
        }
        if (current.isNotEmpty()) parts.add(current.toString().trim())
        return parts
    }
}
