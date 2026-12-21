package com.hikari.pocketcompanion.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.data.ChatLog
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Riwayat obrolan lengkap ala aplikasi chat: dikelompokkan per hari, ada jam, cari,
 * tombol Salin di tiap pesan, dan hapus riwayat (dengan konfirmasi). Data hanya di HP.
 */
class HistoryActivity : AppCompatActivity() {

    private lateinit var list: LinearLayout
    private var query = ""
    private val locale = Locale("id", "ID")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = UiKit.page(this, "Riwayat chat")
        UiKit.text(body, "Tersimpan hanya di HP ini (maks 2.000 pesan). Ketuk \"Salin\" untuk menyalin pesan.",
            caption = true)

        val search = EditText(this).apply {
            hint = "Cari obrolan..."
            setSingleLine()
            textSize = 15f
        }
        body.addView(search, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = UiKit.dp(this@HistoryActivity, 8) })
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty().trim()
                render()
            }
        })

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(list)

        UiKit.spacer(body, 16)
        UiKit.secondaryButton(body, "Hapus semua riwayat") {
            AlertDialog.Builder(this)
                .setTitle("Hapus semua riwayat chat?")
                .setMessage("Semua obrolan dengan Hikari di HP ini akan dihapus dan tidak bisa dikembalikan.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus") { _, _ ->
                    ChatLog.clear(this)
                    render()
                }
                .show()
        }
        render()
    }

    private fun render() {
        list.removeAllViews()
        val all = ChatLog.all(this)
        val entries = if (query.isBlank()) all else all.filter { it.text.contains(query, ignoreCase = true) }
        if (entries.isEmpty()) {
            UiKit.text(list, if (all.isEmpty()) "Belum ada obrolan." else "Tidak ada yang cocok dengan \"$query\".")
            return
        }
        var lastDay = ""
        for (e in entries) {
            val day = dayLabel(e.at)
            if (day != lastDay) {
                lastDay = day
                UiKit.section(list, day)
            }
            list.addView(bubble(e))
        }
    }

    private fun dayLabel(at: Long): String {
        if (at <= 0L) return "Lama"
        val cal = Calendar.getInstance()
        val today = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
        cal.add(Calendar.DAY_OF_YEAR, -1)
        val yesterday = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
        cal.timeInMillis = at
        val key = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
        return when (key) {
            today -> "Hari ini"
            yesterday -> "Kemarin"
            else -> SimpleDateFormat("EEEE, d MMM yyyy", locale).format(Date(at))
        }
    }

    private fun bubble(e: ChatLog.Entry): LinearLayout {
        val dp = { v: Int -> UiKit.dp(this, v) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (e.fromUser) Gravity.END else Gravity.START
            setPadding(0, dp(6), 0, 0)
        }
        box.addView(TextView(this).apply {
            text = e.text
            textSize = 15f
            setTextIsSelectable(true)
            setTextColor(ContextCompat.getColor(this@HistoryActivity, R.color.ui_text))
            setBackgroundResource(if (e.fromUser) R.drawable.bg_chip else R.drawable.bg_gemini_panel)
            if (!e.fromUser) setTextColor(0xFFFFFFFF.toInt())
            setPadding(dp(12), dp(8), dp(12), dp(8))
            maxWidth = (resources.displayMetrics.widthPixels * 0.8f).toInt()
        })
        val meta = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        meta.addView(TextView(this).apply {
            text = (if (e.fromUser) "Kamu" else "Hikari") +
                (if (e.at > 0) " • " + SimpleDateFormat("HH.mm", locale).format(Date(e.at)) else "")
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@HistoryActivity, R.color.ui_subtle))
            setPadding(dp(4), dp(2), dp(4), 0)
        })
        meta.addView(TextView(this).apply {
            text = "Salin"
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@HistoryActivity, R.color.ui_accent))
            setPadding(dp(10), dp(2), dp(10), dp(4))
            setOnClickListener {
                val cm = getSystemService(ClipboardManager::class.java)
                cm?.setPrimaryClip(ClipData.newPlainText("Hikari", e.text))
                Toast.makeText(this@HistoryActivity, "Disalin", Toast.LENGTH_SHORT).show()
            }
        })
        box.addView(meta)
        return box
    }
}
