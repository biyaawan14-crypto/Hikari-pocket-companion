package com.hikari.pocketcompanion.engine

import android.content.Context
import android.content.Intent
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Speech-to-Text memakai SpeechRecognizer bawaan Android.
 *
 * Mikrofon HANYA aktif antara start() dan onResults()/onError()/cancel().
 * Tidak ada rekaman yang disimpan atau dikirim ke mana pun oleh aplikasi ini.
 */
class SpeechInputEngine(context: Context) {

    enum class State { IDLE, LISTENING, PROCESSING }

    private val recognizer: SpeechRecognizer? =
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            try {
                SpeechRecognizer.createSpeechRecognizer(context)
            } catch (_: Exception) {
                null
            }
        } else null

    var onText: ((String) -> Unit)? = null
    var onPartial: ((String) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onState: ((State) -> Unit)? = null

    /** Kode error SpeechRecognizer terakhir (dipakai mode ngobrol terus). */
    var lastErrorCode: Int = 0
        private set

    private var started = false
    /** cancel() sengaja memicu ERROR_CLIENT pada sebagian engine; jangan tampilkan sebagai gagal. */
    private var suppressNextError = false

    init {
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: android.os.Bundle?) {
                started = true
                setState(State.LISTENING)
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) = Unit

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                if (started) setState(State.PROCESSING)
            }

            override fun onError(error: Int) {
                started = false
                setState(State.IDLE)
                if (suppressNextError) {
                    suppressNextError = false
                    return
                }
                lastErrorCode = error
                onError?.invoke(messageFor(error))
            }

            override fun onResults(results: android.os.Bundle?) {
                started = false
                setState(State.IDLE)
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull { it.isNotBlank() }
                    ?.trim()
                if (text.isNullOrEmpty()) {
                    lastErrorCode = SpeechRecognizer.ERROR_NO_MATCH
                    onError?.invoke("Hikari belum menang kata-katanya. Coba lagi ya~")
                } else {
                    onText?.invoke(text)
                }
            }

            override fun onPartialResults(partialResults: android.os.Bundle?) {
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                onPartial?.invoke(text)
            }

            override fun onEvent(eventType: Int, params: android.os.Bundle?) = Unit
        })
    }

    fun isAvailable(): Boolean = recognizer != null

    fun isListening(): Boolean = started

    /** Dipanggil HANYA setelah izin RECORD_AUDIO diberikan pengguna. */
    fun start() {
        val r = recognizer
        if (r == null) {
            onError?.invoke("Pengenalan suara tidak tersedia di perangkat ini.")
            return
        }
        if (started) return

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
            // Pakai pengenalan di perangkat bila tersedia: lebih ringan & privat.
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Hikari mendengarkan...")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }

        try {
            suppressNextError = false
            started = true
            setState(State.LISTENING)
            r.startListening(intent)
        } catch (e: SecurityException) {
            started = false
            setState(State.IDLE)
            onError?.invoke("Izin mikrofon belum diberikan. Hikari belum bisa mendengar.")
        } catch (e: Exception) {
            started = false
            setState(State.IDLE)
            onError?.invoke("Mikrofon gagal dibuka: ${e.message ?: "coba lagi ya"}")
        }
    }

    /** Hentikan sesi dengar segera (tombol berhenti / Activity di-pause). */
    fun cancel() {
        if (!started) return
        suppressNextError = true
        try {
            recognizer?.cancel()
        } catch (_: Exception) {
            Unit
        }
        started = false
        setState(State.IDLE)
    }

    fun destroy() {
        cancel()
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
            Unit
        }
    }

    private fun setState(state: State) {
        onState?.invoke(state)
    }

    private fun messageFor(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "Izin mikrofon belum diberikan. Hikari belum bisa mendengar."

        SpeechRecognizer.ERROR_AUDIO ->
            "Mikrofon bermasalah. Coba lagi sebentar ya~"

        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_SERVER,
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED ->
            "Koneksi pengenalan suara bermasalah. Coba lagi ya~"

        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
        SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT ->
            "Bahasa Indonesia belum tersedia di perangkat ini."

        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "Hikari nggak mendengar suara. Tekan mulai lalu bicara ya~"

        SpeechRecognizer.ERROR_NO_MATCH ->
            "Hikari belum menang kata-katanya. Coba ucapkan pelan-pelan~"

        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS ->
            "Pengenalan suara sedang sibuk. Tunggu sebentar ya~"

        SpeechRecognizer.ERROR_CLIENT ->
            "Pengenalan suara terhenti. Coba tekan mulai lagi ya~"

        else -> "Pengenalan suara gagal. Coba lagi ya~"
    }
}
