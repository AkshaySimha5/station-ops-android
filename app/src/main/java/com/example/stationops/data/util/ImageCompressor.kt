package com.example.stationops.data.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import android.util.Log
import java.io.File
import java.io.FileOutputStream

/**
 * Utility for memory-efficient, high-fidelity image compression.
 * Downscales images exceeding 2048px on their longest edge, applies physical EXIF
 * rotation, and compresses non-transparent images to lossy WebP at 82% quality on
 * Android 11+ (API 30+), falling back to 82% JPEG on older Android versions.
 * Preserves PNG transparency for images with an alpha channel.
 * Peak memory usage during decode is minimized by decoding directly close to 2048px.
 * Output file extension matches the chosen compression format (.webp, .jpg, or .png).
 * Falls back to source file if compression yields no size reduction or fails.
 */
object ImageCompressor {

    private const val TAG = "ImageCompressor"
    const val MAX_DIMENSION = 2048      // 2K resolution
    const val COMPRESSION_QUALITY = 82 // High fidelity, ~25-35% smaller than JPEG in WebP

    fun compressImageIfNeeded(
        context: Context,
        sourceFile: File,
        mimeType: String,
        uploadId: String
    ): File {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            return sourceFile
        }

        val isImage = mimeType.startsWith("image") || sourceFile.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp", "heic")
        if (!isImage) {
            return sourceFile
        }

        return try {
            val outputDir = File(context.filesDir, "compressed_uploads").also { it.mkdirs() }
            val isPng = mimeType.equals("image/png", ignoreCase = true) || sourceFile.extension.equals("png", ignoreCase = true)

            // Pass 1: Decode bounds
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(sourceFile.absolutePath, options)

            val origWidth = options.outWidth
            val origHeight = options.outHeight
            if (origWidth <= 0 || origHeight <= 0) {
                Log.w(TAG, "Could not decode bounds for image: ${sourceFile.absolutePath}")
                return sourceFile
            }

            // Pass 2: Calculate sample size targeting MAX_DIMENSION with 1.25x safety margin (2560px)
            // Minimizes peak memory during Bitmap decode and matrix transform
            val targetThreshold = (MAX_DIMENSION * 1.25f).toInt()
            val sampleSize = calculateSampleSize(origWidth, origHeight, targetThreshold)

            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val sampledBitmap = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOptions)
                ?: return sourceFile

            // Pass 3: Calculate rotation and scale matrix
            val rotationDegrees = getExifRotationDegrees(sourceFile.absolutePath)
            val currentWidth = sampledBitmap.width
            val currentHeight = sampledBitmap.height
            val maxCurrentEdge = maxOf(currentWidth, currentHeight)

            val scaleFactor = if (maxCurrentEdge > MAX_DIMENSION) {
                MAX_DIMENSION.toFloat() / maxCurrentEdge
            } else {
                1.0f
            }

            val matrix = Matrix()
            if (scaleFactor < 1.0f) {
                matrix.postScale(scaleFactor, scaleFactor)
            }
            if (rotationDegrees != 0) {
                matrix.postRotate(rotationDegrees.toFloat())
            }

            val finalBitmap = if (!matrix.isIdentity) {
                val transformed = Bitmap.createBitmap(
                    sampledBitmap,
                    0, 0,
                    currentWidth, currentHeight,
                    matrix,
                    true
                )
                if (transformed !== sampledBitmap) {
                    sampledBitmap.recycle()
                }
                transformed
            } else {
                sampledBitmap
            }

            // Measurement log: original vs decoded vs final pixel dimensions. Peak decode memory
            // is roughly width * height * 4 bytes, so these show how much sampling saved.
            Log.i(
                TAG,
                "Dimensions $uploadId: original=${origWidth}x${origHeight} sampleSize=$sampleSize " +
                    "decoded=${currentWidth}x${currentHeight} final=${finalBitmap.width}x${finalBitmap.height}"
            )

            // Pass 4: Determine output format, quality, matching extension, and construct outputFile
            val hasAlpha = finalBitmap.hasAlpha() && isPng
            val (format, quality) = determineCompressFormatAndQuality(hasAlpha)

            val outputExtension = when {
                format == Bitmap.CompressFormat.PNG -> ".png"
                format.name.startsWith("WEBP") -> ".webp"
                else -> ".jpg"
            }
            val outputFile = File(outputDir, "compressed_$uploadId$outputExtension")

            FileOutputStream(outputFile).use { out ->
                finalBitmap.compress(format, quality, out)
            }
            finalBitmap.recycle()

            // Pass 5: Write normalized EXIF orientation attribute
            if (!hasAlpha) {
                try {
                    val outExif = ExifInterface(outputFile.absolutePath)
                    outExif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                    outExif.saveAttributes()
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to write normalized EXIF to compressed output: ${e.message}")
                }
            }

            // Pass 6: Size comparison & fallback guard
            val compressedSize = outputFile.length()
            val sourceSize = sourceFile.length()

            if (compressedSize in 1 until sourceSize) {
                Log.i(
                    TAG,
                    "Successfully compressed image $uploadId: $sourceSize -> $compressedSize bytes " +
                        "(${((1.0 - compressedSize.toDouble() / sourceSize) * 100).toInt()}% reduction, format=$format)"
                )
                outputFile
            } else {
                Log.i(TAG, "Compressed size ($compressedSize bytes) not smaller than source ($sourceSize bytes). Using source.")
                outputFile.delete()
                sourceFile
            }

        } catch (e: Exception) {
            Log.e(TAG, "Image compression failed for $uploadId: ${e.message}. Falling back to source file.", e)
            sourceFile
        }
    }

    /**
     * Calculates inSampleSize targeting a threshold close to MAX_DIMENSION * 1.25.
     */
    fun calculateSampleSize(width: Int, height: Int, targetThreshold: Int = (MAX_DIMENSION * 1.25f).toInt()): Int {
        var sampleSize = 1
        while (width / sampleSize > targetThreshold || height / sampleSize > targetThreshold) {
            sampleSize *= 2
        }
        return sampleSize
    }

    /**
     * Determines the appropriate CompressFormat and quality value based on alpha channel
     * and device API level.
     */
    fun determineCompressFormatAndQuality(hasAlpha: Boolean): Pair<Bitmap.CompressFormat, Int> {
        return when {
            hasAlpha -> Bitmap.CompressFormat.PNG to 100
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> Bitmap.CompressFormat.WEBP_LOSSY to COMPRESSION_QUALITY
            else -> Bitmap.CompressFormat.JPEG to COMPRESSION_QUALITY
        }
    }

    private fun getExifRotationDegrees(path: String): Int {
        return try {
            val exif = ExifInterface(path)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (_: Exception) {
            0
        }
    }
}
