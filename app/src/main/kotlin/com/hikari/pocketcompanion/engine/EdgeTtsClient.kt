package com.hikari.pocketcompanion.engine

import android.content.Context
import android.util.Base64
import com.hikari.pocketcompanion.data.TermuxAgentBridge
import java.io.File
import java.security.MessageDigest

/** Preset karakter suara Gadis: nada (Hz) dan kecepatan (%) relatif suara asli. */
enum class VoicePreset(val id: String, val label: String, val pitchHz: Int, val ratePct: Int) {
    IMUT("imut", "Imut", 35, 8),
    CERIA("ceria", "Ceria", 25, 12),
    LEMBUT("lembut", "Lembut", 15, -5),
    NORMAL("normal", "Normal", 0, 0);

    companion object {
        fun from(id: String?): VoicePreset = values().firstOrNull { it.id == id } ?: IMUT
    }
}

/**
 * Suara Edge TTS `id-ID-GadisNeural` lewat Termux (`~/ai-agent/hikari-tts.sh`).
 *
 * Script mengembalikan MP3 sebagai base64 di stdout; hasil disimpan di cache
 * aplikasi (bukan dikirim ke mana pun lagi) supaya kalimat yang sering diucapkan
 * langsung diputar tanpa internet.
 */
object EdgeTtsClient {
    const val VOICE = "id-ID-GadisNeural"
    private const val TIMEOUT_MS = 25_000L
    private const val CACHE_DIR = "edge_tts"
    private const val CACHE_LIMIT_BYTES = 8L * 1024 * 1024

    class TtsException(message: String) : Exception(message)

    suspend fun synthesize(context: Context, text: String, pitchHz: Int, ratePct: Int): File {
        val pitch = formatSigned(pitchHz.coerceIn(-50, 80), "Hz")
        val rate = formatSigned(ratePct.coerceIn(-50, 80), "%")
        val dir = File(context.cacheDir, CACHE_DIR).apply { mkdirs() }
        val file = File(dir, sha1("$VOICE|$pitch|$rate|$text") + ".mp3")
        if (file.length() > 0) {
            file.setLastModified(System.currentTimeMillis())
            return file
        }

        val out = try {
            TermuxAgentBridge.runScript(
                context,
                TermuxAgentBridge.TTS_SCRIPT_NAME,
                listOf(VOICE, pitch, rate),
                text,
                TIMEOUT_MS,
                "Hikari TTS"
            )
        } catch (e: TermuxAgentBridge.BridgeException) {
            throw TtsException(e.message ?: "Edge TTS gagal")
        }

        val bytes = try {
            Base64.decode(out.filterNot { it.isWhitespace() }, Base64.DEFAULT)
        } catch (e: IllegalArgumentException) {
            throw TtsException("Audio dari Termux rusak (base64 tidak valid)")
        }
        if (bytes.size < 512 || !looksLikeMp3(bytes)) {
            throw TtsException("Audio dari Termux tidak valid (${bytes.size} byte)")
        }

        val tmp = File(dir, file.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file)) {
            tmp.delete()
            throw TtsException("Gagal menyimpan cache suara")
        }
        trimCache(dir)
        return file
    }

    fun clearCache(context: Context) {
        File(context.cacheDir, CACHE_DIR).listFiles()?.forEach { it.delete() }
    }

    private fun looksLikeMp3(bytes: ByteArray): Boolean {
        val id3 = bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()
        val frameSync = (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xE0) == 0xE0
        return id3 || frameSync
    }

    private fun trimCache(dir: File) {
        val files = dir.listFiles()?.filter { it.name.endsWith(".mp3") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= CACHE_LIMIT_BYTES) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= CACHE_LIMIT_BYTES * 3 / 4) break
            total -= f.length()
            f.delete()
        }
    }

    private fun formatSigned(value: Int, unit: String): String =
        if (value >= 0) "+$value$unit" else "$value$unit"

    private fun sha1(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }
}
