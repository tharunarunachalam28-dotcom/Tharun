package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val TAG = "BitmapUtils"

object BitmapUtils {

    fun decodeAndScaleFromFile(file: File, maxDimension: Int = 2048): Bitmap? {
        return try {
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, boundsOptions)

            if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
                return null
            }

            val sampleSize = calculateInSampleSize(
                boundsOptions.outWidth,
                boundsOptions.outHeight,
                maxDimension
            )
            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val rawBitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
                ?: return null

            val rotationDegrees = try {
                exifOrientationToDegrees(
                    ExifInterface(file.absolutePath).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                )
            } catch (_: Exception) {
                0f
            }

            val rotated = if (rotationDegrees != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDegrees) }
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
                    .also { if (it !== rawBitmap) rawBitmap.recycle() }
            } else {
                rawBitmap
            }

            scaleDownIfNeeded(rotated, maxDimension)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode captured file", e)
            null
        }
    }

    fun decodeAndScaleFromUri(context: Context, uri: Uri, maxDimension: Int = 2048): Bitmap? {
        return try {
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }

            if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
                return null
            }

            val sampleSize = calculateInSampleSize(
                boundsOptions.outWidth,
                boundsOptions.outHeight,
                maxDimension
            )
            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }

            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return null

            val rotationDegrees = context.contentResolver.openInputStream(uri)?.use { stream ->
                readExifRotation(stream)
            } ?: 0f

            val rotated = if (rotationDegrees != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDegrees) }
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
                    .also { if (it !== rawBitmap) rawBitmap.recycle() }
            } else {
                rawBitmap
            }

            scaleDownIfNeeded(rotated, maxDimension)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode image URI", e)
            null
        }
    }

    fun scaleDownIfNeeded(bitmap: Bitmap, maxDimension: Int = 2048): Bitmap {
        val largestSide = max(bitmap.width, bitmap.height)
        if (largestSide <= maxDimension) return bitmap
        val ratio = maxDimension.toFloat() / largestSide.toFloat()
        val targetWidth = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val targetHeight = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
    }

    fun cropProductThumbnail(
        source: Bitmap,
        boxYMin: Int?,
        boxXMin: Int?,
        boxYMax: Int?,
        boxXMax: Int?,
        thumbnailSize: Int = 144
    ): Bitmap? {
        if (boxYMin == null || boxXMin == null || boxYMax == null || boxXMax == null) return null
        val yMinNorm = boxYMin.coerceIn(0, 1000) / 1000f
        val xMinNorm = boxXMin.coerceIn(0, 1000) / 1000f
        val yMaxNorm = boxYMax.coerceIn(0, 1000) / 1000f
        val xMaxNorm = boxXMax.coerceIn(0, 1000) / 1000f

        if (xMaxNorm <= xMinNorm || yMaxNorm <= yMinNorm) return null

        val padX = (xMaxNorm - xMinNorm) * 0.06f
        val padY = (yMaxNorm - yMinNorm) * 0.06f

        val left = ((xMinNorm - padX).coerceIn(0f, 1f) * source.width).roundToInt()
        val top = ((yMinNorm - padY).coerceIn(0f, 1f) * source.height).roundToInt()
        val right = ((xMaxNorm + padX).coerceIn(0f, 1f) * source.width).roundToInt()
        val bottom = ((yMaxNorm + padY).coerceIn(0f, 1f) * source.height).roundToInt()

        val width = (right - left).coerceAtLeast(1)
        val height = (bottom - top).coerceAtLeast(1)
        if (left + width > source.width || top + height > source.height) return null

        return try {
            val cropped = Bitmap.createBitmap(source, left, top, width, height)
            val scale = min(
                thumbnailSize.toFloat() / cropped.width.toFloat(),
                thumbnailSize.toFloat() / cropped.height.toFloat()
            ).coerceAtMost(1f)
            if (scale < 1f) {
                val scaledW = (cropped.width * scale).roundToInt().coerceAtLeast(1)
                val scaledH = (cropped.height * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(cropped, scaledW, scaledH, true).also {
                    if (it !== cropped) cropped.recycle()
                }
            } else {
                cropped
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to crop thumbnail for bounding box", e)
            null
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        if (width > maxDim || height > maxDim) {
            val halfW = width / 2
            val halfH = height / 2
            while ((halfW / inSampleSize) >= maxDim && (halfH / inSampleSize) >= maxDim) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun readExifRotation(stream: InputStream): Float {
        return try {
            val exif = ExifInterface(stream)
            exifOrientationToDegrees(
                exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            )
        } catch (_: Exception) {
            0f
        }
    }

    private fun exifOrientationToDegrees(orientation: Int): Float = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
}
