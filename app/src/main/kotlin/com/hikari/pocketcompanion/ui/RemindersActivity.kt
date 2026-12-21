package com.hikari.pocketcompanion.ui

import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.data.ReminderParser
import com.hikari.pocketcompanion.data.ReminderStore

/** Daftar pengingat & alarm; tambah dengan kalimat biasa ("minum obat jam 8 malam"). */
class RemindersActivity : AppCompatActivity() {

    private lateinit var body: LinearLayout

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        body = UiKit.page(this, "Pengingat")
        UiKit.text(body, "Bisa juga lewat chat: \"ingetin aku minum obat jam 8 malam\" atau \"bangunin 30 menit lagi\".",
            caption = true)

        val am = getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && am?.canScheduleExactAlarms() == false) {
            val card = UiKit.card(body)
            UiKit.text(card, "Izinkan \"Alarm & pengingat\" supaya pengingat berbunyi tepat waktu.")
            UiKit.secondaryButton(card, "Buka izin") {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                } catch (_: Exception) {}
            }
        }

        UiKit.primaryButton(body, "Tambah pengingat") { showAddDialog() }

        val list = ReminderStore.all(this)
        UiKit.section(body, if (list.isEmpty()) "Belum ada pengingat" else "Akan datang")
        list.forEach { r ->
            UiKit.row(body, R.drawable.ic_ui_alarm, r.title, ReminderStore.formatTime(r.at)) {
                AlertDialog.Builder(this)
                    .setTitle(r.title)
                    .setMessage("Hapus pengingat ini?")
                    .setPositiveButton("Hapus") { _, _ ->
                        ReminderStore.remove(this, r.id)
                        render()
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            }
        }
    }

    private fun showAddDialog() {
        val input = EditText(this).apply {
            hint = "mis. minum obat jam 8 malam"
            setPadding(UiKit.dp(context, 20), UiKit.dp(context, 12), UiKit.dp(context, 20), UiKit.dp(context, 12))
        }
        AlertDialog.Builder(this)
            .setTitle("Pengingat baru")
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val text = input.text.toString().trim()
                val parsed = ReminderParser.parse("ingetin $text")
                if (parsed?.at == null) {
                    AlertDialog.Builder(this)
                        .setMessage("Aku belum nangkep waktunya. Tulis misalnya \"jam 7 pagi\" atau \"15 menit lagi\".")
                        .setPositiveButton("Oke", null)
                        .show()
                } else {
                    ReminderStore.add(this, parsed.title, parsed.at)
                    render()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }
}
