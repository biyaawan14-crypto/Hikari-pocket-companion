package com.hikari.pocketcompanion.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class SampledImage(
    val bitmap: Bitmap,
    /** Sudah diputar secara fisik, jadi biasanya 0 saat dikirim ke ML Kit. */
    val rotationDegrees: Int = 0
)

object ImageUtils {

    suspend fun loadSampled(
        context: Context,
        uri: Uri,
        maxDimension: Int = 1024
    ): SampledImage = withContext(Dispatchers.IO) {
        val rotation = readRotation(context, uri)
        val decoded = try {
            decodeWithImageDecoder(context, uri, maxDimension)
        } catch (_: Exception) {
            decodeWithBitmapFactory(context, uri, maxDimension)
        }
        val fitted = fit(decoded, maxDimension)
        val upright = if (rotation != 0) rotate(fitted, rotation) else fitted
        SampledImage(upright, 0)
    }

    private fun readRotation(context: Context, uri: Uri): Int = try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            when (ExifInterface(input).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } ?: 0
    } catch (_: Exception) {
        0
    }

    private fun decodeWithImageDecoder(
        context: Context,
        uri: Uri,
        maxDimension: Int
    ): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.setTargetSampleSize((minOf(info.size.width, info.size.height) / maxDimension).coerceAtLeast(1))
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE)
        }
    }

    private fun decodeWithBitmapFactory(
        context: Context,
        uri: Uri,
        maxDimension: Int
    ): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val sample = (minOf(bounds.outWidth, bounds.outHeight) / maxDimension).coerceAtLeast(1)
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: throw IllegalStateException("Gagal membaca gambar dari galeri/kamera")
    }

    /** Sampler bawaan Android hanya kelipatan 2; ini memastikan sisi terpanjang <= maxDimension. */
    private fun fit(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxDimension || longest == 0) return bitmap
        val scale = maxDimension.toFloat() / longest.toFloat()
        val width = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    private fun rotate(bitmap: Bitmap, degrees: Int): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }
}
