package com.hikari.pocketcompanion.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.service.OverlayService
import com.hikari.pocketcompanion.ui.MainActivity
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Pengingat & alarm Hikari. Disimpan lokal, dijadwalkan lewat AlarmManager. */
object ReminderStore {
    private const val PREFS = "hikari_reminders"
    private const val KEY = "items"
    const val CHANNEL_ID = "hikari_reminder_channel"

    data class Reminder(val id: Long, val title: String, val at: Long)

    fun all(context: Context): List<Reminder> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]").orEmpty()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                Reminder(o.optLong("id"), o.optString("title"), o.optLong("at"))
            }.sortedBy { it.at }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun save(context: Context, list: List<Reminder>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("title", it.title).put("at", it.at)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    fun add(context: Context, title: String, at: Long): Reminder {
        val reminder = Reminder(System.currentTimeMillis(), title.take(80), at)
        save(context, all(context) + reminder)
        schedule(context, reminder)
        return reminder
    }

    fun remove(context: Context, id: Long) {
        all(context).firstOrNull { it.id == id }?.let { cancel(context, it) }
        save(context, all(context).filterNot { it.id == id })
    }

    fun clear(context: Context) {
        all(context).forEach { cancel(context, it) }
        save(context, emptyList())
    }

    /** Dipanggil setelah HP menyala ulang: jadwalkan lagi, buang yang sudah lewat jauh. */
    fun rescheduleAll(context: Context) {
        val now = System.currentTimeMillis()
        val keep = all(context).filter { it.at > now - 60_000L }
        save(context, keep)
        keep.forEach { schedule(context, it) }
    }

    private fun requestCode(r: Reminder): Int = (r.id % Int.MAX_VALUE).toInt()

    private fun pendingIntent(context: Context, r: Reminder): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(ReminderReceiver.EXTRA_ID, r.id)
            putExtra(ReminderReceiver.EXTRA_TITLE, r.title)
        }
        return PendingIntent.getBroadcast(
            context, requestCode(r), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun schedule(context: Context, r: Reminder) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pendingIntent(context, r)
        val at = r.at.coerceAtLeast(System.currentTimeMillis() + 1_000L)
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun cancel(context: Context, r: Reminder) {
        try {
            context.getSystemService(AlarmManager::class.java)?.cancel(pendingIntent(context, r))
        } catch (_: Exception) {}
    }

    fun formatTime(at: Long): String {
        val now = Calendar.getInstance()
        val cal = Calendar.getInstance().apply { timeInMillis = at }
        val time = SimpleDateFormat("HH.mm", Locale("id", "ID")).format(Date(at))
        return when {
            sameDay(now, cal) -> "hari ini jam $time"
            sameDay(now.apply { add(Calendar.DAY_OF_YEAR, 1) }, cal) -> "besok jam $time"
            else -> SimpleDateFormat("d MMM 'jam' HH.mm", Locale("id", "ID")).format(Date(at))
        }
    }

    private fun sameDay(a: Calendar, b: Calendar) =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Pengingat Hikari", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Pengingat dan alarm yang kamu minta ke Hikari"
            }
        )
    }
}

class ReminderReceiver : BroadcastReceiver() {
    companion object {
        const val EXTRA_ID = "reminder_id"
        const val EXTRA_TITLE = "reminder_title"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Pengingat dari Hikari" }
        if (id >= 0) ReminderStore.remove(context, id)

        ReminderStore.ensureChannel(context)
        val open = PendingIntent.getActivity(
            context, 7,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, ReminderStore.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Hikari mengingatkan")
            .setContentText(title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(title))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            context.getSystemService(NotificationManager::class.java)
                ?.notify((id % 100_000).toInt() + 5_000, notification)
        } catch (_: SecurityException) {
            // Izin notifikasi ditolak: tetap coba lewat overlay di bawah.
        }

        if (OverlayService.isRunning) {
            try {
                context.startService(Intent(context, OverlayService::class.java).apply {
                    action = OverlayService.ACTION_REMINDER
                    putExtra(OverlayService.EXTRA_REMINDER_TITLE, title)
                })
            } catch (_: Exception) {}
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == "android.intent.action.MY_PACKAGE_REPLACED"
        ) {
            ReminderStore.rescheduleAll(context)
        }
    }
}

/** Mengurai kalimat seperti "ingetin aku minum obat jam 8 malam" atau "bangunin 30 menit lagi". */
object ReminderParser {
    private val TRIGGER = Regex(
        "\\b(ingetin|ingatin|ingatkan|ingetkan|bangunin|bangunkan|alarm|reminder|remind)\\b",
        RegexOption.IGNORE_CASE
    )
    private val RELATIVE = Regex(
        "(?:dalam\\s+)?(\\d{1,3})\\s*(menit|mnt|jam)\\s*(?:lagi|dari sekarang)|dalam\\s+(\\d{1,3})\\s*(menit|mnt|jam)",
        RegexOption.IGNORE_CASE
    )
    private val ABSOLUTE = Regex(
        "(?:jam|pukul|pkl)\\s*(\\d{1,2})(?:[.:](\\d{2}))?(?:\\s*(pagi|siang|sore|malam|subuh))?",
        RegexOption.IGNORE_CASE
    )
    private val CLOCK = Regex("\\b(\\d{1,2})[.:](\\d{2})\\b(?:\\s*(pagi|siang|sore|malam|subuh))?", RegexOption.IGNORE_CASE)
    private val FILLER = Regex(
        "\\b(tolong|hikari|aku|saya|ya|dong|deh|nanti|untuk|buat|biar|supaya|agar|besok|lagi|kalau|kalo|pas)\\b",
        RegexOption.IGNORE_CASE
    )

    data class Parsed(val title: String, val at: Long?)

    fun isRequest(text: String): Boolean = TRIGGER.containsMatchIn(text)

    fun parse(text: String, now: Long = System.currentTimeMillis()): Parsed? {
        val trigger = TRIGGER.find(text) ?: return null
        val wake = trigger.value.lowercase().startsWith("bangun")
        var rest = text.substring(trigger.range.last + 1)
        val at = parseTime(rest, now)
        rest = rest.replace(RELATIVE, " ").replace(ABSOLUTE, " ").replace(CLOCK, " ")
        var title = rest.replace(FILLER, " ").replace(Regex("[,.!?~]+"), " ")
            .replace(Regex("\\s+"), " ").trim()
        if (title.isBlank()) title = if (wake) "Bangun~ waktunya bangun!" else "Pengingat dari Hikari"
        else title = title.replaceFirstChar { it.uppercase() }
        return Parsed(title, at)
    }

    /** Cari waktu di [text]; null bila tidak ada keterangan waktu. */
    fun parseTime(text: String, now: Long = System.currentTimeMillis()): Long? {
        val lower = text.lowercase()
        RELATIVE.find(lower)?.let { m ->
            val amount = (m.groupValues[1].ifBlank { m.groupValues[3] }).toIntOrNull() ?: return null
            val unit = m.groupValues[2].ifBlank { m.groupValues[4] }
            val ms = if (unit.startsWith("jam")) amount * 3_600_000L else amount * 60_000L
            return now + ms.coerceAtLeast(60_000L)
        }
        val m = ABSOLUTE.find(lower) ?: CLOCK.find(lower) ?: return null
        var hour = m.groupValues[1].toIntOrNull() ?: return null
        val minute = m.groupValues[2].toIntOrNull() ?: 0
        val part = m.groupValues[3]
        if (hour > 23 || minute > 59) return null
        when (part) {
            "siang" -> if (hour in 1..10) hour += 12
            "sore", "malam" -> if (hour in 1..11) hour += 12 else if (hour == 12 && part == "malam") hour = 0
            "pagi", "subuh" -> if (hour == 12) hour = 0
        }
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (lower.contains("besok")) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
            return cal.timeInMillis
        }
        if (cal.timeInMillis <= now) {
            // "jam 5" saat sudah jam 14.00 -> maksudnya jam 17.00.
            if (part.isBlank() && hour in 1..11) {
                cal.add(Calendar.HOUR_OF_DAY, 12)
                if (cal.timeInMillis > now) return cal.timeInMillis
                cal.add(Calendar.HOUR_OF_DAY, -12)
            }
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }
}
