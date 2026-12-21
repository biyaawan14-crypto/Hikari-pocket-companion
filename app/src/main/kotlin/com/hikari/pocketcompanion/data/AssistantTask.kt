package com.hikari.pocketcompanion.data

import android.content.Context

/**
 * Mode Asisten (B+): pesan yang berupa TUGAS di HP dikirim ke AI Agent asli
 * (~/ai-agent/ai-agent-chat.sh, punya alat run_bash) lewat ~/ai-agent/hikari-task.sh.
 * Obrolan biasa tetap lewat jalur chat tanpa alat (hikari-bridge.sh).
 *
 * Keamanan: mode ini hanya jalan bila konfirmasi perintah berisiko AI Agent menyala
 * (BASH_CONFIRM=1, "/confirm on"). Perintah berisiko butuh jawaban y/N di terminal, jadi dari
 * bubble tidak pernah jalan; Hikari menawarkan membuka tugas itu di Termux.
 */
object AssistantTask {

    const val SCRIPT = "hikari-task.sh"
    const val AGENT_SCRIPT = "ai-agent-chat.sh"
    const val TIMEOUT_MS = 130_000L

    enum class Kind { DONE, CONFIRM_OFF, NEEDS_TERMUX, FAILED }

    data class Outcome(val kind: Kind, val answer: String, val commands: List<String> = emptyList())

    private val PREFIX = Regex("^\\s*(/tugas|tugas|kerjakan|termux)\\s*[:,-]?\\s+", RegexOption.IGNORE_CASE)

    private val VERBS = Regex(
        "\\b(cek|check|lihat|liatin|buat|buatkan|bikin|bikinin|hapus|pindah|pindahkan|salin|copy|" +
            "rapikan|rapihin|jalankan|run|install|pasang|unduh|download|cari|carikan|hitung|daftar|" +
            "list|ganti nama|rename|kompres|zip|unzip|ekstrak|tulis|simpan|backup|update|upgrade)\\b",
        RegexOption.IGNORE_CASE
    )

    private val DEVICE = Regex(
        "\\b(file|berkas|folder|direktori|penyimpanan|storage|memori|baterai|battery|download|" +
            "documents|dokumen|dcim|termux|perintah|command|script|skrip|pkg|paket|wifi|ip|" +
            "sisa ruang|ram|cpu|proses|batre|baterei|\\w*impanan|memory|\\.txt|\\.pdf|\\.zip|\\.mp4|\\.jpg|\\.png|/storage)\\b",
        RegexOption.IGNORE_CASE
    )

    /** Tugas = diawali "tugas:"/"kerjakan:" ATAU ada kata kerja + benda HP (file, folder, baterai...). */
    fun isTask(text: String): Boolean {
        val t = text.trim()
        if (t.length < 4) return false
        if (PREFIX.containsMatchIn(t)) return true
        return VERBS.containsMatchIn(t) && DEVICE.containsMatchIn(t)
    }

    /** Ditempel di belakang tugas: jawaban akhir singkat & tanpa format terminal. */
    private const val STYLE_HINT = "\n\n(Setelah tugas selesai, jawab dalam 1-3 kalimat bahasa Indonesia santai. " +
        "Tanpa tabel, tanpa markdown, tanpa blok kode; sebut angka/hasil pentingnya saja.)"

    /**
     * Buang format markdown/terminal supaya rapi di bubble: **tebal**, `kode`, blok ```, judul #,
     * dan tabel (baris pemisah dibuang, sel jadi "a: b").
     */
    fun plain(raw: String): String {
        val out = mutableListOf<String>()
        for (line0 in raw.lines()) {
            var line = line0.trim()
            if (line.startsWith("```")) continue
            if (line.matches(Regex("^\\|?\\s*:?-{2,}.*"))) continue // pemisah tabel |---|---|
            if (line.startsWith("|")) {
                line = line.trim('|').split('|').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" • ")
            }
            line = line.replace(Regex("^#{1,6}\\s*"), "")
                .replace("**", "").replace("__", "").replace("`", "")
                .replace(Regex("^[-*]\\s+"), "• ")
            out += line
        }
        return out.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
    }

    fun stripPrefix(text: String): String = text.replaceFirst(PREFIX, "").trim().ifBlank { text.trim() }

    suspend fun run(context: Context, text: String): Outcome {
        val raw = try {
            TermuxAgentBridge.runScript(context, SCRIPT, emptyList(), stripPrefix(text) + STYLE_HINT, TIMEOUT_MS, "Hikari Asisten")
        } catch (e: TermuxAgentBridge.BridgeException) {
            val msg = e.message.orEmpty()
            return if (msg.contains("tidak ditemukan", true) || msg.contains("No such file", true)) {
                Outcome(Kind.FAILED, "Script Mode Asisten belum terpasang di Termux (~/ai-agent/$SCRIPT).")
            } else Outcome(Kind.FAILED, msg.ifBlank { "AI Agent tidak merespons." })
        } catch (e: Exception) {
            return Outcome(Kind.FAILED, e.message ?: e.javaClass.simpleName)
        }
        return parse(raw)
    }

    fun parse(raw: String): Outcome {
        val lines = raw.lines()
        if (lines.any { it.trim() == "HIKARI_CONFIRM_OFF" }) return Outcome(Kind.CONFIRM_OFF, "")
        val needsTermux = lines.any { it.trim() == "HIKARI_NEEDS_TERMUX" }
        val body = lines.filterNot { it.trim().startsWith("HIKARI_") }
        val commands = body.filter { it.startsWith("$ ") }.map { it.removePrefix("$ ").trim() }.filter { it.isNotBlank() }
        val text = body.joinToString("\n")
        val lastBot = text.lastIndexOf("🤖")
        val answer = plain(if (lastBot >= 0) text.substring(lastBot + "🤖".length) else text)
        return when {
            needsTermux -> Outcome(Kind.NEEDS_TERMUX, answer, commands)
            answer.isBlank() -> Outcome(Kind.FAILED, "AI Agent selesai tanpa jawaban.", commands)
            else -> Outcome(Kind.DONE, answer, commands)
        }
    }

    /** Buka tugas di layar Termux supaya User sendiri yang menjawab konfirmasi y/N AI Agent. */
    fun openInTermux(context: Context, text: String): Boolean =
        TermuxAgentBridge.openInTerminal(context, AGENT_SCRIPT, listOf("--no-menu", stripPrefix(text)))
}
