package com.hikari.pocketcompanion.ui

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.data.FoodRecognizer
import com.hikari.pocketcompanion.engine.EmotionEngine
import com.hikari.pocketcompanion.model.FoodRecognitionResult
import com.hikari.pocketcompanion.model.RecognitionStatus
import com.hikari.pocketcompanion.service.OverlayService
import com.hikari.pocketcompanion.util.FoodRepository
import com.hikari.pocketcompanion.util.ImageUtils
import com.hikari.pocketcompanion.util.OverlayPrefs
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Layar alimentasi: ambil/foto galeri -> analisis AI -> beri makan Hikari.
 * Foto tidak pernah dikirim otomatis; jalur eksternal butuh checkbox + konfirmasi.
 */
class FoodActivity : AppCompatActivity() {

    private lateinit var repo: FoodRepository
    private lateinit var preview: ImageView
    private lateinit var progress: ProgressBar
    private lateinit var resultText: TextView
    private lateinit var confidenceText: TextView
    private lateinit var historyText: TextView
    private lateinit var favoritesText: TextView
    private lateinit var favoriteButton: Button
    private lateinit var feedButton: Button
    private lateinit var analyzeButton: Button
    private lateinit var externalCheck: CheckBox
    private lateinit var endpointEdit: EditText
    private lateinit var apiKeyEdit: EditText

    private val recognizer = FoodRecognizer()
    private var photoUri: Uri? = null
    private var currentBitmap: Bitmap? = null
    private var currentResult: FoodRecognitionResult? = null

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) openCamera() else toast(getString(R.string.food_camera_denied))
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = photoUri
        if (success && uri != null) loadImage(uri) else toast("Foto dibatalkan.")
    }

    private val galleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) loadImage(uri) else toast("Tidak ada gambar dipilih.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_food)
        title = getString(R.string.food_title)
        repo = FoodRepository(this)

        preview = findViewById(R.id.foodPreview)
        progress = findViewById(R.id.foodProgress)
        resultText = findViewById(R.id.foodResult)
        confidenceText = findViewById(R.id.foodConfidence)
        historyText = findViewById(R.id.foodHistory)
        favoritesText = findViewById(R.id.foodFavorites)
        favoriteButton = findViewById(R.id.btnFavorite)
        feedButton = findViewById(R.id.btnFeedFood)
        analyzeButton = findViewById(R.id.btnAnalyze)
        externalCheck = findViewById(R.id.chkExternalAi)
        endpointEdit = findViewById(R.id.editEndpoint)
        apiKeyEdit = findViewById(R.id.editApiKey)

        endpointEdit.setText(repo.aiEndpoint())
        apiKeyEdit.setText(repo.aiApiKey())

        findViewById<Button>(R.id.btnTakePhoto).setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                openCamera()
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }

        findViewById<Button>(R.id.btnPickGallery).setOnClickListener {
            galleryLauncher.launch("image/*")
        }

        analyzeButton.setOnClickListener { onAnalyzeClicked() }

        favoriteButton.setOnClickListener {
            val result = currentResult ?: return@setOnClickListener
            if (!result.isFeedable) return@setOnClickListener
            val nowFavorite = repo.toggleFavorite(result.label, result.category)
            updateFavoriteButton()
            renderCollections()
            toast(if (nowFavorite) "Ditambahkan ke favorit Hikari ★" else "Dihapus dari favorit.")
        }

        feedButton.setOnClickListener { onFeedClicked() }

        findViewById<Button>(R.id.btnSaveAiSettings).setOnClickListener {
            repo.saveAiSettings(endpointEdit.text.toString(), apiKeyEdit.text.toString())
            toast(getString(R.string.food_saved))
        }

        renderCollections()
    }

    private fun openCamera() {
        val dir = File(cacheDir, "food_photos")
        if (!dir.exists() && !dir.mkdirs()) {
            toast("Gagal menyiapkan folder foto.")
            return
        }
        val file = File(dir, "food_${System.currentTimeMillis()}.jpg")
        val uri = try {
            FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        } catch (e: Exception) {
            toast("Gagal menyiapkan kamera: ${e.message ?: "unknown"}")
            return
        }
        photoUri = uri
        takePictureLauncher.launch(uri)
    }

    private fun loadImage(uri: Uri) {
        lifecycleScope.launch {
            progress.visibility = View.VISIBLE
            try {
                // Sample + scale di IO thread: bitmap penuh tidak pernah disimpan.
                val sampled = ImageUtils.loadSampled(this@FoodActivity, uri, 1_024)
                currentBitmap?.takeUnless { it.isRecycled }?.recycle()
                currentBitmap = sampled.bitmap
                preview.setImageBitmap(sampled.bitmap)

                currentResult = null
                analyzeButton.isEnabled = true
                feedButton.isEnabled = false
                favoriteButton.isEnabled = false
                resultText.text = getString(R.string.food_result_ready)
                confidenceText.text = ""
            } catch (e: Exception) {
                toast(getString(R.string.food_image_error, e.message ?: "unknown"))
            } finally {
                progress.visibility = View.GONE
            }
        }
    }

    private fun onAnalyzeClicked() {
        val bitmap = currentBitmap
        if (bitmap == null || bitmap.isRecycled) {
            toast(getString(R.string.food_result_idle))
            return
        }

        val endpoint = repo.aiEndpoint()
        val useExternal = externalCheck.isChecked && endpoint.isNotBlank()
        if (useExternal) {
            AlertDialog.Builder(this)
                .setTitle(R.string.food_consent_title)
                .setMessage(R.string.food_consent_desc)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.food_consent_send) { _, _ ->
                    runRecognition(bitmap, true, endpoint)
                }
                .show()
        } else {
            runRecognition(bitmap, false, endpoint)
        }
    }

    private fun runRecognition(bitmap: Bitmap, useExternal: Boolean, endpoint: String) {
        lifecycleScope.launch {
            progress.visibility = View.VISIBLE
            analyzeButton.isEnabled = false
            resultText.text = getString(R.string.food_analyzing)
            val result = recognizer.recognize(
                bitmap = bitmap,
                rotationDegrees = 0,
                useExternal = useExternal,
                endpoint = endpoint,
                apiKey = repo.aiApiKey()
            )
            currentResult = result
            progress.visibility = View.GONE
            analyzeButton.isEnabled = true

            when (result.status) {
                RecognitionStatus.SUCCESS -> {
                    resultText.text = "${result.category.emoji} ${result.label} • ${
                        (result.confidence * 100).roundPercent()
                    }%"
                    confidenceText.text = getString(R.string.food_source, result.source)
                    feedButton.isEnabled = true
                    favoriteButton.isEnabled = true
                    updateFavoriteButton()
                }
                RecognitionStatus.NOT_FOOD -> {
                    resultText.text = getString(R.string.food_not_food)
                    confidenceText.text = ""
                    feedButton.isEnabled = false
                    favoriteButton.isEnabled = false
                }
                RecognitionStatus.UNAVAILABLE -> {
                    resultText.text = result.message.ifBlank { getString(R.string.food_unavailable) }
                    confidenceText.text = ""
                    feedButton.isEnabled = false
                    favoriteButton.isEnabled = false
                }
                RecognitionStatus.ERROR -> {
                    resultText.text = getString(R.string.food_recognition_failed, result.message)
                    confidenceText.text = ""
                    feedButton.isEnabled = false
                    favoriteButton.isEnabled = false
                }
            }
        }
    }

    private fun onFeedClicked() {
        val result = currentResult
        if (result == null || !result.isFeedable) {
            toast(getString(R.string.food_not_food_feed))
            return
        }

        val entry = com.hikari.pocketcompanion.model.FoodEntry(
            label = result.label,
            category = result.category,
            confidence = result.confidence,
            timestampMs = System.currentTimeMillis(),
            source = result.source
        )
        val isFavorite = repo.recordFeeding(entry)

        val intent = Intent(this, OverlayService::class.java).apply {
            action = OverlayService.ACTION_FEED
            putExtra(OverlayService.EXTRA_FOOD_LABEL, entry.label)
            putExtra(OverlayService.EXTRA_FOOD_CATEGORY, entry.category.name)
            putExtra(OverlayService.EXTRA_FOOD_CONFIDENCE, entry.confidence)
            putExtra(OverlayService.EXTRA_FOOD_SOURCE, entry.source)
            putExtra(OverlayService.EXTRA_FOOD_FAVORITE, isFavorite)
        }
        startService(intent)

        val reaction = EmotionEngine.forFood(result, isFavorite, OverlayPrefs.getStats(this))
        resultText.text = getString(R.string.food_fed, entry.category.emoji, entry.label)
        toast(reaction.bubble)
        favoriteButton.isEnabled = true
        updateFavoriteButton()
        renderCollections()
    }

    private fun updateFavoriteButton() {
        val result = currentResult ?: return
        favoriteButton.text = if (repo.isFavorite(result.label)) {
            getString(R.string.food_favorite_on)
        } else {
            getString(R.string.food_favorite)
        }
    }

    private fun renderCollections() {
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        val history = repo.history(12)
        historyText.text = if (history.isEmpty()) {
            getString(R.string.food_history_empty)
        } else {
            history.asReversed().joinToString("\n") { entry ->
                val percent = (entry.confidence * 100).roundPercent()
                "${entry.category.emoji} ${entry.label} • $percent% • ${
                    formatter.format(java.util.Date(entry.timestampMs))
                }"
            }
        }

        val favorites = repo.favorites()
        favoritesText.text = if (favorites.isEmpty()) {
            getString(R.string.food_favorites_empty)
        } else {
            favorites.joinToString("\n") { "${it.category.emoji} ${it.label} ×${it.count}" }
        }
    }

    private fun Float.roundPercent(): Int = (this + 0.5f).toInt().coerceIn(0, 100)

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
