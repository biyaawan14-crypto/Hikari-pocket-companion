package com.hikari.pocketcompanion.data

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.hikari.pocketcompanion.model.VisualContext
import com.hikari.pocketcompanion.model.VisualLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Analisis visual lokal memakai ML Kit Image Labeling bundled.
 * Model sudah ada di APK: frame tidak dikirim ke jaringan dan tidak ditulis ke file.
 */
class VisualContextEngine {

    private val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)

    suspend fun analyze(bitmap: Bitmap): VisualContext = withContext(Dispatchers.IO) {
        val image = InputImage.fromBitmap(bitmap, 0)
        val result = Tasks.await(labeler.process(image))
        val labels = result
            .map { VisualLabel(it.text, it.confidence) }
            .filter { it.confidence >= 0.55f }
            .sortedByDescending { it.confidence }
            .take(5)
        VisualContext(labels)
    }

    fun close() {
        try { labeler.close() } catch (_: Exception) {}
    }
}
