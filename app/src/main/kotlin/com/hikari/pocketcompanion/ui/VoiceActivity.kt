package com.hikari.pocketcompanion.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.data.HybridBrain
import com.hikari.pocketcompanion.data.QwenChatClient
import com.hikari.pocketcompanion.engine.EmotionEngine
import com.hikari.pocketcompanion.engine.SpeechInputEngine
import com.hikari.pocketcompanion.engine.VoiceEngine
import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.CompanionMessage
import com.hikari.pocketcompanion.model.MessageSender
import com.hikari.pocketcompanion.service.OverlayService
import com.hikari.pocketcompanion.util.OverlayPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Percakapan suara dua arah dengan Hikari.
 *
 * Privasi: RECORD_AUDIO diminta saat tombol mulai ditekan, dan sesi dengar
 * dihentikan otomatis setelah satu kalimat selesai. Tidak ada audio yang
 * disimpan aplikasi; pengenalan memakai layanan sistem (diutamakan offline).
 */
class VoiceActivity : AppCompatActivity() {

    private lateinit var stateText: TextView
    private lateinit var transcriptText: TextView
    private lateinit var partialText: TextView
    private lateinit var btnStart: Button
    private lateinit var btnStop: Button
    private lateinit var voiceSwitch: Switch
    private lateinit var labelVolume: TextView
    private lateinit var labelSpeed: TextView
    private lateinit var aiSwitch: Switch
    private lateinit var aiProvider: Spinner
    private lateinit var aiModel: EditText
    private lateinit var aiEndpoint: EditText
    private lateinit var aiApiKey: EditText
    private lateinit var aiStatus: TextView

    private val hybridBrain by lazy { HybridBrain(this) }
    private val history = mutableListOf<CompanionMessage>()
    private lateinit var stats: CharacterStats
    private lateinit var speech: SpeechInputEngine
    private lateinit var voice: VoiceEngine

    private var listenState = SpeechInputEngine.State.IDLE
    private var isSpeaking = false
    private var pendingStartAfterPermission = false
    private var firstMessage = true

    private val micLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && pendingStartAfterPermission) {
            pendingStartAfterPermission = false
            startListening()
        } else if (!granted) {
            pendingStartAfterPermission = false
            appendSystem(
                "Izin mikrofon ditolak. Hikari belum boleh mendengar~ " +
                    "Beri izin lewat pengaturan aplikasi bila berubah pikiran."
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_voice)

        stateText = findViewById(R.id.voiceState)
        transcriptText = findViewById(R.id.voiceTranscript)
        partialText = findViewById(R.id.voicePartial)
        btnStart = findViewById(R.id.btnListenStart)
        btnStop = findViewById(R.id.btnListenStop)
        voiceSwitch = findViewById(R.id.switchVoiceEnabled)
        labelVolume = findViewById(R.id.labelVolume)
        labelSpeed = findViewById(R.id.labelSpeed)

        stats = OverlayPrefs.getStats(this)
        voice = VoiceEngine(this)
        speech = SpeechInputEngine(this)

        speech.onState = { state ->
            ui {
                listenState = state
                if (state == SpeechInputEngine.State.LISTENING) partialText.text = "..."
                if (state == SpeechInputEngine.State.IDLE) partialText.text = ""
                renderState()
            }
        }
        speech.onPartial = { text ->
            ui { partialText.text = if (text.isBlank()) "..." else "Kamu: $text" }
        }
        speech.onText = { text ->
            ui {
                partialText.text = ""
                onUserSpeech(text)
            }
        }
        speech.onError = { message ->
            ui {
                partialText.text = ""
                appendSystem(message)
            }
        }
        voice.onSpeakingChanged = { speaking ->
            ui {
                isSpeaking = speaking
                renderState()
            }
        }
        voice.setReadyListener { ok ->
            ui {
                if (!ok) appendSystem("Suara TTS belum tersedia di perangkat ini. Teks tetap tampil ya~")
            }
        }

        if (!speech.isAvailable()) {
            btnStart.isEnabled = false
            appendSystem(
                "Pengenalan suara tidak tersedia. Pastikan layanan Google / speech-to-text " +
                    "terpasang di perangkat."
            )
        }

        btnStart.setOnClickListener { startListening() }
        btnStop.setOnClickListener {
            speech.cancel()
            partialText.text = ""
            appendSystem("Mendengarkan dihentikan.")
        }

        setupSettings()
        setupAiSettings()
        renderState()
    }

    private fun setupSettings() {
        voiceSwitch.isChecked = OverlayPrefs.isVoiceEnabled(this)
        voiceSwitch.setOnCheckedChangeListener { _, checked ->
            OverlayPrefs.setVoiceEnabled(this, checked)
            if (!checked) voice.stop()
        }

        val volume = OverlayPrefs.getVoiceVolume(this)
        val volumeSeek = findViewById<SeekBar>(R.id.seekVolume)
        volumeSeek.progress = (volume * 100).toInt()
        labelVolume.text = "Volume: ${volumeSeek.progress}%"
        volumeSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                labelVolume.text = "Volume: $progress%"
                if (fromUser) OverlayPrefs.setVoiceVolume(this@VoiceActivity, progress / 100f)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        val rate = OverlayPrefs.getVoiceRate(this)
        val speedSeek = findViewById<SeekBar>(R.id.seekSpeed)
        speedSeek.progress = (rate * 100).toInt().coerceIn(50, 150)
        labelSpeed.text = "Kecepatan: ${speedSeek.progress / 100f}x"
        speedSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val safe = progress.coerceIn(50, 150)
                labelSpeed.text = "Kecepatan: ${safe / 100f}x"
                if (fromUser) OverlayPrefs.setVoiceRate(this@VoiceActivity, safe / 100f)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        findViewById<Button>(R.id.btnTestVoice).setOnClickListener {
            if (!voice.isReady()) {
                appendSystem("TTS belum siap. Coba lagi sebentar ya~")
                return@setOnClickListener
            }
            val sample = "Halo! Aku Hikari, companion suaramu~ Senang bisa ngobrol sama kamu."
            appendTranscript("Hikari", sample)
            voice.speak(sample, EmotionEngine.toneForSpeech(sample, stats), force = true)
        }
    }

    /**
     * AI eksternal hanya aktif setelah pengguna menyetujui dialog ini.
     * Yang dikirim hanya teks obrolan — bukan audio, foto, atau isi layar.
     */
    private fun setupAiSettings() {
        aiSwitch = findViewById(R.id.switchExternalAi)
        aiProvider = findViewById(R.id.spinnerAiProvider)
        aiModel = findViewById(R.id.editAiModel)
        aiEndpoint = findViewById(R.id.editAiEndpoint)
        aiApiKey = findViewById(R.id.editAiApiKey)
        aiStatus = findViewById(R.id.aiStatus)

        val providers = QwenChatClient.PROVIDERS
        aiProvider.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            providers.map { it.label }
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        val currentId = OverlayPrefs.getAiProvider(this)
        aiProvider.setSelection(
            providers.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
        )
        aiProvider.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                renderAiStatus()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        aiModel.setText(OverlayPrefs.getAiModel(this))
        aiEndpoint.setText(OverlayPrefs.getAiEndpoint(this))
        aiApiKey.setText(OverlayPrefs.getAiApiKey(this))
        aiSwitch.isChecked = OverlayPrefs.isExternalAiEnabled(this)
        renderAiStatus()

        findViewById<Button>(R.id.btnApplyAiProvider).setOnClickListener {
            val provider = providers[aiProvider.selectedItemPosition]
            OverlayPrefs.setAiProvider(this, provider.id)
            aiEndpoint.setText(provider.endpoint)
            aiModel.setText(provider.model)
            OverlayPrefs.setAiEndpoint(this, provider.endpoint)
            OverlayPrefs.setAiModel(this, provider.model)

            // Provider cloud mengirim teks keluar perangkat: matikan dulu,
            // pengguna harus mengaktifkan sakelar lagi untuk memberi izin.
            if (provider.id != "local") {
                aiSwitch.isChecked = false
            }
            renderAiStatus()
        }

        aiSwitch.setOnCheckedChangeListener { _, checked ->
            if (!checked) {
                OverlayPrefs.setExternalAiEnabled(this, false)
                renderAiStatus()
                return@setOnCheckedChangeListener
            }
            AlertDialog.Builder(this)
                .setTitle("Aktifkan AI eksternal?")
                .setMessage(
                    "Hikari akan mengirim teks obrolan bebas ke provider yang kamu pilih. " +
                        "Perintah seperti makan/minum/tidur tetap diproses di perangkat. " +
                        "Audio, foto, dan layar TIDAK pernah dikirim."
                )
                .setPositiveButton("Ya, aktifkan") { _, _ ->
                    saveAiSettings(silent = true)
                    OverlayPrefs.setExternalAiEnabled(this, true)
                    renderAiStatus()
                }
                .setNegativeButton("Batal") { _, _ ->
                    aiSwitch.isChecked = false
                }
                .setOnCancelListener { aiSwitch.isChecked = false }
                .show()
        }

        findViewById<Button>(R.id.btnSaveAiSettings).setOnClickListener {
            saveAiSettings(silent = false)
        }

        findViewById<Button>(R.id.btnTestAiConnection).setOnClickListener {
            testAiConnection()
        }
    }

    /**
     * Kirim satu pesan pendek ke provider yang sedang diisi, lalu tampilkan
     * hasil aslinya. Berguna supaya kegagalan AI tidak tersembunyi di balik
     * balasan lokal.
     */
    private fun testAiConnection() {
        val endpoint = aiEndpoint.text.toString().trim()
        val key = aiApiKey.text.toString().trim()
        val model = aiModel.text.toString().trim()

        if (endpoint.isBlank()) {
            aiStatus.text = "Endpoint masih kosong. Pilih provider lalu tekan ⚡."
            return
        }
        if (!OverlayPrefs.isExternalAiEnabled(this)) {
            aiStatus.text = "Sakelar AI eksternal masih MATI. Nyalakan dulu untuk menguji."
            return
        }
        val providerId = QwenChatClient.PROVIDERS
            .getOrNull(aiProvider.selectedItemPosition)?.id
        if ((providerId == "groq" || providerId == "openai" || providerId == "gemini") &&
            key.isBlank()
        ) {
            aiStatus.text = "API key masih kosong untuk provider cloud ini."
            return
        }

        aiStatus.text = "Menguji koneksi ke AI…"
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching {
                QwenChatClient().reply(
                    history = listOf(
                        CompanionMessage(
                            "Halo! Balas satu kalimat singkat saja.",
                            MessageSender.USER
                        )
                    ),
                    endpoint = endpoint,
                    apiKey = key,
                    model = model,
                    readTimeoutMs = 25_000
                )
            }
            withContext(Dispatchers.Main) {
                result.onSuccess { answer ->
                    aiStatus.text = "✅ AI merespons: ${answer.take(160)}"
                }.onFailure { error ->
                    aiStatus.text = "❌ Gagal: ${error.message?.take(220) ?: error.javaClass.simpleName}"
                }
            }
        }
    }

    private fun saveAiSettings(silent: Boolean) {
        val providers = QwenChatClient.PROVIDERS
        val provider = providers.getOrNull(aiProvider.selectedItemPosition) ?: providers.first()
        val endpoint = aiEndpoint.text.toString().trim()
        val key = aiApiKey.text.toString().trim()
        val model = aiModel.text.toString().trim()

        OverlayPrefs.setAiProvider(this, provider.id)
        OverlayPrefs.setAiEndpoint(this, endpoint)
        OverlayPrefs.setAiApiKey(this, key)
        OverlayPrefs.setAiModel(this, model)
        if (!silent) renderAiStatus()
    }

    private fun renderAiStatus() {
        val providers = QwenChatClient.PROVIDERS
        val provider = providers.getOrNull(aiProvider.selectedItemPosition) ?: providers.first()
        val model = aiModel.text?.toString()?.trim().orEmpty()
        val modelLabel = if (model.isBlank()) "default server" else model

        aiStatus.text = when {
            !OverlayPrefs.isExternalAiEnabled(this) ->
                if (provider.id == "local") {
                    "AI eksternal: MATI. Hikari memakai otak lokal + perintah offline."
                } else {
                    "AI eksternal: MATI (${provider.label}). Aktifkan sakelar di atas " +
                        "untuk mengirim obrolan ke provider cloud."
                }
            OverlayPrefs.getAiEndpoint(this).isBlank() ->
                "AI eksternal: AKTIF, tapi endpoint masih kosong. Pilih provider lalu isi endpoint."
            provider.id in listOf("groq", "openai", "gemini") &&
                aiApiKey.text.toString().trim().isBlank() ->
                "AI eksternal: AKTIF • ${provider.label}, tapi API key masih kosong. " +
                    "Tempel API key dari dashboard provider."
            else ->
                "AI eksternal: AKTIF • ${provider.label} • $modelLabel\n" +
                    "Obrolan dikirim sebagai teks; perintah tetap offline."
        }
    }

    private fun startListening() {
        if (listenState != SpeechInputEngine.State.IDLE) return
        if (isSpeaking) voice.stop()

        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            pendingStartAfterPermission = true
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        speech.start()
    }

    private fun onUserSpeech(text: String) {
        appendTranscript("Kamu", text)
        history.add(CompanionMessage(text, MessageSender.USER))
        // User bicara: Hikari berhenti dari aktivitas mandiri dan benar-benar mendengar.
        notifyOverlay(text, "talk", speaking = false)

        lifecycleScope.launch {
            val response = hybridBrain.respond(text, history.toList(), stats)
            history.add(CompanionMessage(response.text, MessageSender.HIKARI))
            appendTranscript("Hikari", response.text)
            OverlayPrefs.saveLastMessage(this@VoiceActivity, response.text)

            val expression = response.expression
                ?: EmotionEngine.toneForSpeech(response.text, stats).expression
            val tone = EmotionEngine.toneForSpeech(response.text, stats)
                .copy(expression = expression)

            if (response.activity != null) {
                notifyCommand(response.activity.name, response, expression)
            } else {
                notifyOverlay(response.text, expression, speaking = true)
            }

            if (OverlayPrefs.isVoiceEnabled(this@VoiceActivity)) {
                voice.speak(response.text, tone)
            } else {
                renderState()
            }
        }
    }

    /** Perintah suara diteruskan ke overlay supaya animasi & kebutuhan tetap konsisten. */
    private fun notifyCommand(
        activityName: String,
        response: HybridBrain.Reply,
        expression: String
    ) {
        if (!OverlayService.isRunning) return
        val intent = Intent(this, OverlayService::class.java).apply {
            action = OverlayService.ACTION_RUN_COMMAND
            putExtra(OverlayService.EXTRA_COMMAND_ACTIVITY, activityName)
            putExtra(OverlayService.EXTRA_COMMAND_CAUSE, response.cause)
            putExtra(OverlayService.EXTRA_COMMAND_RESULT, response.result)
            putExtra(OverlayService.EXTRA_COMMAND_EXPRESSION, expression)
            putExtra(OverlayService.EXTRA_VOICE_TEXT, response.text)
        }
        try {
            startService(intent)
        } catch (_: Exception) {
            Unit
        }
    }

    /** Tampilkan balasan juga di overlay saat karakter sedang aktif. */
    private fun notifyOverlay(text: String, expression: String, speaking: Boolean) {
        if (!OverlayService.isRunning) return
        val intent = Intent(this, OverlayService::class.java).apply {
            action = if (speaking) OverlayService.ACTION_VOICE_REPLY else OverlayService.ACTION_VOICE_USER_TALK
            putExtra(OverlayService.EXTRA_VOICE_TEXT, text)
            putExtra(OverlayService.EXTRA_VOICE_EXPRESSION, expression)
        }
        try {
            startService(intent)
        } catch (_: Exception) {
            Unit
        }
    }

    private fun ui(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else runOnUiThread(block)
    }

    private fun appendTranscript(who: String, text: String) {
        if (firstMessage) {
            transcriptText.text = ""
            firstMessage = false
        }
        val current = transcriptText.text.toString()
        val next = if (current.isBlank()) "$who: $text" else "$current\n\n$who: $text"
        transcriptText.text = next
        transcriptText.post { (transcriptText.parent as? android.widget.ScrollView)?.fullScroll(android.view.View.FOCUS_DOWN) }
    }

    private fun appendSystem(text: String) {
        if (firstMessage) {
            transcriptText.text = ""
            firstMessage = false
        }
        val current = transcriptText.text.toString()
        transcriptText.text = if (current.isBlank()) text else "$current\n\n$text"
    }

    private fun renderState() {
        stateText.text = when {
            listenState == SpeechInputEngine.State.LISTENING ->
                "🎤 MENDENGARKAN — bicara sekarang (${OverlayPrefs.getVoiceRate(this)}x suara Hikari)"

            listenState == SpeechInputEngine.State.PROCESSING -> "⏳ Memahami ucapan..."
            isSpeaking -> "🔊 Hikari berbicara..."
            !speech.isAvailable() -> "⚠️ Pengenalan suara tidak tersedia"
            else -> "🎙️ Siap mendengarkan"
        }
        btnStart.isEnabled = listenState == SpeechInputEngine.State.IDLE &&
            !isSpeaking && speech.isAvailable()
        btnStop.isEnabled = listenState != SpeechInputEngine.State.IDLE
    }

    override fun onPause() {
        speech.cancel()
        voice.stop()
        super.onPause()
    }

    override fun onDestroy() {
        speech.destroy()
        voice.shutdown()
        super.onDestroy()
    }
}
