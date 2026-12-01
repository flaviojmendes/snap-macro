package com.snapmacro.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object ImageCompressor {
    const val DEFAULT_MAX_DIMENSION = 1024
    const val DEFAULT_JPEG_QUALITY = 80

    fun compressImageProxy(
        image: ImageProxy,
        maxDimension: Int = DEFAULT_MAX_DIMENSION,
        jpegQuality: Int = DEFAULT_JPEG_QUALITY,
    ): ByteArray {
        val rotationDegrees = image.imageInfo.rotationDegrees
        val bitmap = image.use { proxy ->
            val plane = proxy.planes.firstOrNull()
                ?: error("Captured ImageProxy had no image planes")
            val buffer = plane.buffer
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)

            // Decode with power-of-two inSampleSize first to keep memory usage tight on large sensors
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
            val sampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDimension)

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                ?: error("Failed to decode captured JPEG image")
        }

        return try {
            compressBitmap(
                source = bitmap,
                rotationDegrees = rotationDegrees,
                maxDimension = maxDimension,
                jpegQuality = jpegQuality,
            )
        } finally {
            bitmap.recycle()
        }
    }

    fun compressBitmap(
        source: Bitmap,
        rotationDegrees: Int = 0,
        maxDimension: Int = DEFAULT_MAX_DIMENSION,
        jpegQuality: Int = DEFAULT_JPEG_QUALITY,
    ): ByteArray {
        var working: Bitmap = source
        var needsRecycleWorking = false

        if (rotationDegrees % 360 != 0) {
            val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            val rotated = Bitmap.createBitmap(working, 0, 0, working.width, working.height, matrix, true)
            if (rotated != working) {
                working = rotated
                needsRecycleWorking = true
            }
        }

        val currentMax = max(working.width, working.height)
        val scaled: Bitmap = if (currentMax > maxDimension) {
            val scale = maxDimension.toFloat() / currentMax.toFloat()
            val targetWidth = (working.width * scale).roundToInt().coerceAtLeast(1)
            val targetHeight = (working.height * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(working, targetWidth, targetHeight, true)
        } else {
            working
        }

        val needsRecycleScaled = scaled != working && scaled != source

        return try {
            ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
                out.toByteArray()
            }
        } finally {
            if (needsRecycleScaled) scaled.recycle()
            if (needsRecycleWorking) working.recycle()
        }
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val largest = max(width, height)
        if (largest > maxDim * 2) {
            while ((largest / inSampleSize) > maxDim * 2) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }
}
