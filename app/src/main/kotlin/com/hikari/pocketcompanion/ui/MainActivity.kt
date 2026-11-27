package com.hikari.pocketcompanion.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.service.OverlayService
import com.hikari.pocketcompanion.util.PermissionHelper

/**
 * Layar utama: pengaturan, izin overlay, dan kontrol karakter.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var btnOverlayPermission: Button
    private lateinit var btnToggleCompanion: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        btnOverlayPermission = findViewById(R.id.btnOverlayPermission)
        btnToggleCompanion = findViewById(R.id.btnToggleCompanion)

        btnOverlayPermission.setOnClickListener {
            startActivity(PermissionHelper.overlaySettingsIntent(this))
        }

        btnToggleCompanion.setOnClickListener {
            if (!PermissionHelper.canDrawOverlays(this)) {
                statusText.text = "Status: izin overlay belum diberikan"
                startActivity(PermissionHelper.overlaySettingsIntent(this))
                return@setOnClickListener
            }

            if (OverlayService.isRunning) {
                stopOverlayService()
            } else {
                startOverlayService()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val granted = PermissionHelper.canDrawOverlays(this)
        statusText.text = when {
            !granted -> "Status: izin overlay belum diberikan"
            OverlayService.isRunning -> "Status: Hikari sedang aktif"
            else -> "Status: izin overlay aktif"
        }
        btnToggleCompanion.isEnabled = granted
        btnToggleCompanion.text = if (OverlayService.isRunning) "Hentikan Companion" else "Mulai Companion"
    }

    private fun startOverlayService() {
        val intent = Intent(this, OverlayService::class.java).apply {
            action = OverlayService.ACTION_START
        }
        startForegroundService(intent)
        statusText.text = "Status: companion diminta mulai"
        btnToggleCompanion.text = "Hentikan Companion"
    }

    private fun stopOverlayService() {
        val intent = Intent(this, OverlayService::class.java).apply {
            action = OverlayService.ACTION_STOP
        }
        startService(intent)
        statusText.text = "Status: companion dihentikan"
        btnToggleCompanion.text = "Mulai Companion"
    }
}
