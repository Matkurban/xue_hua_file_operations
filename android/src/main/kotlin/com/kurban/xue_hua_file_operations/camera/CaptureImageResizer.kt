package com.kurban.xue_hua_file_operations.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Downscales / recompresses a captured photo so it honours `maxWidth`,
 * `maxHeight` and `imageQuality`. The result is written next to the original
 * as `scaled_<name>` and keeps the EXIF metadata of the source.
 */
internal class CaptureImageResizer(private val context: Context) {

    /** Returns [imagePath] untouched when no resize / recompress is needed. */
    fun resizeIfNeeded(
        imagePath: String,
        maxWidth: Double?,
        maxHeight: Double?,
        imageQuality: Int?,
    ): String {
        val validMaxWidth = maxWidth?.takeIf { it.isFinite() && it > 0.0 }
        val validMaxHeight = maxHeight?.takeIf { it.isFinite() && it > 0.0 }
        val quality = (imageQuality ?: 100).coerceIn(0, 100)
        if (validMaxWidth == null && validMaxHeight == null && quality >= 100) {
            return imagePath
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(imagePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return imagePath

        // Swap maxWidth / maxHeight when EXIF orientation rotates by 90/270 degrees
        // so display-oriented dimension constraints are honoured accurately.
        val swapped = isOrientationRotated90Or270(imagePath)
        val effectiveMaxW = if (swapped) validMaxHeight else validMaxWidth
        val effectiveMaxH = if (swapped) validMaxWidth else validMaxHeight

        val (targetWidth, targetHeight) = calculateTargetSize(
            bounds.outWidth.toDouble(),
            bounds.outHeight.toDouble(),
            effectiveMaxW,
            effectiveMaxH,
        )
        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateSampleSize(
                bounds.outWidth,
                bounds.outHeight,
                targetWidth,
                targetHeight,
            )
        }
        val decoded = BitmapFactory.decodeFile(imagePath, options) ?: return imagePath
        val scaled = decoded.scale(
            targetWidth.coerceAtLeast(1),
            targetHeight.coerceAtLeast(1),
            false,
        )
        if (scaled !== decoded) {
            decoded.recycle()
        }
        val outDir = File(context.cacheDir, CAPTURE_DIR).apply { mkdirs() }
        val out = File(outDir, "scaled_${File(imagePath).name}")
        val format = if (scaled.hasAlpha()) Bitmap.CompressFormat.PNG
        else Bitmap.CompressFormat.JPEG
        FileOutputStream(out).use { scaled.compress(format, quality, it) }
        scaled.recycle()
        copyExif(imagePath, out.path)
        return out.path
    }

    private fun isOrientationRotated90Or270(imagePath: String): Boolean {
        return try {
            val orientation = ExifInterface(imagePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
            orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
                    orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
                    orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
                    orientation == ExifInterface.ORIENTATION_TRANSVERSE
        } catch (_: Exception) {
            false
        }
    }

    private fun copyExif(from: String, to: String) {
        try {
            val source = ExifInterface(from)
            val dest = ExifInterface(to)
            for (tag in EXIF_TAGS) {
                source.getAttribute(tag)?.let { dest.setAttribute(tag, it) }
            }
            dest.saveAttributes()
        } catch (_: Exception) {
            // Metadata is best effort; the pixels are already written.
        }
    }

    companion object {
        const val CAPTURE_DIR = "xue_hua_file_operations/capture"

        internal fun calculateTargetSize(
            originalWidth: Double,
            originalHeight: Double,
            maxWidth: Double?,
            maxHeight: Double?,
        ): Pair<Int, Int> {
            val validW = maxWidth?.takeIf { it.isFinite() && it > 0.0 }
            val validH = maxHeight?.takeIf { it.isFinite() && it > 0.0 }
            val aspectRatio = originalWidth / originalHeight
            var width = if (validW != null) min(originalWidth, validW) else originalWidth
            var height = if (validH != null) min(originalHeight, validH) else originalHeight

            val downscale = (validW != null && validW < originalWidth) ||
                    (validH != null && validH < originalHeight)
            if (downscale) {
                val widthForMaxHeight = height * aspectRatio
                val heightForMaxWidth = width / aspectRatio
                if (heightForMaxWidth > height) {
                    width = widthForMaxHeight
                } else {
                    height = heightForMaxWidth
                }
            }
            return width.roundToInt().coerceAtLeast(1) to height.roundToInt().coerceAtLeast(1)
        }

        internal fun calculateSampleSize(
            width: Int,
            height: Int,
            targetWidth: Int,
            targetHeight: Int,
        ): Int {
            if (targetWidth <= 0 || targetHeight <= 0) return 1
            var sampleSize = 1
            if (height > targetHeight || width > targetWidth) {
                val halfHeight = height / 2
                val halfWidth = width / 2
                while (sampleSize <= Int.MAX_VALUE / 2 &&
                    halfHeight / sampleSize >= targetHeight &&
                    halfWidth / sampleSize >= targetWidth
                ) {
                    sampleSize *= 2
                }
            }
            return sampleSize
        }

        private val EXIF_TAGS = listOf(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_SOFTWARE,
            ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_EXPOSURE_PROGRAM,
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            ExifInterface.TAG_APERTURE_VALUE,
            ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
            ExifInterface.TAG_METERING_MODE,
            ExifInterface.TAG_LIGHT_SOURCE,
            ExifInterface.TAG_FLASH,
            ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_WHITE_BALANCE,
            ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
            ExifInterface.TAG_LENS_MAKE,
            ExifInterface.TAG_LENS_MODEL,
            ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE,
            ExifInterface.TAG_GPS_TIMESTAMP,
            ExifInterface.TAG_GPS_DATESTAMP,
            ExifInterface.TAG_GPS_PROCESSING_METHOD,
        )
    }
}
