package com.hikari.pocketcompanion.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.hikari.pocketcompanion.data.TermuxAgentBridge
import com.hikari.pocketcompanion.util.OverlayPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * Pembicara Hikari.
 *
 * Mesin utama: Edge TTS `id-ID-GadisNeural` lewat Termux (suara cewek Indonesia
 * yang natural, dibuat imut lewat preset nada/kecepatan). Bila Termux/internet
 * gagal, otomatis jatuh ke TTS bawaan Android supaya Hikari tidak pernah diam.
 *
 * [onSpeakingChanged] dipanggil tepat saat audio mulai & selesai diputar, jadi
 * animasi bicara avatar sinkron dengan suaranya.
 */
class VoiceEngine(private val context: Context) {

    private var tts: TextToSpeech? = null
    private var ready = false
    private var readyListener: ((Boolean) -> Unit)? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var edgeJob: Job? = null
    private var player: MediaPlayer? = null

    /** Dipanggil saat Hikari mulai/selesai berbicara (untuk indikator UI & avatar). */
    var onSpeakingChanged: ((Boolean) -> Unit)? = null
        set(value) {
            field = { speaking: Boolean ->
                isSpeaking = speaking
                value?.invoke(speaking)
            }
        }

    /** True selama suara Hikari sedang diputar. */
    @Volatile
    var isSpeaking = false
        private set

    /** Teks yang sedang/terakhir diucapkan (untuk membedakan gema suara Hikari dari suara User). */
    @Volatile
    var currentText: String = ""
        private set

    /** Alasan terakhir Edge TTS gagal (ditampilkan di panel pengaturan), null = sehat. */
    @Volatile
    var lastEdgeError: String? = null
        private set

    /** True bila TTS Android tidak punya data suara Indonesia. */
    @Volatile
    var androidIndonesianMissing = false
        private set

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

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    onSpeakingChanged?.invoke(false)
                }
            })
        } catch (e: Exception) {
            android.util.Log.w("HikariVoice", "TTS tidak tersedia: ${e.message}")
        }
    }

    /** Edge tidak butuh TTS Android siap; Android TTS dipakai bila Edge mati. */
    fun isReady(): Boolean = ready || usesEdge()

    fun usesEdge(): Boolean =
        OverlayPrefs.getVoiceEngine(context) == OverlayPrefs.ENGINE_EDGE &&
            TermuxAgentBridge.isReady(context)

    fun setReadyListener(listener: (Boolean) -> Unit) {
        readyListener = listener
        if (ready) listener(true)
    }

    /** Terapkan ulang bahasa Indonesia + suara perempuan untuk TTS Android (cadangan). */
    fun applyVoice() {
        val engine = tts ?: return
        try {
            val indonesian = Locale("id", "ID")
            val available = engine.isLanguageAvailable(indonesian) >= TextToSpeech.LANG_AVAILABLE
            androidIndonesianMissing = !available
            // Jangan paksa en-US: itu yang membuat kalimat Indonesia terdengar seperti robot bule.
            if (available) engine.language = indonesian

            val voices = engine.voices.orEmpty()
            val savedName = OverlayPrefs.getTtsVoiceName(context)
            val isIndonesian = { v: android.speech.tts.Voice ->
                v.locale?.language.equals("id", ignoreCase = true) ||
                    v.locale?.language.equals("in", ignoreCase = true) ||
                    v.name.contains("indonesia", ignoreCase = true) ||
                    v.name.startsWith("id-", ignoreCase = true)
            }
            val ordered = voices.filter { isIndonesian(it) }.sortedWith(
                compareByDescending<android.speech.tts.Voice> { looksFemale(it.name) }
                    .thenBy { it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality }
                    .thenBy { it.latency }
            )
            // Suara tersimpan hanya dipakai bila memang suara Indonesia.
            val chosen = ordered.firstOrNull { it.name == savedName }
                ?: ordered.firstOrNull { looksFemale(it.name) && !it.isNetworkConnectionRequired }
                ?: ordered.firstOrNull { !it.isNetworkConnectionRequired }
                ?: ordered.firstOrNull()
            if (chosen != null) {
                engine.voice = chosen
                OverlayPrefs.setTtsVoiceName(context, chosen.name)
            }
        } catch (e: Exception) {
            android.util.Log.w("HikariVoice", "Gagal pilih suara: ${e.message}")
        }
    }

    /** Tombol "Reset suara": lupakan suara lama yang tersimpan + kosongkan cache Edge. */
    fun resetVoice() {
        OverlayPrefs.setTtsVoiceName(context, "")
        EdgeTtsClient.clearCache(context)
        lastEdgeError = null
        applyVoice()
    }

    /**
     * @param force true dipakai tombol "Coba Suara" walau auto-jawab dimatikan.
     */
    fun speak(text: String, tone: EmotionEngine.VoiceTone? = null, force: Boolean = false) {
        if (!force && !OverlayPrefs.isVoiceEnabled(context)) return
        val spoken = SpeechText.clean(text)
        if (spoken.isBlank()) return
        currentText = spoken

        stopPlayback()
        if (usesEdge()) speakEdge(spoken, tone) else speakAndroid(spoken, tone)
    }

    private fun speakEdge(spoken: String, tone: EmotionEngine.VoiceTone?) {
        val preset = VoicePreset.from(OverlayPrefs.getVoicePreset(context))
        val toneMul = tone?.pitch ?: 1f
        val rateMul = tone?.rate ?: 1f
        val pitchHz = (preset.pitchHz + OverlayPrefs.getVoicePitchOffset(context) +
            (toneMul - 1f) * 120f).roundToInt()
        val ratePct = (preset.ratePct + (OverlayPrefs.getVoiceRate(context) - 1f) * 100f +
            (rateMul - 1f) * 100f).roundToInt()
        val chunks = SpeechText.split(spoken)

        edgeJob = scope.launch {
            var started = false
            var next: Deferred<File?>? = async { synth(chunks[0], pitchHz, ratePct) }
            for (i in chunks.indices) {
                val file = next?.await()
                // Ambil potongan berikutnya sambil memutar yang sekarang.
                next = if (i + 1 < chunks.size) async { synth(chunks[i + 1], pitchHz, ratePct) } else null
                if (file == null) {
                    next?.cancel()
                    if (started) onSpeakingChanged?.invoke(false)
                    // Sisa kalimat dibacakan TTS Android supaya tetap terdengar.
                    speakAndroid(chunks.drop(i).joinToString(" "), tone)
                    return@launch
                }
                if (!started) {
                    started = true
                    onSpeakingChanged?.invoke(true)
                }
                playFile(file)
            }
            if (started) onSpeakingChanged?.invoke(false)
        }
    }

    private suspend fun synth(text: String, pitchHz: Int, ratePct: Int): File? = try {
        EdgeTtsClient.synthesize(context, text, pitchHz, ratePct).also { lastEdgeError = null }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        lastEdgeError = e.message ?: e.javaClass.simpleName
        android.util.Log.w("HikariVoice", "Edge TTS gagal: $lastEdgeError")
        null
    }

    private suspend fun playFile(file: File) = suspendCancellableCoroutine<Unit> { cont ->
        val mp = MediaPlayer()
        player = mp
        fun finish() {
            try { mp.release() } catch (_: Exception) {}
            if (player === mp) player = null
            if (cont.isActive) cont.resume(Unit)
        }
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(file.absolutePath)
            val volume = OverlayPrefs.getVoiceVolume(context).coerceIn(0f, 1f)
            mp.setVolume(volume, volume)
            mp.setOnCompletionListener { finish() }
            mp.setOnErrorListener { _, _, _ -> finish(); true }
            mp.prepare()
            mp.start()
        } catch (e: Exception) {
            android.util.Log.w("HikariVoice", "Gagal memutar suara: ${e.message}")
            file.delete()
            finish()
        }
        cont.invokeOnCancellation {
            scope.launch {
                try { mp.stop() } catch (_: Exception) {}
                try { mp.release() } catch (_: Exception) {}
                if (player === mp) player = null
            }
        }
    }

    private fun speakAndroid(spoken: String, tone: EmotionEngine.VoiceTone?) {
        val engine = tts ?: return
        if (!ready) return
        val rate = (OverlayPrefs.getVoiceRate(context) * (tone?.rate ?: 1f)).coerceIn(0.5f, 1.6f)
        val pitch = (OverlayPrefs.getVoicePitch(context) * (tone?.pitch ?: 1f) * 1.12f).coerceIn(0.7f, 1.5f)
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

    private fun stopPlayback() {
        edgeJob?.cancel()
        edgeJob = null
        player?.let { mp ->
            try { mp.stop() } catch (_: Exception) {}
            try { mp.release() } catch (_: Exception) {}
        }
        player = null
        tts?.stop()
    }

    fun stop() {
        stopPlayback()
        onSpeakingChanged?.invoke(false)
    }

    fun shutdown() {
        stopPlayback()
        scope.cancel()
        tts?.shutdown()
        tts = null
        ready = false
    }

    /** Heuristik nama suara perempuan untuk engine TTS yang tidak mengekspos gender. */
    private fun looksFemale(name: String): Boolean {
        val n = name.lowercase()
        return listOf(
            "female", "woman", "girl", "putri", "wanita", "perempuan", "gadis",
            "#female", "-f-"
        ).any { n.contains(it) }
    }
}
