package com.hikari.pocketcompanion.ui

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.data.ChatLog
import com.hikari.pocketcompanion.data.TermuxAgentBridge
import com.hikari.pocketcompanion.data.UserMemory
import com.hikari.pocketcompanion.engine.EdgeTtsClient
import com.hikari.pocketcompanion.engine.VoiceEngine
import com.hikari.pocketcompanion.engine.VoicePreset
import com.hikari.pocketcompanion.service.LiveScreenHub
import com.hikari.pocketcompanion.service.LiveScreenService
import com.hikari.pocketcompanion.util.OverlayPrefs
import kotlinx.coroutines.launch

/** Pengaturan minimalis: suara, otak AI, ingatan, sapaan, dan Bagikan Layar Live. */
class SettingsActivity : AppCompatActivity() {

    private var voice: VoiceEngine? = null
    private lateinit var body: LinearLayout
    private var voiceStatus: TextView? = null
    private var aiStatus: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        voice = VoiceEngine(applicationContext)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        body = UiKit.page(this, "Pengaturan")
        renderVoice()
        renderBrain()
        renderMemory()
        renderLive()
        renderFun()
        renderOther()
    }

    // ---------------- Suara ----------------
    private fun renderVoice() {
        UiKit.section(body, "Suara Hikari")
        UiKit.switchRow(body, "Hikari bicara", "Bacakan balasan dengan suara",
            OverlayPrefs.isVoiceEnabled(this)) { OverlayPrefs.setVoiceEnabled(this, it) }

        UiKit.text(body, "Mesin suara", caption = true)
        UiKit.choices(body, listOf(
            OverlayPrefs.ENGINE_EDGE to "Gadis (Edge TTS lewat Termux) — natural",
            OverlayPrefs.ENGINE_ANDROID to "Suara bawaan HP — tanpa internet"
        ), OverlayPrefs.getVoiceEngine(this)) {
            OverlayPrefs.setVoiceEngine(this, it)
            renderVoiceStatus()
        }

        UiKit.text(body, "Gaya suara", caption = true)
        UiKit.choices(body, VoicePreset.values().map { it.id to it.label },
            OverlayPrefs.getVoicePreset(this)) {
            OverlayPrefs.setVoicePreset(this, it)
        }

        UiKit.slider(body, -20, 20, OverlayPrefs.getVoicePitchOffset(this),
            { "Nada tambahan: ${if (it > 0) "+" else ""}$it Hz" }) {
            OverlayPrefs.setVoicePitchOffset(this, it)
        }
        UiKit.slider(body, 50, 150, (OverlayPrefs.getVoiceRate(this) * 100).toInt(),
            { "Kecepatan: $it%" }) { OverlayPrefs.setVoiceRate(this, it / 100f) }
        UiKit.slider(body, 0, 100, (OverlayPrefs.getVoiceVolume(this) * 100).toInt(),
            { "Volume: $it%" }) { OverlayPrefs.setVoiceVolume(this, it / 100f) }

        val buttons = UiKit.hbox(body)
        UiKit.weighted(UiKit.primaryButton(buttons, "Coba suara") {
            voice?.speak("Hai! Aku Hikari. Senang banget bisa ngobrol sama kamu, hehe~", force = true)
            body.postDelayed({ renderVoiceStatus() }, 6_000L)
        })
        UiKit.weighted(UiKit.secondaryButton(buttons, "Reset suara") {
            voice?.resetVoice()
            renderVoiceStatus()
        })
        voiceStatus = UiKit.text(body, "", caption = true)
        renderVoiceStatus()
    }

    private fun renderVoiceStatus() {
        val v = voice ?: return
        val text = when {
            OverlayPrefs.getVoiceEngine(this) == OverlayPrefs.ENGINE_ANDROID ->
                if (v.androidIndonesianMissing) "Data suara Indonesia belum terpasang di HP. Pasang lewat Pengaturan > Text-to-speech."
                else "Memakai suara bawaan HP."
            !TermuxAgentBridge.isReady(this) ->
                "Termux belum siap, sementara pakai suara bawaan HP."
            v.lastEdgeError != null ->
                "Edge TTS gagal: ${v.lastEdgeError}. Cek script ${TermuxAgentBridge.TTS_SCRIPT_NAME} di Termux."
            else -> "Memakai ${EdgeTtsClient.VOICE} lewat Termux (butuh internet)."
        }
        voiceStatus?.text = text
    }

    // ---------------- Otak ----------------
    private fun renderBrain() {
        UiKit.section(body, "Cara Hikari menjawab")
        UiKit.choices(body, listOf(
            OverlayPrefs.MODE_FAST to "Cepat — otak lokal saja (offline, instan)",
            OverlayPrefs.MODE_HYBRID to "Hybrid — jawab cepat dulu, lalu disempurnakan AI",
            OverlayPrefs.MODE_AI to "AI saja — tunggu jawaban AI Termux"
        ), OverlayPrefs.getResponseMode(this)) { OverlayPrefs.setResponseMode(this, it) }

        val buttons = UiKit.hbox(body)
        UiKit.weighted(UiKit.secondaryButton(buttons, "Tes koneksi AI") { testAi() })
        aiStatus = UiKit.text(body, aiStatusText(), caption = true)
    }

    private fun aiStatusText(): String = when {
        !TermuxAgentBridge.isTermuxInstalled(this) -> "Termux belum terpasang — Hikari pakai otak lokal."
        !TermuxAgentBridge.hasRunCommandPermission(this) -> "Izin \"Jalankan perintah di Termux\" belum diberikan."
        else -> "AI Agent Termux siap (~/ai-agent)."
    }

    private fun testAi() {
        if (!TermuxAgentBridge.isTermuxInstalled(this)) {
            aiStatus?.text = "Termux belum terpasang."
            return
        }
        if (!TermuxAgentBridge.hasRunCommandPermission(this)) {
            startActivity(Intent(this, TermuxPermissionActivity::class.java))
            return
        }
        aiStatus?.text = "Menguji koneksi..."
        lifecycleScope.launch {
            aiStatus?.text = try {
                "OK: " + TermuxAgentBridge.ask(this@SettingsActivity, "Balas satu kalimat singkat: Halo dari Hikari.").take(160)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                "Gagal: ${e.message ?: e.javaClass.simpleName}"
            }
        }
    }

    // ---------------- Ingatan ----------------
    private fun renderMemory() {
        UiKit.section(body, "Yang Hikari ingat tentangmu")
        UiKit.text(body, "Disimpan hanya di HP ini. Bilang \"ingat ya, ...\" atau \"nama aku ...\" di chat.",
            caption = true)
        val name = UserMemory.userName(this)
        if (name.isNotBlank()) UiKit.row(body, R.drawable.ic_ui_heart, "Nama: $name", null)
        val facts = UserMemory.all(this)
        if (facts.isEmpty() && name.isBlank()) UiKit.text(body, "Belum ada.", caption = true)
        facts.asReversed().forEach { fact ->
            UiKit.row(body, null, fact.text, "Ketuk untuk hapus") {
                UserMemory.remove(this, fact.id)
                render()
            }
        }
        if (facts.isNotEmpty() || name.isNotBlank()) {
            UiKit.secondaryButton(body, "Lupakan semua") {
                confirm("Hapus semua yang Hikari ingat?") {
                    UserMemory.clear(this)
                    render()
                }
            }
        }
        UiKit.secondaryButton(body, "Hapus riwayat chat") {
            confirm("Hapus semua riwayat chat?") { ChatLog.clear(this) }
        }
    }

    // ---------------- Live ----------------
    private fun renderLive() {
        UiKit.section(body, "Bagikan Layar Live")
        val state = when (LiveScreenHub.state) {
            LiveScreenHub.State.OFF -> "Mati"
            LiveScreenHub.State.ACTIVE -> "Aktif — Hikari bisa melihat layarmu"
            LiveScreenHub.State.PAUSED -> "Dijeda"
            LiveScreenHub.State.BLOCKED -> "Aktif, tapi aplikasi sensitif sedang terbuka (dilewati)"
        }
        UiKit.text(body, "Status: $state • dipakai ${OverlayPrefs.getLiveUsageToday(this)}x hari ini", caption = true)
        if (LiveScreenHub.isOn) {
            UiKit.primaryButton(body, "Hentikan Live") {
                LiveScreenService.send(this, LiveScreenService.ACTION_STOP)
                body.postDelayed({ render() }, 400L)
            }
        } else {
            UiKit.primaryButton(body, "Mulai Live") {
                startActivity(Intent(this, LiveConsentActivity::class.java))
            }
        }
        UiKit.text(body, "Mode", caption = true)
        UiKit.choices(body, listOf(
            OverlayPrefs.LIVE_MODE_ASK to "Tanya saja — Hikari melihat hanya saat kamu bertanya",
            OverlayPrefs.LIVE_MODE_COMPANION to "Teman nonton — Hikari sesekali berkomentar"
        ), OverlayPrefs.getLiveMode(this)) { OverlayPrefs.setLiveMode(this, it) }
        UiKit.slider(body, 30, 300, OverlayPrefs.getLiveCommentGapSeconds(this),
            { "Jeda komentar minimal: $it detik" }) { OverlayPrefs.setLiveCommentGapSeconds(this, it) }
        if (OverlayPrefs.hasLiveConsent(this)) {
            UiKit.secondaryButton(body, "Cabut persetujuan Live") {
                OverlayPrefs.setLiveConsent(this, false)
                LiveScreenService.send(this, LiveScreenService.ACTION_STOP)
                body.postDelayed({ render() }, 400L)
            }
        }
    }

    // ---------------- Cuaca & tingkah ----------------
    private fun renderFun() {
        UiKit.section(body, "Cuaca & tingkah Hikari")
        val city = OverlayPrefs.getWeatherCity(this)
        UiKit.row(body, null, "Kota untuk cuaca: " + city.ifBlank { "belum diatur" },
            "Hanya nama kota yang dikirim ke Open-Meteo, bukan lokasi GPS") { askCity(city) }
        UiKit.text(body, "Usil (ciluk ba di tepi layar)", caption = true)
        UiKit.choices(body, listOf(
            OverlayPrefs.PRANK_OFF to "Jangan usil",
            OverlayPrefs.PRANK_RARE to "Kadang-kadang",
            OverlayPrefs.PRANK_OFTEN to "Sering"
        ), OverlayPrefs.getPrankMode(this)) { OverlayPrefs.setPrankMode(this, it) }
        UiKit.switchRow(body, "Ajak istirahat", "Diingatkan setelah layar menyala terus 1 jam",
            OverlayPrefs.isBreakReminderEnabled(this)) { OverlayPrefs.setBreakReminderEnabled(this, it) }
        UiKit.switchRow(body, "Joget kalau ada musik", "HP tidak bisa membedakan musik dan video, jadi Hikari juga joget saat video diputar",
            OverlayPrefs.isMusicDanceEnabled(this)) { OverlayPrefs.setMusicDanceEnabled(this, it) }
    }

    private fun askCity(current: String) {
        val input = android.widget.EditText(this).apply {
            setText(current)
            hint = "Contoh: Bandung"
            setSingleLine()
        }
        AlertDialog.Builder(this)
            .setTitle("Kota untuk cuaca")
            .setMessage("Kosongkan untuk mematikan cuaca.")
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                OverlayPrefs.setWeatherCity(this, input.text.toString())
                OverlayPrefs.setWeatherAsked(this)
                render()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // ---------------- Lainnya ----------------
    private fun renderOther() {
        UiKit.section(body, "Lainnya")
        UiKit.switchRow(body, "Sapaan harian", "Pagi, siang, dan malam Hikari menyapa sendiri",
            OverlayPrefs.isGreetingsEnabled(this)) { OverlayPrefs.setGreetingsEnabled(this, it) }
        UiKit.switchRow(body, "Tombol pinggir", "Garis kecil di tepi kanan: ketuk = chat, tahan = ngobrol Live",
            OverlayPrefs.isEdgeButtonEnabled(this)) {
            OverlayPrefs.setEdgeButtonEnabled(this, it)
            if (com.hikari.pocketcompanion.service.OverlayService.isRunning) {
                try {
                    startService(Intent(this, com.hikari.pocketcompanion.service.OverlayService::class.java)
                        .setAction(com.hikari.pocketcompanion.service.OverlayService.ACTION_REFRESH_EDGE))
                } catch (_: Exception) {}
            }
        }
        UiKit.switchRow(body, "Sela Hikari dengan suara", "Saat ngobrol Live, bicara untuk memotong Hikari (lebih bagus pakai earphone)",
            OverlayPrefs.isBargeInEnabled(this)) { OverlayPrefs.setBargeInEnabled(this, it) }
        UiKit.row(body, R.drawable.ic_ui_mic, "Layar obrolan suara", "Transkrip & mikrofon") {
            startActivity(Intent(this, VoiceActivity::class.java))
        }
    }

    private fun confirm(message: String, action: () -> Unit) {
        AlertDialog.Builder(this)
            .setMessage(message)
            .setPositiveButton("Ya") { _, _ -> action() }
            .setNegativeButton("Batal", null)
            .show()
    }

    override fun onDestroy() {
        voice?.shutdown()
        voice = null
        super.onDestroy()
    }
}
