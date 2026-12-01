package com.snapmacro.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object ImageCompressor {
    const val DEFAULT_MAX_DIMENSION = 1024
    const val DEFAULT_JPEG_QUALITY = 80

    fun compressUri(
        context: Context,
        uri: Uri,
        maxDimension: Int = DEFAULT_MAX_DIMENSION,
        jpegQuality: Int = DEFAULT_JPEG_QUALITY,
    ): ByteArray {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(resolver, uri)
            val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val largest = max(info.size.width, info.size.height)
                if (largest > maxDimension) {
                    val scale = maxDimension.toFloat() / largest.toFloat()
                    val targetW = (info.size.width * scale).roundToInt().coerceAtLeast(1)
                    val targetH = (info.size.height * scale).roundToInt().coerceAtLeast(1)
                    decoder.setTargetSize(targetW, targetH)
                }
            }
            return try {
                compressBitmap(
                    source = decoded,
                    rotationDegrees = 0,
                    maxDimension = maxDimension,
                    jpegQuality = jpegQuality,
                )
            } finally {
                decoded.recycle()
            }
        }

        val rotationDegrees = resolver.openInputStream(uri)?.use { stream ->
            runCatching {
                when (ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            }.getOrDefault(0)
        } ?: 0

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: error("Unable to open selected image.")

        val sampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDimension)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: error("Failed to decode selected image.")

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

    fun decodePreviewBitmap(jpegBytes: ByteArray): Bitmap? =
        runCatching { BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size) }.getOrNull()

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
