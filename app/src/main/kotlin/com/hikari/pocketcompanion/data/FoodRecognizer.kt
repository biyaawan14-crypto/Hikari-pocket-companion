package com.hikari.pocketcompanion.data

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.hikari.pocketcompanion.model.FoodLabelConfidence
import com.hikari.pocketcompanion.model.FoodRecognitionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Dua jalur pengenalan:
 * - Lokal: ML Kit bundled Image Labeling (tidak mengirim gambar ke mana pun).
 * - Eksternal: hanya dipanggil setelah ActivityResult dialog persetujuan pengguna.
 */
class FoodRecognizer {

    suspend fun recognize(
        bitmap: Bitmap,
        rotationDegrees: Int,
        useExternal: Boolean,
        endpoint: String,
        apiKey: String
    ): FoodRecognitionResult = withContext(Dispatchers.IO) {
        if (useExternal) {
            recognizeExternal(bitmap, endpoint, apiKey)
        } else {
            recognizeLocal(bitmap, rotationDegrees)
        }
    }

    private fun recognizeLocal(bitmap: Bitmap, rotationDegrees: Int): FoodRecognitionResult {
        val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
        return try {
            val image = InputImage.fromBitmap(bitmap, rotationDegrees)
            val labels = Tasks.await(labeler.process(image)).map {
                FoodLabelConfidence(it.text, it.confidence)
            }
            FoodLabelMapper.map(labels, SOURCE_LOCAL)
        } catch (e: Exception) {
            FoodLabelMapper.unavailable(
                "Model lokal belum siap atau gagal diproses: ${e.message ?: "unknown"}",
                SOURCE_LOCAL
            )
        } finally {
            labeler.close()
        }
    }

    private suspend fun recognizeExternal(
        bitmap: Bitmap,
        endpoint: String,
        apiKey: String
    ): FoodRecognitionResult {
        if (endpoint.isBlank()) {
            return FoodLabelMapper.error("Endpoint AI eksternal belum diisi.", SOURCE_EXTERNAL)
        }
        return try {
            val client = ExternalFoodAiClient(endpoint, apiKey)
            val labels = client.classify(bitmap.toJpeg())
            FoodLabelMapper.map(labels, SOURCE_EXTERNAL)
        } catch (e: Exception) {
            FoodLabelMapper.error(
                "AI eksternal gagal: ${e.message ?: "unknown"}",
                SOURCE_EXTERNAL
            )
        }
    }

    private fun Bitmap.toJpeg(): ByteArray {
        if (isRecycled) throw IllegalStateException("Bitmap sudah didaur ulang")
        return ByteArrayOutputStream().use { stream ->
            compress(Bitmap.CompressFormat.JPEG, 80, stream)
            stream.toByteArray()
        }
    }

    private companion object {
        const val SOURCE_LOCAL = "ml-kit-local"
        const val SOURCE_EXTERNAL = "external-ai"
    }
}
