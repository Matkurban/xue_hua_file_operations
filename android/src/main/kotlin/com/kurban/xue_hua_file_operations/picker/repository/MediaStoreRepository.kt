package com.kurban.xue_hua_file_operations.picker.repository

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.exifinterface.media.ExifInterface
import com.kurban.xue_hua_file_operations.picker.model.CustomMediaPickerStrings
import com.kurban.xue_hua_file_operations.picker.model.MediaAlbum
import com.kurban.xue_hua_file_operations.picker.model.MediaItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * Queries albums and media items from Android [MediaStore] and manages an
 * in-memory LRU thumbnail cache for smooth grid scrolling.
 */
class MediaStoreRepository(context: Context) {

    private val appContext: Context = context.applicationContext
    private val thumbnailExecutor: ExecutorService = Executors.newFixedThreadPool(4)

    private val cacheSizeKb: Int =
        ((Runtime.getRuntime().maxMemory() / 1024L) / 8L).toInt().coerceIn(4096, 32768)

    private val thumbnailCache = object : LruCache<String, Bitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    fun loadMediaAndAlbums(
        mediaType: String,
        strings: CustomMediaPickerStrings,
    ): Pair<List<MediaAlbum>, Map<String, List<MediaItem>>> {
        val allItems = queryItems(mediaType)
        val bucketItems = LinkedHashMap<String, MutableList<MediaItem>>()
        val bucketNames = HashMap<String, String>()
        val videoItems = ArrayList<MediaItem>()

        for (item in allItems) {
            if (item.isVideo) {
                videoItems.add(item)
            }
            val list = bucketItems.getOrPut(item.bucketId) { ArrayList() }
            list.add(item)
            bucketNames.putIfAbsent(item.bucketId, item.bucketName)
        }

        val albums = ArrayList<MediaAlbum>()
        val itemsByAlbum = HashMap<String, List<MediaItem>>()

        val firstAll = allItems.firstOrNull()
        albums.add(
            MediaAlbum(
                id = MediaAlbum.ID_ALL_MEDIA,
                name = strings.allMedia,
                count = allItems.size,
                coverUri = firstAll?.uri,
                coverIsVideo = firstAll?.isVideo == true,
                isAllMedia = true,
            ),
        )
        itemsByAlbum[MediaAlbum.ID_ALL_MEDIA] = allItems

        if (mediaType == "media" && videoItems.isNotEmpty()) {
            val firstVideo = videoItems.firstOrNull()
            albums.add(
                MediaAlbum(
                    id = MediaAlbum.ID_ALL_VIDEOS,
                    name = strings.allVideos,
                    count = videoItems.size,
                    coverUri = firstVideo?.uri,
                    coverIsVideo = true,
                    isAllVideos = true,
                ),
            )
            itemsByAlbum[MediaAlbum.ID_ALL_VIDEOS] = videoItems
        }

        val sortedBuckets = bucketItems.entries.sortedByDescending { it.value.size }
        for ((bucketId, list) in sortedBuckets) {
            val first = list.firstOrNull()
            albums.add(
                MediaAlbum(
                    id = bucketId,
                    name = bucketNames[bucketId] ?: "Album",
                    count = list.size,
                    coverUri = first?.uri,
                    coverIsVideo = first?.isVideo == true,
                ),
            )
            itemsByAlbum[bucketId] = list
        }

        return albums to itemsByAlbum
    }

    private fun queryItems(mediaType: String): List<MediaItem> {
        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.MediaColumns.DURATION,
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        )

        val selection = when (mediaType) {
            "image" -> "${MediaStore.Files.FileColumns.MEDIA_TYPE} = ${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE}"
            "video" -> "${MediaStore.Files.FileColumns.MEDIA_TYPE} = ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO}"
            else -> "(${MediaStore.Files.FileColumns.MEDIA_TYPE} = ${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE} OR " +
                    "${MediaStore.Files.FileColumns.MEDIA_TYPE} = ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO})"
        }

        val sortOrder =
            "${MediaStore.Files.FileColumns.DATE_ADDED} DESC, ${MediaStore.Files.FileColumns._ID} DESC"
        val items = ArrayList<MediaItem>()

        appContext.contentResolver.query(collection, projection, selection, null, sortOrder)
            ?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val typeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
                val dateCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_ADDED)
                val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val durationCol = cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)
                val bucketIdCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_ID)
                val bucketNameCol =
                    cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val type = cursor.getInt(typeCol)
                    val isVideo = type == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val contentUri = ContentUris.withAppendedId(
                        if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        id,
                    )
                    val name =
                        if (nameCol >= 0) cursor.getString(nameCol) ?: "media_$id" else "media_$id"
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "" else ""
                    val dateAdded = if (dateCol >= 0) cursor.getLong(dateCol) else 0L
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    val duration =
                        if (isVideo && durationCol >= 0) cursor.getLong(durationCol) else 0L
                    val bucketId =
                        if (bucketIdCol >= 0) cursor.getString(bucketIdCol) ?: "other" else "other"
                    val bucketName = if (bucketNameCol >= 0) cursor.getString(bucketNameCol)
                        ?: "Other" else "Other"

                    items.add(
                        MediaItem(
                            id = id,
                            uri = contentUri,
                            displayName = name,
                            mimeType = mime,
                            isVideo = isVideo,
                            durationMs = duration,
                            dateAddedSec = dateAdded,
                            bucketId = bucketId,
                            bucketName = bucketName,
                            size = size,
                        ),
                    )
                }
            }
        return items
    }

    fun loadThumbnail(
        uri: Uri,
        sizePx: Int,
        isVideo: Boolean,
        onLoaded: (Bitmap?) -> Unit,
    ) {
        val safeSize = sizePx.coerceAtLeast(1)
        val key = "${uri}_${safeSize}"
        thumbnailCache.get(key)?.let { cached ->
            if (!cached.isRecycled) {
                onLoaded(cached)
                return
            }
        }
        if (thumbnailExecutor.isShutdown) {
            onLoaded(null)
            return
        }
        try {
            thumbnailExecutor.execute {
                val bmp = decodeThumbnail(uri, safeSize, isVideo)
                if (bmp != null) {
                    thumbnailCache.put(key, bmp)
                }
                onLoaded(bmp)
            }
        } catch (_: RejectedExecutionException) {
            onLoaded(null)
        }
    }

    fun loadPreviewBitmap(
        uri: Uri,
        maxDimensionPx: Int,
        isVideo: Boolean,
        onLoaded: (Bitmap?) -> Unit,
    ) {
        val safeDim = maxDimensionPx.coerceAtLeast(1)
        if (thumbnailExecutor.isShutdown) {
            onLoaded(null)
            return
        }
        try {
            thumbnailExecutor.execute {
                val bmp = if (isVideo) {
                    decodeThumbnail(uri, safeDim.coerceAtMost(1080), isVideo = true)
                } else {
                    decodeSampledImage(uri, safeDim)
                }
                onLoaded(bmp)
            }
        } catch (_: RejectedExecutionException) {
            onLoaded(null)
        }
    }

    private fun decodeThumbnail(uri: Uri, sizePx: Int, isVideo: Boolean): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appContext.contentResolver.loadThumbnail(uri, Size(sizePx, sizePx), null)
            } else if (isVideo) {
                val id = ContentUris.parseId(uri)
                @Suppress("DEPRECATION")
                MediaStore.Video.Thumbnails.getThumbnail(
                    appContext.contentResolver,
                    id,
                    MediaStore.Video.Thumbnails.MINI_KIND,
                    null,
                )
            } else {
                decodeSampledImage(uri, sizePx)
            }
        } catch (_: Exception) {
            if (!isVideo) decodeSampledImage(uri, sizePx) else null
        }
    }

    private fun decodeSampledImage(uri: Uri, maxDim: Int): Bitmap? {
        if (maxDim <= 0) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            appContext.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var inSample = 1
            while (inSample <= Int.MAX_VALUE / 2 &&
                (bounds.outWidth / inSample > maxDim * 2 || bounds.outHeight / inSample > maxDim * 2)
            ) {
                inSample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = inSample }
            val decoded = appContext.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null
            val scaled = if (decoded.width > maxDim || decoded.height > maxDim) {
                val scale = maxDim.toFloat() / maxOf(decoded.width, decoded.height)
                val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                ThumbnailUtils.extractThumbnail(
                    decoded,
                    targetW,
                    targetH,
                    ThumbnailUtils.OPTIONS_RECYCLE_INPUT,
                ) ?: decoded
            } else {
                decoded
            }
            applyExifOrientation(uri, scaled)
        } catch (_: Exception) {
            null
        }
    }

    private fun applyExifOrientation(uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = try {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }

        return try {
            val rotated = Bitmap.createBitmap(
                bitmap,
                0,
                0,
                bitmap.width,
                bitmap.height,
                matrix,
                true,
            )
            if (rotated !== bitmap) {
                bitmap.recycle()
            }
            rotated
        } catch (_: Exception) {
            bitmap
        }
    }

    fun release() {
        thumbnailExecutor.shutdownNow()
        thumbnailCache.evictAll()
    }

    companion object {
        fun formatDuration(durationMs: Long): String {
            val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
            val hours = totalSec / 3600L
            val minutes = (totalSec % 3600L) / 60L
            val seconds = totalSec % 60L
            return if (hours > 0) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%d:%02d", minutes, seconds)
            }
        }

        fun formatMonthYear(dateAddedSec: Long): String {
            if (dateAddedSec <= 0L) return ""
            val date = Date(dateAddedSec * 1000L)
            val locale = Locale.getDefault()
            return SimpleDateFormat("MMMM yyyy", locale).format(date)
        }
    }
}
