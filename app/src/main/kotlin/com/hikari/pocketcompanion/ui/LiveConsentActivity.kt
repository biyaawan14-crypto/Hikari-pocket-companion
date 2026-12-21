package com.hikari.pocketcompanion.ui

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.hikari.pocketcompanion.data.ForegroundAppDetector
import com.hikari.pocketcompanion.data.TermuxAgentBridge
import com.hikari.pocketcompanion.service.LiveScreenService
import com.hikari.pocketcompanion.util.OverlayPrefs

/**
 * Pintu masuk "Bagikan Layar Live" (tanpa tampilan sendiri):
 * 1. Persetujuan khusus Live (sekali, bisa dicabut di Pengaturan).
 * 2. Akses penggunaan aplikasi — wajib, supaya aplikasi sensitif bisa dilewati.
 * 3. Dialog sistem Android untuk merekam layar.
 */
class LiveConsentActivity : AppCompatActivity() {

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val intent = Intent(this, LiveScreenService::class.java).apply {
                action = LiveScreenService.ACTION_START
                putExtra(LiveScreenService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(LiveScreenService.EXTRA_DATA, data)
            }
            ContextCompat.startForegroundService(this, intent)
        }
        finish()
    }

    private var waitingUsageAccess = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) next()
    }

    override fun onResume() {
        super.onResume()
        if (waitingUsageAccess) {
            waitingUsageAccess = false
            next()
        }
    }

    private fun next() {
        if (!TermuxAgentBridge.isReady(this)) {
            AlertDialog.Builder(this)
                .setTitle("Live butuh AI Termux")
                .setMessage("Bagikan Layar Live memakai AI vision lewat Termux. Pastikan Termux terpasang, " +
                    "izin \"Jalankan perintah di Termux\" diberikan, dan script hikari-vision.sh sudah dipasang.")
                .setPositiveButton("Oke") { _, _ -> finish() }
                .setOnCancelListener { finish() }
                .show()
            return
        }
        if (!OverlayPrefs.hasLiveConsent(this)) {
            AlertDialog.Builder(this)
                .setTitle("Bagikan Layar Live")
                .setMessage(
                    "Hikari akan bisa melihat layarmu dan mengobrol tentang apa yang kamu lihat.\n\n" +
                        "• Gambar layar dikirim ke AI vision (lewat Termux & provider AI-mu) hanya saat kamu " +
                        "bertanya, atau di mode Teman nonton.\n" +
                        "• Aplikasi bank, dompet digital, password, dan chat pribadi otomatis dilewati.\n" +
                        "• Gambar tidak disimpan di HP.\n" +
                        "• Live berhenti sendiri saat layar mati atau 10 menit tidak dipakai.\n" +
                        "• Bisa dijeda/dihentikan kapan saja dari notifikasi atau bilang \"stop live\"."
                )
                .setPositiveButton("Setuju") { _, _ ->
                    OverlayPrefs.setLiveConsent(this, true)
                    next()
                }
                .setNegativeButton("Batal") { _, _ -> finish() }
                .setOnCancelListener { finish() }
                .show()
            return
        }
        if (!ForegroundAppDetector(applicationContext).hasUsageAccess()) {
            AlertDialog.Builder(this)
                .setTitle("Satu izin lagi")
                .setMessage("Aktifkan \"Akses penggunaan\" untuk Hikari supaya Hikari tahu aplikasi mana yang " +
                    "sedang terbuka dan bisa melewati aplikasi sensitif (bank, password, chat).")
                .setPositiveButton("Buka pengaturan") { _, _ ->
                    waitingUsageAccess = true
                    try {
                        startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                    } catch (_: Exception) {
                        finish()
                    }
                }
                .setNegativeButton("Batal") { _, _ -> finish() }
                .setOnCancelListener { finish() }
                .show()
            return
        }
        val manager = getSystemService(MediaProjectionManager::class.java)
        try {
            projectionLauncher.launch(manager.createScreenCaptureIntent())
        } catch (_: Exception) {
            finish()
        }
    }
}
