package com.hikari.pocketcompanion.engine

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.hikari.pocketcompanion.util.OverlayPrefs
import java.util.Locale

/**
 * Pembicara Hikari memakai TTS bawaan Android.
 * Ringan, offline, tidak mengunduh model, dan tidak mengirim teks ke mana pun.
 *
 * Suara dipilih otomatis: perempuan + bahasa Indonesia bila tersedia.
 * Pitch sedikit di atas normal supaya terdengar ceria, bukan robot.
 */
class VoiceEngine(private val context: Context) {

    private var tts: TextToSpeech? = null
    private var ready = false
    private var readyListener: ((Boolean) -> Unit)? = null

    /** Dipanggil saat Hikari mulai/selesai berbicara (untuk indikator UI). */
    var onSpeakingChanged: ((Boolean) -> Unit)? = null

    init {
        try {
            tts = TextToSpeech(context.applicationContext, TextToSpeech.OnInitListener { status ->
                ready = status == TextToSpeech.SUCCESS
                if (ready) applyVoice()
                readyListener?.invoke(ready)
                if (!ready) android.util.Log.w("HikariVoice", "TTS init gagal: $status")
            })
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    onSpeakingChanged?.invoke(true)
                }

                override fun onDone(utteranceId: String?) {
                    onSpeakingChanged?.invoke(false)
                }

                override fun onError(utteranceId: String?) {
                    onSpeakingChanged?.invoke(false)
                }
            })
        } catch (e: Exception) {
            android.util.Log.w("HikariVoice", "TTS tidak tersedia: ${e.message}")
        }
    }

    fun isReady(): Boolean = ready

    fun setReadyListener(listener: (Boolean) -> Unit) {
        readyListener = listener
        if (ready) listener(true)
    }

    /** Terapkan ulang bahasa, suara perempuan, dan pengaturan dari SharedPreferences. */
    fun applyVoice() {
        val engine = tts ?: return
        try {
            val indonesian = Locale("id", "ID")
            if (engine.isLanguageAvailable(indonesian) >= TextToSpeech.LANG_AVAILABLE) {
                engine.language = indonesian
            } else {
                engine.language = Locale.US
            }

            val voices = engine.voices.orEmpty()
            val savedName = OverlayPrefs.getTtsVoiceName(context)
            // Voice API 34 tidak mengekspos gender, jadi pilih dari nama + locale suara.
            val isIndonesian = { v: android.speech.tts.Voice ->
                v.locale?.language.equals("id", ignoreCase = true) ||
                    v.name.contains("indonesia", ignoreCase = true)
            }
            val ordered = voices.sortedWith(
                compareByDescending<android.speech.tts.Voice> { isIndonesian(it) && looksFemale(it.name) }
                    .thenByDescending { isIndonesian(it) }
                    .thenByDescending { looksFemale(it.name) }
                    .thenBy { it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality }
                    .thenBy { it.latency }
            )
            val chosen = ordered.firstOrNull { it.name == savedName }
                ?: ordered.firstOrNull { isIndonesian(it) && looksFemale(it.name) && !it.isNetworkConnectionRequired }
                ?: ordered.firstOrNull { isIndonesian(it) && looksFemale(it.name) }
                ?: ordered.firstOrNull { isIndonesian(it) && !it.isNetworkConnectionRequired }
                ?: ordered.firstOrNull { looksFemale(it.name) && !it.isNetworkConnectionRequired }
                ?: ordered.firstOrNull { !it.isNetworkConnectionRequired }
                ?: ordered.firstOrNull()

            if (chosen != null) {
                engine.voice = chosen
                if (savedName.isBlank()) OverlayPrefs.setTtsVoiceName(context, chosen.name)
            }
        } catch (e: Exception) {
            android.util.Log.w("HikariVoice", "Gagal pilih suara: ${e.message}")
        }
    }

    /**
     * @param force true dipakai tombol "Coba Suara" walau auto-jawab dimatikan.
     */
    fun speak(text: String, tone: EmotionEngine.VoiceTone? = null, force: Boolean = false) {
        val engine = tts ?: return
        if (!ready) return
        if (!force && !OverlayPrefs.isVoiceEnabled(context)) return

        val spoken = cleanForSpeech(text)
        if (spoken.isBlank()) return

        val rate = (OverlayPrefs.getVoiceRate(context) * (tone?.rate ?: 1f)).coerceIn(0.5f, 1.6f)
        val pitch = (OverlayPrefs.getVoicePitch(context) * (tone?.pitch ?: 1f)).coerceIn(0.7f, 1.4f)
        engine.setSpeechRate(rate)
        engine.setPitch(pitch)

        val params = Bundle().apply {
            putFloat(
                TextToSpeech.Engine.KEY_PARAM_VOLUME,
                OverlayPrefs.getVoiceVolume(context).coerceIn(0f, 1f)
            )
        }
        val utteranceId = "hikari_${System.currentTimeMillis()}_${(Math.random() * 1000).toInt()}"
        val result = engine.speak(spoken, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            onSpeakingChanged?.invoke(false)
            android.util.Log.w("HikariVoice", "TTS speak gagal: $result")
        }
    }

    fun stop() {
        tts?.stop()
        onSpeakingChanged?.invoke(false)
    }

    fun shutdown() {
        tts?.shutdown()
        tts = null
        ready = false
    }

    /** Heuristik nama suara perempuan untuk engine TTS yang tidak mengekspos gender. */
    private fun looksFemale(name: String): Boolean {
        val n = name.lowercase()
        return listOf(
            "female", "woman", "girl", "putri", "wanita", "perempuan",
            "samantha", "karen", "moira", "zira", "seraphina", "aria", "susan"
        ).any { n.contains(it) }
    }

    /** Buang emoji, catatan "(lapar)", dan simbol yang dibaca aneh oleh TTS. */
    private fun cleanForSpeech(text: String): String {
        var out = text
        out = out.replace(Regex("\\([^)]*\\)"), " ")
        out = out.replace(Regex("[\\uD83C-\\uDBFF\\uDC00-\\uDFFF]"), " ")
        out = out.replace(Regex("[✨♥♡♪♫★☆×↺~]"), " ")
        out = out.replace("%", " persen")
        out = out.replace("?", "? ")
        return out.replace(Regex("\\s+"), " ").trim()
    }
}
