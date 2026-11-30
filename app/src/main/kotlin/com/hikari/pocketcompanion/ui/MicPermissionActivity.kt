package com.hikari.pocketcompanion.ui

import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.hikari.pocketcompanion.service.OverlayService

/**
 * Aktivitas tanpa UI: hanya meminta izin mikrofon saat tombol mic di overlay ditekan,
 * lalu meneruskan hasilnya ke OverlayService. Tidak membuka layar chat/voice terpisah.
 */
class MicPermissionActivity : AppCompatActivity() {

    private val micLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = if (granted) {
            OverlayService.ACTION_VOICE_START
        } else {
            OverlayService.ACTION_VOICE_PERMISSION_DENIED
        }
        val intent = Intent(this, OverlayService::class.java).apply { this.action = action }
        ContextCompat.startForegroundService(this, intent)
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
}
