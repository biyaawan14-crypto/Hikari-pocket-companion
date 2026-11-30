package com.hikari.pocketcompanion.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import com.hikari.pocketcompanion.data.ForegroundAppDetector
import com.hikari.pocketcompanion.data.VisualContextEngine
import com.hikari.pocketcompanion.model.ForegroundApp
import com.hikari.pocketcompanion.util.NotificationHelper
import com.hikari.pocketcompanion.util.OverlayPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/**
 * Foreground service khusus MediaProjection.
 *
 * Service ini hanya dipicu setelah pengguna menekan tombol mulai dan menyetujui
 * dialog sistem Android. Frame layar tidak pernah ditulis ke file dan tidak dikirim
 * ke jaringan: satu frame dianalisis di memori, lalu dibuang.
 */
class ScreenCaptureService : Service() {

    companion object {
        const val ACTION_START = "com.hikari.pocketcompanion.action.SCREEN_CAPTURE_START"
        const val ACTION_PAUSE = "com.hikari.pocketcompanion.action.SCREEN_CAPTURE_PAUSE"
        const val ACTION_RESUME = "com.hikari.pocketcompanion.action.SCREEN_CAPTURE_RESUME"
        const val ACTION_STOP = "com.hikari.pocketcompanion.action.SCREEN_CAPTURE_STOP"
        const val EXTRA_RESULT_CODE = "extra_media_projection_result_code"
        const val EXTRA_DATA = "extra_media_projection_data"

        private const val TAG = "HikariScreenCapture"
        private const val CAPTURE_INTERVAL_MS = 8_000L
        private const val MAX_BITMAP_DIMENSION = 720
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val detector by lazy { ForegroundAppDetector(applicationContext) }
    private val visualEngine by lazy { VisualContextEngine() }
    private val captureBusy = AtomicBoolean(false)

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var loopJob: Job? = null
    private var paused = false
    private var stopping = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                paused = false
                OverlayPrefs.setScreenCapturePaused(this, false)
                startForegroundForCapture(false)
                startProjection(intent)
            }
            ACTION_PAUSE -> {
                if (projection == null) stopSelf() else setPaused(true)
            }
            ACTION_RESUME -> {
                if (projection == null) stopSelf() else setPaused(false)
            }
            ACTION_STOP -> {
                OverlayPrefs.setScreenCaptureActive(this, false)
                performCleanup(stopProjection = true)
                stopSelf()
            }
            else -> {
                if (projection == null) {
                    performCleanup(stopProjection = false)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startProjection(intent: Intent) {
        if (projection != null) {
            startLoop()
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
            Log.w(TAG, "MediaProjection data tidak ada; analisis visual dibatalkan")
            performCleanup(stopProjection = false)
            stopSelf()
            return
        }

        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val mediaProjection = try {
            manager.getMediaProjection(resultCode, data)
        } catch (e: Exception) {
            Log.w(TAG, "Gagal membuat MediaProjection: ${e.message}")
            performCleanup(stopProjection = false)
            stopSelf()
            return
        }

        projection = mediaProjection
        OverlayPrefs.setScreenCaptureActive(this, true)
        mediaProjection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                serviceScope.launch {
                    if (!stopping) {
                        OverlayPrefs.setScreenCaptureActive(this@ScreenCaptureService, false)
                        performCleanup(stopProjection = false)
                        stopSelf()
                    }
                }
            }
        }, mainHandler)

        startLoop()
    }

    private fun startForegroundForCapture(isPaused: Boolean) {
        val notification = NotificationHelper.buildScreenCaptureNotification(this, isPaused)
        val id = NotificationHelper.screenCaptureNotificationId()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                id,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(id, notification)
        }
    }

    private fun setPaused(value: Boolean) {
        if (projection == null) return
        paused = value
        OverlayPrefs.setScreenCapturePaused(this, value)
        startForegroundForCapture(value)
        if (value) releaseDisplay()
    }

    private fun startLoop() {
        loopJob?.cancel()
        loopJob = serviceScope.launch {
            while (isActive) {
                val enabled = OverlayPrefs.isScreenAwarenessEnabled(this@ScreenCaptureService) &&
                    OverlayPrefs.isScreenVisualEnabled(this@ScreenCaptureService)
                val prefsPaused = OverlayPrefs.isScreenCapturePaused(this@ScreenCaptureService)

                if (!enabled || projection == null) {
                    releaseDisplay()
                    if (enabled && projection == null) break
                    delay(2_000L)
                    continue
                }

                if (prefsPaused != paused) setPaused(prefsPaused)
                if (paused) {
                    delay(2_000L)
                    continue
                }

                val power = getSystemService(PowerManager::class.java)
                if (power?.isInteractive != true) {
                    releaseDisplay()
                    delay(5_000L)
                    continue
                }

                ensureVirtualDisplay()
                delay(CAPTURE_INTERVAL_MS)
            }
        }
    }

    private fun ensureVirtualDisplay() {
        if (virtualDisplay != null && imageReader != null) return
        val projection = this.projection ?: return
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)

        try {
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            reader.setOnImageAvailableListener({ source ->
                val image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    if (!captureBusy.compareAndSet(false, true)) return@setOnImageAvailableListener
                    val bitmap = imageToBitmap(image)
                    serviceScope.launch {
                        analyzeAndDispatch(bitmap)
                        captureBusy.set(false)
                    }
                } catch (e: Exception) {
                    captureBusy.set(false)
                    Log.w(TAG, "Gagal membaca frame: ${e.message}")
                } finally {
                    image.close()
                }
            }, mainHandler)

            val display = projection.createVirtualDisplay(
                "HikariScreenAwareness",
                width,
                height,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                mainHandler
            )
            imageReader = reader
            virtualDisplay = display
        } catch (e: Exception) {
            Log.w(TAG, "Gagal membuat virtual display: ${e.message}")
            releaseDisplay()
        }
    }

    private fun imageToBitmap(image: Image): Bitmap {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val width = image.width
        val height = image.height
        val full = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

        // RGBA_8888 dari ImageReader bukan format int ARGB native Bitmap,
        // jadi konversi per channel supaya warna tidak tertukar.
        val rowStride = max(plane.rowStride, 1)
        val pixelStride = max(plane.pixelStride, 1)
        val row = ByteArray(rowStride)
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            buffer.position(y * rowStride)
            buffer.get(row, 0, rowStride.coerceAtMost(row.size))
            for (x in 0 until width) {
                val index = x * pixelStride
                if (index + 2 >= row.size) break
                val r = row[index].toInt() and 0xFF
                val g = row[index + 1].toInt() and 0xFF
                val b = row[index + 2].toInt() and 0xFF
                pixels[y * width + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        full.setPixels(pixels, 0, width, 0, 0, width, height)

        val longest = max(width, height).toFloat()
        val scale = (MAX_BITMAP_DIMENSION.toFloat() / longest).coerceAtMost(1f)
        if (scale >= 1f) return full
        val scaled = Bitmap.createScaledBitmap(
            full,
            (width * scale).toInt().coerceAtLeast(1),
            (height * scale).toInt().coerceAtLeast(1),
            true
        )
        full.recycle()
        return scaled
    }

    private suspend fun analyzeAndDispatch(bitmap: Bitmap) {
        try {
            if (paused || !OverlayPrefs.isScreenAwarenessEnabled(this) ||
                !OverlayPrefs.isScreenVisualEnabled(this)
            ) return

            val power = getSystemService(PowerManager::class.java)
            if (power?.isInteractive != true) return

            val app: ForegroundApp = detector.currentApp() ?: return
            if (detector.isSensitive(app.packageName)) return

            val context = visualEngine.analyze(bitmap)
            if (context.isEmpty) return

            val labels = context.labels
                .map { "${it.text}|${it.confidence}" }
                .toTypedArray()

            val intent = Intent(this, OverlayService::class.java).apply {
                action = OverlayService.ACTION_SCREEN_VISUAL
                putExtra(OverlayService.EXTRA_SCREEN_LABELS, labels)
                putExtra(OverlayService.EXTRA_SCREEN_PACKAGE, app.packageName)
            }
            startService(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Analisis visual dilewati: ${e.message}")
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun releaseDisplay() {
        try { virtualDisplay?.release() } catch (_: Exception) {}
        try { imageReader?.close() } catch (_: Exception) {}
        virtualDisplay = null
        imageReader = null
        captureBusy.set(false)
    }

    private fun performCleanup(stopProjection: Boolean) {
        stopping = true
        loopJob?.cancel()
        loopJob = null
        releaseDisplay()
        if (stopProjection) {
            try { projection?.stop() } catch (_: Exception) {}
        }
        projection = null
        OverlayPrefs.setScreenCapturePaused(this, false)
        try { visualEngine.close() } catch (_: Exception) {}
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
    }

    override fun onDestroy() {
        performCleanup(stopProjection = false)
        serviceScope.cancel()
        super.onDestroy()
    }
}
