package com.hikari.pocketcompanion.util

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.service.OverlayService
import com.hikari.pocketcompanion.service.ScreenCaptureService
import com.hikari.pocketcompanion.ui.MainActivity
import com.hikari.pocketcompanion.ui.ScreenAwarenessActivity

object NotificationHelper {
    const val CHANNEL_ID = "hikari_overlay_channel"
    private const val CHANNEL_NAME = "Hikari Overlay"
    private const val NOTIFICATION_ID = 1001
    private const val SCREEN_CAPTURE_NOTIFICATION_ID = 1002

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menjaga Hikari tetap aktif di layar"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun buildOverlayNotification(context: Context): Notification {
        ensureChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, OverlayService::class.java).apply {
            action = OverlayService.ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            context,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Hikari aktif")
            .setContentText("Sentuh untuk membuka pengaturan Hikari")
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, "Hentikan", stopPending)
            .build()
    }

    fun notificationId(): Int = NOTIFICATION_ID

    fun screenCaptureNotificationId(): Int = SCREEN_CAPTURE_NOTIFICATION_ID

    fun buildScreenCaptureNotification(context: Context, paused: Boolean): Notification {
        ensureChannel(context)

        val openIntent = Intent(context, ScreenAwarenessActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            2,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val controlAction = if (paused) ScreenCaptureService.ACTION_RESUME else ScreenCaptureService.ACTION_PAUSE
        val controlLabel = if (paused) "Lanjutkan" else "Jeda"
        val controlIntent = Intent(context, ScreenCaptureService::class.java).apply {
            action = controlAction
        }
        val controlPending = PendingIntent.getService(
            context,
            3,
            controlIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            context,
            4,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(if (paused) "Analisis layar dijeda" else "Analisis layar aktif")
            .setContentText(
                if (paused) "Hikari tidak mengambil frame layar saat dijeda."
                else "Hanya label objek generik yang dianalisis, tidak ada yang disimpan."
            )
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, controlLabel, controlPending)
            .addAction(0, "Hentikan", stopPending)
            .build()
    }
}
