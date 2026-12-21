package com.hikari.pocketcompanion.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.data.TermuxAgentBridge
import com.hikari.pocketcompanion.data.UserMemory
import com.hikari.pocketcompanion.model.CharacterMood
import com.hikari.pocketcompanion.service.LiveScreenHub
import com.hikari.pocketcompanion.service.OverlayService
import com.hikari.pocketcompanion.util.OverlayPrefs
import com.hikari.pocketcompanion.util.PermissionHelper

/**
 * Layar utama minimalis: avatar + status, kartu izin (hanya saat perlu),
 * satu tombol utama, dan daftar menu.
 */
class MainActivity : AppCompatActivity() {

    companion object {
        /** Dikirim widget: "chat", "voice", atau "toggle". */
        const val EXTRA_WIDGET_ACTION = "extra_widget_action"
    }

    private lateinit var body: LinearLayout
    private lateinit var statusLine: TextView
    private lateinit var aiLine: TextView
    private lateinit var permissionBox: LinearLayout
    private lateinit var mainButton: MaterialButton
    private var liveRow: UiKit.Row? = null

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshStatus() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build()
        handleWidgetAction(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleWidgetAction(intent)
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun build() {
        body = UiKit.page(this, "", showBack = false)

        // Crash terakhir (dicatat HikariApp): tampilkan supaya bisa disalin & dilaporkan.
        com.hikari.pocketcompanion.HikariApp.lastCrash(this)?.let { crash ->
            val card = UiKit.card(body)
            UiKit.text(card, "Hikari sempat tertutup paksa. Salin catatan ini dan kirim ke pengembang:")
            UiKit.text(card, crash.lines().take(14).joinToString("\n"), caption = true)
            UiKit.secondaryButton(card, "Salin catatan crash") {
                getSystemService(android.content.ClipboardManager::class.java)
                    ?.setPrimaryClip(android.content.ClipData.newPlainText("Hikari crash", crash))
                android.widget.Toast.makeText(this, "Disalin", android.widget.Toast.LENGTH_SHORT).show()
            }
            UiKit.secondaryButton(card, "Tutup catatan") {
                com.hikari.pocketcompanion.HikariApp.clearCrash(this)
                build()
            }
        }

        // Kepala: avatar bulat + nama + status.
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, UiKit.dp(context, 8), 0, UiKit.dp(context, 8))
        }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.hikaripocket)
            setBackgroundResource(R.drawable.bg_avatar)
            clipToOutline = true
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Hikari"
        }, LinearLayout.LayoutParams(UiKit.dp(this, 112), UiKit.dp(this, 112)))
        header.addView(TextView(this).apply {
            text = "Hikari"
            textSize = 26f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(ContextCompat.getColor(context, R.color.ui_text))
            gravity = Gravity.CENTER
            setPadding(0, UiKit.dp(context, 12), 0, 0)
        })
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, UiKit.dp(context, 4), 0, 0)
        }
        statusRow.addView(View(this).apply { setBackgroundResource(R.drawable.bg_dot) },
            LinearLayout.LayoutParams(UiKit.dp(this, 8), UiKit.dp(this, 8)).apply { marginEnd = UiKit.dp(this@MainActivity, 8) })
        statusLine = TextView(this).apply {
            textSize = 14f
            setTextColor(ContextCompat.getColor(context, R.color.ui_subtle))
        }
        statusRow.addView(statusLine)
        header.addView(statusRow)
        aiLine = TextView(this).apply {
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(context, R.color.ui_subtle))
            setPadding(0, UiKit.dp(context, 2), 0, 0)
        }
        header.addView(aiLine)
        body.addView(header)

        permissionBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(permissionBox)

        mainButton = UiKit.primaryButton(body, "Mulai Hikari") { toggleCompanion() }

        UiKit.section(body, "Ngobrol")
        UiKit.row(body, R.drawable.ic_ui_chat, "Chat", "Ketik ke Hikari di atas layar") { launchOverlay(OverlayService.ACTION_OPEN_CHAT) }
        UiKit.row(body, R.drawable.ic_ui_mic, "Ngobrol Live", "Ngobrol suara terus, bisa disela") { launchOverlay(OverlayService.ACTION_CONVERSATION) }
        liveRow = UiKit.row(body, R.drawable.ic_ui_screen, "Bagikan Layar Live", "Hikari ikut melihat layarmu") {
            startActivity(Intent(this, LiveConsentActivity::class.java))
        }

        UiKit.section(body, "Bersama Hikari")
        UiKit.row(body, R.drawable.ic_ui_chat, "Riwayat chat", "Baca ulang & salin obrolan dengan Hikari") {
            startActivity(Intent(this, HistoryActivity::class.java))
        }
        UiKit.row(body, R.drawable.ic_ui_alarm, "Pengingat", "Alarm & pengingat dari Hikari") {
            startActivity(Intent(this, RemindersActivity::class.java))
        }
        UiKit.row(body, R.drawable.ic_ui_game, "Main game", "Suit, tebak angka, kuis") {
            startActivity(Intent(this, MiniGameActivity::class.java))
        }
        UiKit.row(body, R.drawable.ic_ui_star, "Lemari", "Baju & aksesori Hikari") {
            startActivity(Intent(this, WardrobeActivity::class.java))
        }
        UiKit.row(body, R.drawable.ic_ui_food, "Beri makan", "Foto makanan atau pilih menu") {
            startActivity(Intent(this, FoodActivity::class.java))
        }

        UiKit.section(body, "Lainnya")
        UiKit.row(body, R.drawable.ic_ui_tune, "Pengaturan", "Suara, AI, ingatan, Live") {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    private fun refreshStatus() {
        val overlayGranted = PermissionHelper.canDrawOverlays(this)
        val notifGranted = notificationsGranted()
        val termuxInstalled = TermuxAgentBridge.isTermuxInstalled(this)
        val termuxGranted = termuxInstalled && TermuxAgentBridge.hasRunCommandPermission(this)

        val stats = OverlayPrefs.getStats(this)
        val mood = when (stats.dominantMood()) {
            CharacterMood.HUNGRY -> "lapar"
            CharacterMood.BORED -> "bosan"
            CharacterMood.SLEEPY -> "ngantuk"
            CharacterMood.PLAYFUL -> "semangat"
            CharacterMood.HAPPY -> "senang"
            else -> "santai"
        }
        val name = UserMemory.userName(this)
        statusLine.text = buildString {
            append(if (OverlayService.isRunning) "Aktif" else "Istirahat")
            append(" • lagi $mood • ♥ ${stats.affection}%")
        }
        aiLine.text = when {
            termuxGranted -> if (name.isNotBlank()) "Otak AI siap, halo $name~" else "Otak AI Termux siap"
            else -> "Otak lokal (offline)"
        }

        permissionBox.removeAllViews()
        if (!overlayGranted) {
            permissionCard("Izinkan tampil di atas aplikasi lain", "Supaya Hikari bisa menemanimu di layar.", "Beri izin") {
                startActivity(PermissionHelper.overlaySettingsIntent(this))
            }
        }
        if (!notifGranted) {
            permissionCard("Izinkan notifikasi", "Untuk pengingat dan status Hikari.", "Izinkan") {
                ensureNotificationPermission()
            }
        }
        if (termuxInstalled && !termuxGranted) {
            permissionCard("Sambungkan otak AI Termux", "Izinkan Hikari menjalankan AI Agent di Termux.", "Sambungkan") {
                startActivity(Intent(this, TermuxPermissionActivity::class.java))
            }
        }

        mainButton.isEnabled = overlayGranted
        mainButton.text = if (OverlayService.isRunning) "Istirahatkan Hikari" else "Mulai Hikari"
        liveRow?.let {
            UiKit.setSubtitle(it, if (LiveScreenHub.isOn) "Sedang aktif • ketuk untuk pengaturan" else "Hikari ikut melihat layarmu")
            it.root.setOnClickListener {
                startActivity(Intent(this,
                    if (LiveScreenHub.isOn) SettingsActivity::class.java else LiveConsentActivity::class.java))
            }
        }
    }

    private fun permissionCard(title: String, message: String, action: String, onClick: () -> Unit) {
        val card = UiKit.card(permissionBox)
        card.addView(TextView(this).apply {
            text = title
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(ContextCompat.getColor(context, R.color.ui_text))
        })
        UiKit.text(card, message, caption = true)
        UiKit.secondaryButton(card, action, onClick)
    }

    private fun notificationsGranted(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun ensureNotificationPermission() {
        if (!notificationsGranted()) notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun toggleCompanion() {
        if (!PermissionHelper.canDrawOverlays(this)) {
            startActivity(PermissionHelper.overlaySettingsIntent(this))
            return
        }
        ensureNotificationPermission()
        if (OverlayService.isRunning) {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_STOP))
        } else {
            ContextCompat.startForegroundService(this,
                Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_START))
        }
        body.postDelayed({ refreshStatus() }, 500L)
    }

    /** Buka chat/voice langsung sebagai overlay; tidak membuka Activity percakapan. */
    private fun launchOverlay(action: String) {
        if (!PermissionHelper.canDrawOverlays(this)) {
            startActivity(PermissionHelper.overlaySettingsIntent(this))
            return
        }
        ensureNotificationPermission()
        ContextCompat.startForegroundService(this, Intent(this, OverlayService::class.java).setAction(action))
        moveTaskToBack(true)
    }

    private fun handleWidgetAction(intent: Intent?) {
        val action = intent?.getStringExtra(EXTRA_WIDGET_ACTION) ?: return
        intent.removeExtra(EXTRA_WIDGET_ACTION)
        when (action) {
            "chat" -> launchOverlay(OverlayService.ACTION_OPEN_CHAT)
            "voice" -> launchOverlay(OverlayService.ACTION_CONVERSATION)
            "toggle" -> toggleCompanion()
        }
    }
}
