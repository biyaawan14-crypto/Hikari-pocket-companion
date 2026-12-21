package com.hikari.pocketcompanion.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.data.TermuxAgentBridge
import com.hikari.pocketcompanion.service.OverlayService
import com.hikari.pocketcompanion.util.PermissionHelper

/**
 * Layar utama: pengaturan, izin overlay, dan kontrol karakter.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var btnOverlayPermission: Button
    private lateinit var btnToggleCompanion: Button
    private lateinit var btnTermuxPermission: Button

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshStatus() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        btnOverlayPermission = findViewById(R.id.btnOverlayPermission)

        findViewById<Button>(R.id.btnOpenChat).setOnClickListener {
            launchOverlayChat(listen = false)
        }
        findViewById<Button>(R.id.btnOpenVoice).setOnClickListener {
            launchOverlayChat(listen = true)
        }
        findViewById<Button>(R.id.btnOpenScreenAwareness).setOnClickListener {
            startActivity(Intent(this, ScreenAwarenessActivity::class.java))
        }
        findViewById<Button>(R.id.btnOpenFood).setOnClickListener {
            startActivity(Intent(this, FoodActivity::class.java))
        }
        btnToggleCompanion = findViewById(R.id.btnToggleCompanion)
        btnTermuxPermission = findViewById(R.id.btnTermuxPermission)
        btnTermuxPermission.setOnClickListener {
            startActivity(Intent(this, TermuxPermissionActivity::class.java))
        }

        btnOverlayPermission.setOnClickListener {
            startActivity(PermissionHelper.overlaySettingsIntent(this))
        }

        btnToggleCompanion.setOnClickListener {
            if (!PermissionHelper.canDrawOverlays(this)) {
                statusText.text = "Status: izin overlay belum diberikan"
                startActivity(PermissionHelper.overlaySettingsIntent(this))
                return@setOnClickListener
            }

            ensureNotificationPermission()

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

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun refreshStatus() {
        val overlayGranted = PermissionHelper.canDrawOverlays(this)
        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true

        val termuxInstalled = TermuxAgentBridge.isTermuxInstalled(this)
        val termuxGranted = termuxInstalled && TermuxAgentBridge.hasRunCommandPermission(this)
        val mainStatus = when {
            !overlayGranted -> "Status: izin overlay belum diberikan"
            !notifGranted -> "Status: izin notifikasi belum diberikan"
            OverlayService.isRunning -> "Status: Hikari sedang aktif"
            else -> "Status: siap"
        }
        val aiStatus = when {
            !termuxInstalled -> "AI: Termux belum terpasang (pakai otak lokal)"
            !termuxGranted -> "AI: izin Termux belum diberikan (pakai otak lokal)"
            else -> "AI: AI Agent Termux siap"
        }
        statusText.text = "$mainStatus\n$aiStatus"
        btnTermuxPermission.visibility =
            if (termuxInstalled && !termuxGranted) android.view.View.VISIBLE else android.view.View.GONE
        btnToggleCompanion.isEnabled = overlayGranted
        btnToggleCompanion.text = if (OverlayService.isRunning) "Hentikan Companion" else "Mulai Companion"
    }

    /** Buka chat/voice langsung sebagai overlay; tidak membuka Activity percakapan. */
    private fun launchOverlayChat(listen: Boolean) {
        if (!PermissionHelper.canDrawOverlays(this)) {
            statusText.text = "Status: izin overlay belum diberikan"
            startActivity(PermissionHelper.overlaySettingsIntent(this))
            return
        }
        ensureNotificationPermission()
        val intent = Intent(this, OverlayService::class.java).apply {
            action = if (listen) OverlayService.ACTION_OPEN_VOICE else OverlayService.ACTION_OPEN_CHAT
        }
        ContextCompat.startForegroundService(this, intent)
        statusText.text = if (listen) "Status: voice chat overlay dibuka" else "Status: chat overlay dibuka"
        moveTaskToBack(true)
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
