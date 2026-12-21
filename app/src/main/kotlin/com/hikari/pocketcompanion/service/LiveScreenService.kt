package com.hikari.pocketcompanion.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.hikari.pocketcompanion.model.ScreenCategory
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.data.ForegroundAppDetector
import com.hikari.pocketcompanion.util.OverlayPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max

/**
 * Status "Bagikan Layar Live" yang dibagi antara service dan overlay.
 * Frame terakhir hanya ada di memori (tidak pernah ditulis ke file).
 */
object LiveScreenHub {
    enum class State { OFF, ACTIVE, PAUSED, BLOCKED }

    @Volatile var state: State = State.OFF
    @Volatile var currentLabel: String? = null
    @Volatile var currentPackage: String? = null

    @Volatile private var latestJpeg: ByteArray? = null
    @Volatile private var latestAt = 0L

    val isOn: Boolean get() = state != State.OFF

    /**
     * Posisi jendela Hikari sendiri (karakter, bar chat, HUD) di layar, dalam piksel layar.
     * Area ini ditutup abu-abu di setiap frame supaya AI tidak "melihat" Hikari sendiri.
     * Dipasang OverlayService; dipanggil di thread utama.
     */
    @Volatile var maskProvider: (() -> List<android.graphics.Rect>)? = null

    fun publish(jpeg: ByteArray) {
        latestJpeg = jpeg
        latestAt = System.currentTimeMillis()
    }

    /** Frame terbaru bila cukup segar dan aplikasi depan tidak sensitif. */
    fun latestFrame(maxAgeMs: Long = 8_000L): ByteArray? {
        if (state != State.ACTIVE) return null
        if (System.currentTimeMillis() - latestAt > maxAgeMs) return null
        return latestJpeg
    }

    /** Layar tidak berubah (Android tidak mengirim frame baru): frame lama masih berlaku. */
    fun touch() {
        if (latestJpeg != null) latestAt = System.currentTimeMillis()
    }

    fun clearFrame() {
        latestJpeg = null
        latestAt = 0L
    }
}

/**
 * Foreground service untuk Bagikan Layar Live.
 *
 * Aktif hanya setelah persetujuan khusus Live + dialog sistem MediaProjection.
 * Ambil satu frame tiap beberapa detik, kecilkan ke maks 720px, simpan JPEG di memori.
 * Gambar baru dikirim ke AI (lewat Termux) saat User bertanya, atau di mode
 * "Teman nonton" saat layar berubah — dengan jeda yang diatur User.
 * Aplikasi sensitif (bank, dompet, password, chat pribadi, dsb) & aplikasi yang
 * diblokir User tidak pernah ditangkap. Mati sendiri bila layar mati atau
 * 10 menit tanpa interaksi.
 */
class LiveScreenService : Service() {

    companion object {
        const val ACTION_START = "com.hikari.pocketcompanion.action.LIVE_START"
        const val ACTION_PAUSE = "com.hikari.pocketcompanion.action.LIVE_PAUSE"
        const val ACTION_RESUME = "com.hikari.pocketcompanion.action.LIVE_RESUME"
        const val ACTION_STOP = "com.hikari.pocketcompanion.action.LIVE_STOP"
        const val EXTRA_RESULT_CODE = "extra_live_result_code"
        const val EXTRA_DATA = "extra_live_data"

        private const val TAG = "HikariLive"
        private const val CHANNEL_ID = "hikari_live_channel"
        private const val NOTIFICATION_ID = 1003
        private const val FRAME_INTERVAL_MS = 3_000L
        // Gambar dikirim lewat intent RUN_COMMAND (batas Binder ~1 MB, string jadi 2x):
        // jaga JPEG tetap kecil supaya Termux tidak menolak.
        private const val MAX_DIMENSION = 640
        private const val MAX_JPEG_BYTES = 70_000
        private const val IDLE_STOP_MS = 10 * 60_000L
        private const val MASK_COLOR = 0xFF808080.toInt()

        /** Dipanggil overlay setiap User berinteraksi, supaya Live tidak mati sendiri. */
        @Volatile var lastInteractionAt = 0L

        fun send(context: Context, action: String) {
            try {
                context.startService(Intent(context, LiveScreenService::class.java).setAction(action))
            } catch (_: Exception) {}
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val detector by lazy { ForegroundAppDetector(applicationContext) }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var loopJob: Job? = null
    private var paused = false
    private var stopping = false
    private var lastSignature: IntArray? = null
    private var lastCommentAt = 0L
    private var width = 0
    private var height = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForegroundLive()
                startProjection(intent)
            }
            ACTION_PAUSE -> if (projection == null) stopSelf() else setPaused(true)
            ACTION_RESUME -> if (projection == null) stopSelf() else setPaused(false)
            ACTION_STOP -> {
                cleanup(stopProjection = true)
                stopSelf()
            }
            else -> if (projection == null) {
                cleanup(stopProjection = false)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startProjection(intent: Intent) {
        if (projection != null) {
            setPaused(false)
            return
        }
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_DATA)
        }
        if (data == null) {
            cleanup(stopProjection = false)
            stopSelf()
            return
        }
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val mp = try {
            manager.getMediaProjection(resultCode, data)
        } catch (e: Exception) {
            Log.w(TAG, "Gagal MediaProjection: ${e.message}")
            null
        }
        if (mp == null) {
            cleanup(stopProjection = false)
            stopSelf()
            return
        }
        projection = mp
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                scope.launch {
                    if (!stopping) {
                        cleanup(stopProjection = false)
                        stopSelf()
                    }
                }
            }
        }, mainHandler)

        // Android 14 hanya mengizinkan SATU virtual display per token: buat sekali, simpan.
        createDisplay()
        lastInteractionAt = System.currentTimeMillis()
        LiveScreenHub.state = LiveScreenHub.State.ACTIVE
        notifyOverlay()
        startLoop()
    }

    private fun createDisplay() {
        val mp = projection ?: return
        val metrics = resources.displayMetrics
        val scale = (MAX_DIMENSION.toFloat() / max(metrics.widthPixels, metrics.heightPixels)).coerceAtMost(1f)
        width = (metrics.widthPixels * scale).toInt().coerceAtLeast(1)
        height = (metrics.heightPixels * scale).toInt().coerceAtLeast(1)
        try {
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            virtualDisplay = mp.createVirtualDisplay(
                "HikariLive", width, height, metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface, null, mainHandler
            )
            imageReader = reader
        } catch (e: Exception) {
            Log.w(TAG, "Gagal virtual display: ${e.message}")
            cleanup(stopProjection = true)
            stopSelf()
        }
    }

    private fun startLoop() {
        loopJob?.cancel()
        loopJob = scope.launch {
            while (isActive) {
                delay(FRAME_INTERVAL_MS)
                val now = System.currentTimeMillis()
                val power = getSystemService(PowerManager::class.java)
                if (power?.isInteractive != true || now - lastInteractionAt > IDLE_STOP_MS) {
                    // Layar mati atau lama tidak dipakai: berhenti demi privasi & baterai.
                    cleanup(stopProjection = true)
                    stopSelf()
                    break
                }
                if (paused) continue
                captureOnce(now)
            }
        }
    }

    private suspend fun captureOnce(now: Long) {
        val app = try { detector.currentApp() } catch (_: Exception) { null }
        val blocked = app != null && (
            detector.isSensitive(app.packageName) ||
                OverlayPrefs.getLiveBlockedApps(this).contains(app.packageName)
            )
        if (blocked) {
            if (LiveScreenHub.state != LiveScreenHub.State.BLOCKED) {
                LiveScreenHub.state = LiveScreenHub.State.BLOCKED
                LiveScreenHub.clearFrame()
                notifyOverlay()
            }
            drainImage()
            return
        }
        if (LiveScreenHub.state == LiveScreenHub.State.BLOCKED) {
            LiveScreenHub.state = LiveScreenHub.State.ACTIVE
            notifyOverlay()
        }
        LiveScreenHub.currentLabel = app?.label
        LiveScreenHub.currentPackage = app?.packageName

        val isVideo = app?.category == ScreenCategory.VIDEO
        // Sedang nonton video bersama Hikari: jangan anggap "lama tidak dipakai".
        if (isVideo) lastInteractionAt = now

        val image = try { imageReader?.acquireLatestImage() } catch (_: Exception) { null }
        if (image == null) {
            LiveScreenHub.touch()
            return
        }
        val masks = try { LiveScreenHub.maskProvider?.invoke().orEmpty() } catch (_: Exception) { emptyList() }
        val screenW = resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(1)
        val result = try {
            withContext(Dispatchers.Default) { encode(image, masks, screenW, screenH) }
        } catch (e: Exception) {
            Log.w(TAG, "Frame dilewati: ${e.message}")
            null
        } finally {
            try { image.close() } catch (_: Exception) {}
        }
        val (jpeg, signature) = result ?: return
        LiveScreenHub.publish(jpeg)

        // Mode "Teman nonton": minta overlay berkomentar bila layar berubah cukup banyak.
        val changed = lastSignature?.let { difference(it, signature) > 18 } ?: false
        lastSignature = signature
        val gapMs = OverlayPrefs.getLiveCommentGapSeconds(this) * 1000L
        // Di aplikasi video Hikari selalu ikut berkomentar (pose nonton), di aplikasi lain
        // hanya bila mode "Teman nonton" dipilih.
        if ((OverlayPrefs.getLiveMode(this) == OverlayPrefs.LIVE_MODE_COMPANION || isVideo) &&
            changed && now - lastCommentAt >= gapMs && OverlayService.isRunning
        ) {
            lastCommentAt = now
            try {
                startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_LIVE_COMMENT))
            } catch (_: Exception) {}
        }
    }

    private fun drainImage() {
        try { imageReader?.acquireLatestImage()?.close() } catch (_: Exception) {}
    }

    /** RGBA -> Bitmap -> JPEG, plus "sidik" 8x8 kecerahan untuk deteksi perubahan layar. */
    private fun encode(
        image: android.media.Image,
        masks: List<android.graphics.Rect>,
        screenW: Int,
        screenH: Int
    ): Pair<ByteArray, IntArray> {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val w = image.width
        val h = image.height
        val pixelStride = max(plane.pixelStride, 1)
        val rowStride = max(plane.rowStride, 1)
        val pixels = IntArray(w * h)
        val row = ByteArray(rowStride)
        for (y in 0 until h) {
            buffer.position(y * rowStride)
            val len = minOf(rowStride, buffer.remaining())
            buffer.get(row, 0, len)
            for (x in 0 until w) {
                val i = x * pixelStride
                if (i + 2 >= len) break
                val r = row[i].toInt() and 0xFF
                val g = row[i + 1].toInt() and 0xFF
                val b = row[i + 2].toInt() and 0xFF
                pixels[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        // Tutup jendela Hikari sendiri (abu-abu polos) sebelum dikirim / dibandingkan.
        val sx = w.toFloat() / screenW
        val sy = h.toFloat() / screenH
        val pad = 6
        for (r in masks) {
            val x0 = (r.left * sx).toInt() - pad
            val y0 = (r.top * sy).toInt() - pad
            val x1 = (r.right * sx).toInt() + pad
            val y1 = (r.bottom * sy).toInt() + pad
            for (y in y0.coerceAtLeast(0) until y1.coerceAtMost(h)) {
                val base = y * w
                for (x in x0.coerceAtLeast(0) until x1.coerceAtMost(w)) pixels[base + x] = MASK_COLOR
            }
        }
        val bitmap = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        val signature = IntArray(64)
        for (gy in 0 until 8) for (gx in 0 until 8) {
            val p = pixels[((gy * 2 + 1) * h / 16).coerceIn(0, h - 1) * w + ((gx * 2 + 1) * w / 16).coerceIn(0, w - 1)]
            signature[gy * 8 + gx] = ((p shr 16 and 0xFF) + (p shr 8 and 0xFF) + (p and 0xFF)) / 3
        }
        var quality = 65
        var bytes: ByteArray
        do {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            bytes = out.toByteArray()
            quality -= 12
        } while (bytes.size > MAX_JPEG_BYTES && quality >= 25)
        bitmap.recycle()
        return bytes to signature
    }

    private fun difference(a: IntArray, b: IntArray): Int {
        var sum = 0
        for (i in a.indices) sum += abs(a[i] - b[i])
        return sum / a.size
    }

    private fun setPaused(value: Boolean) {
        paused = value
        if (value) LiveScreenHub.clearFrame()
        LiveScreenHub.state = if (value) LiveScreenHub.State.PAUSED else LiveScreenHub.State.ACTIVE
        lastInteractionAt = System.currentTimeMillis()
        startForegroundLive()
        notifyOverlay()
    }

    private fun notifyOverlay() {
        if (!OverlayService.isRunning) return
        try {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_LIVE_STATE))
        } catch (_: Exception) {}
    }

    private fun startForegroundLive() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager?.getNotificationChannel(CHANNEL_ID) == null) {
            manager?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Hikari Live", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Tanda saat Hikari sedang melihat layarmu"
                    setShowBadge(false)
                }
            )
        }
        fun action(act: String, code: Int): PendingIntent = PendingIntent.getService(
            this, code, Intent(this, LiveScreenService::class.java).setAction(act),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(if (paused) "Hikari Live dijeda" else "Hikari sedang melihat layarmu")
            .setContentText("Gambar layar hanya dikirim saat kamu bertanya / mode Teman nonton.")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, if (paused) "Lanjut" else "Jeda", action(if (paused) ACTION_RESUME else ACTION_PAUSE, 31))
            .addAction(0, "Stop", action(ACTION_STOP, 32))
            .build()
    }

    private fun cleanup(stopProjection: Boolean) {
        stopping = true
        loopJob?.cancel()
        loopJob = null
        try { virtualDisplay?.release() } catch (_: Exception) {}
        try { imageReader?.close() } catch (_: Exception) {}
        virtualDisplay = null
        imageReader = null
        if (stopProjection) try { projection?.stop() } catch (_: Exception) {}
        projection = null
        LiveScreenHub.state = LiveScreenHub.State.OFF
        LiveScreenHub.clearFrame()
        LiveScreenHub.currentLabel = null
        LiveScreenHub.currentPackage = null
        notifyOverlay()
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
    }

    override fun onDestroy() {
        if (projection != null || LiveScreenHub.isOn) cleanup(stopProjection = true)
        scope.cancel()
        super.onDestroy()
    }
}
