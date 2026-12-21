package com.hikari.pocketcompanion.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import com.hikari.pocketcompanion.data.TermuxAgentBridge

/**
 * Aktivitas tanpa UI: meminta izin `com.termux.permission.RUN_COMMAND` saat runtime.
 *
 * Izin ini dangerous, jadi deklarasi di manifest saja tidak cukup. Bila pengguna
 * pernah memilih "Jangan tanya lagi", dibuka halaman Info Aplikasi supaya izin
 * bisa dinyalakan manual.
 */
class TermuxPermissionActivity : AppCompatActivity() {

    private val launcher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            Toast.makeText(this, "Hikari sekarang bisa memakai AI Termux ✨", Toast.LENGTH_SHORT).show()
        } else if (!ActivityCompat.shouldShowRequestPermissionRationale(
                this, TermuxAgentBridge.RUN_COMMAND_PERMISSION
            )
        ) {
            Toast.makeText(
                this,
                "Nyalakan izin \"Jalankan perintah di Termux\" di Info Aplikasi → Izin.",
                Toast.LENGTH_LONG
            ).show()
            openAppSettings()
        } else {
            Toast.makeText(this, "Tanpa izin ini Hikari pakai otak lokal saja.", Toast.LENGTH_LONG).show()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!TermuxAgentBridge.isTermuxInstalled(this)) {
            Toast.makeText(this, "Termux belum terpasang.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        if (TermuxAgentBridge.hasRunCommandPermission(this)) {
            finish()
            return
        }
        launcher.launch(TermuxAgentBridge.RUN_COMMAND_PERMISSION)
    }

    private fun openAppSettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.fromParts("package", packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
    }
}
