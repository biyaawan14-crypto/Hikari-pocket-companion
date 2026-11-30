package com.hikari.pocketcompanion.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.data.ForegroundAppDetector
import com.hikari.pocketcompanion.service.OverlayService
import com.hikari.pocketcompanion.service.ScreenCaptureService
import com.hikari.pocketcompanion.util.OverlayPrefs
import com.hikari.pocketcompanion.util.PermissionHelper

/**
 * Pengaturan Screen Awareness: izin konteks, daftar aplikasi yang diizinkan,
 * dan kontrol eksplisit untuk MediaProjection.
 */
class ScreenAwarenessActivity : AppCompatActivity() {

    private lateinit var detector: ForegroundAppDetector

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* status dienakkan di refresh() */ }

    private val usageSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refresh() }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            val intent = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCaptureService.EXTRA_DATA, result.data)
            }
            ContextCompat.startForegroundService(this, intent)
            toast(getString(R.string.screen_capture_started))
        } else {
            OverlayPrefs.setScreenCaptureActive(this, false)
            toast(getString(R.string.screen_capture_denied))
        }
        refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_screen_awareness)
        detector = ForegroundAppDetector(applicationContext)

        findViewById<Switch>(R.id.switchScreenAwareness).setOnCheckedChangeListener { _, checked ->
            OverlayPrefs.setScreenAwarenessEnabled(this, checked)
            if (checked && !OverlayService.isRunning &&
                PermissionHelper.canDrawOverlays(this)
            ) {
                val start = Intent(this, OverlayService::class.java).apply {
                    action = OverlayService.ACTION_START
                }
                ContextCompat.startForegroundService(this, start)
            }
            refresh()
        }

        findViewById<Switch>(R.id.switchVisualAnalysis).setOnCheckedChangeListener { _, checked ->
            OverlayPrefs.setScreenVisualEnabled(this, checked)
            if (!checked) stopCapture()
            refresh()
        }

        findViewById<Button>(R.id.btnUsageAccess).setOnClickListener {
            usageSettingsLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }

        findViewById<Button>(R.id.btnAllowCurrentApp).setOnClickListener {
            val app = detector.currentApp() ?: return@setOnClickListener
            OverlayPrefs.addAllowedApp(this, app.packageName)
            toast("${app.label} diizinkan")
            refresh()
        }

        findViewById<Button>(R.id.btnSaveAllowedApps).setOnClickListener {
            val packages = findViewById<EditText>(R.id.editAllowedApps).text.toString()
                .lines()
                .map { it.trim() }
                .filter { it.isNotBlank() }
            OverlayPrefs.setAllowedApps(this, packages)
            toast(getString(R.string.screen_saved))
            refresh()
        }

        findViewById<Button>(R.id.btnStartVisual).setOnClickListener {
            if (!OverlayPrefs.isScreenAwarenessEnabled(this)) {
                toast("Aktifkan kesadaran konteks dulu ya~")
                return@setOnClickListener
            }
            askVisualConsent()
        }

        findViewById<Button>(R.id.btnPauseVisual).setOnClickListener {
            if (!OverlayPrefs.isScreenCaptureActive(this)) {
                toast("Analisis visual belum dimulai.")
                return@setOnClickListener
            }
            val paused = !OverlayPrefs.isScreenCapturePaused(this)
            OverlayPrefs.setScreenCapturePaused(this, paused)
            val action = if (paused) ScreenCaptureService.ACTION_PAUSE else ScreenCaptureService.ACTION_RESUME
            val intent = Intent(this, ScreenCaptureService::class.java).apply { this.action = action }
            ContextCompat.startForegroundService(this, intent)
            toast(
                getString(
                    if (paused) R.string.screen_capture_paused
                    else R.string.screen_capture_resumed
                )
            )
            refresh()
        }

        findViewById<Button>(R.id.btnStopVisual).setOnClickListener {
            stopCapture()
            toast(getString(R.string.screen_capture_stopped))
            refresh()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun askVisualConsent() {
        AlertDialog.Builder(this)
            .setTitle(R.string.screen_consent_title)
            .setMessage(R.string.screen_consent_desc)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.screen_consent_ok) { _, _ ->
                ensureNotificationPermission()
                val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                projectionLauncher.launch(manager.createScreenCaptureIntent())
            }
            .show()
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

    private fun stopCapture() {
        OverlayPrefs.setScreenCaptureActive(this, false)
        OverlayPrefs.setScreenCapturePaused(this, false)
        val intent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_STOP
        }
        startService(intent)
    }

    private fun refresh() {
        val awareness = OverlayPrefs.isScreenAwarenessEnabled(this)
        val visual = OverlayPrefs.isScreenVisualEnabled(this)
        val active = OverlayPrefs.isScreenCaptureActive(this)
        val paused = OverlayPrefs.isScreenCapturePaused(this)

        findViewById<Switch>(R.id.switchScreenAwareness).isChecked = awareness
        findViewById<Switch>(R.id.switchVisualAnalysis).isChecked = visual

        findViewById<TextView>(R.id.textUsageStatus).text =
            if (detector.hasUsageAccess()) "Izin Usage Access: diberikan ✓"
            else "Izin Usage Access: belum diberikan"

        val app = detector.currentApp()
        findViewById<TextView>(R.id.textCurrentApp).text = app?.let {
            "Aplikasi depan: ${it.label} (${it.packageName}) • ${it.category.label}"
        } ?: "Aplikasi depan: belum terdeteksi"
        findViewById<Button>(R.id.btnAllowCurrentApp).isEnabled = app != null

        findViewById<EditText>(R.id.editAllowedApps).setText(
            OverlayPrefs.getAllowedApps(this).sorted().joinToString("\n")
        )

        findViewById<TextView>(R.id.textCaptureStatus).text = when {
            !active -> "Analisis visual: tidak aktif"
            paused -> "Analisis visual: dijeda"
            else -> "Analisis visual: aktif (label objek generik saja)"
        }
        findViewById<Button>(R.id.btnPauseVisual).text =
            getString(if (paused) R.string.screen_capture_resumed else R.string.screen_pause_visual)
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
