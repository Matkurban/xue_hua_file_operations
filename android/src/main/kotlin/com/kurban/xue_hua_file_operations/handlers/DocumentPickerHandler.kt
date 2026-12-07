package com.kurban.xue_hua_file_operations.handlers

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import io.flutter.plugin.common.MethodCall
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

/**
 * Resolves MIME filters, Photo Picker eligibility, and content-URI cache copies.
 */
internal class DocumentPickerHandler {

    fun mimeTypesFromArgs(call: MethodCall): Array<String> {
        return mimeTypesFromLists(
            allowedMimeTypes = call.argument<List<String>>("allowedMimeTypes"),
            allowedExtensions = call.argument<List<String>>("allowedExtensions"),
            type = call.argument<String>("type"),
        )
    }

    fun mimeTypesFromLists(
        allowedMimeTypes: List<String>?,
        allowedExtensions: List<String>?,
        type: String?,
        extensionToMime: (String) -> String? = { ext ->
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        },
    ): Array<String> {
        val merged = mutableListOf<String>()
        allowedMimeTypes?.forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty()) {
                merged.add(trimmed)
            }
        }
        allowedExtensions?.forEach { ext ->
            val clean = ext.trim().trimStart('.').lowercase(Locale.ROOT)
            if (clean.isNotEmpty()) {
                extensionToMime(clean)?.let { merged.add(it) }
            }
        }
        if (merged.isNotEmpty()) {
            return merged.distinct().toTypedArray()
        }
        return when (type) {
            "image" -> arrayOf("image/*")
            "video" -> arrayOf("video/*")
            "media" -> arrayOf("image/*", "video/*")
            "audio" -> arrayOf("audio/*")
            else -> arrayOf("*/*")
        }
    }

    fun photoPickerRequest(call: MethodCall): PickVisualMediaRequest? {
        if (!call.argument<List<String>>("allowedMimeTypes").isNullOrEmpty()) return null
        if (!call.argument<List<String>>("allowedExtensions").isNullOrEmpty()) return null
        val mediaType = when (call.argument<String>("type")) {
            "image" -> ActivityResultContracts.PickVisualMedia.ImageOnly
            "video" -> ActivityResultContracts.PickVisualMedia.VideoOnly
            "media" -> ActivityResultContracts.PickVisualMedia.ImageAndVideo
            else -> return null
        }
        return PickVisualMediaRequest(mediaType)
    }

    fun isCustomMediaPickerRequested(call: MethodCall): Boolean {
        if (photoPickerRequest(call) == null) return false
        val opts = call.argument<Map<*, *>>("mediaPickerOptions") ?: return false
        return (opts["mode"] as? String) == "custom"
    }

    fun uriToMap(ctx: Context, uri: Uri, withData: Boolean): Map<String, Any?> {
        val resolver = ctx.contentResolver
        var name = uri.lastPathSegment ?: "file"
        var size = 0L

        resolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
                if (sizeIndex >= 0) size = cursor.getLong(sizeIndex)
            }
        }

        val cacheFile = copyToCache(ctx, uri, name)
        val bytes: ByteArray? = if (withData) {
            cacheFile.readBytes()
        } else {
            null
        }
        if (!withData && size <= 0) {
            size = cacheFile.length()
        } else if (withData && size <= 0) {
            size = bytes?.size?.toLong() ?: cacheFile.length()
        }

        return mapOf(
            "name" to name,
            "size" to size,
            "path" to cacheFile.absolutePath,
            "bytes" to bytes,
            "identifier" to uri.toString(),
        )
    }

    private fun copyToCache(ctx: Context, uri: Uri, name: String): File {
        val dir = File(ctx.cacheDir, "xue_hua_file_operations")
        if (!dir.exists()) dir.mkdirs()
        val safeName = sanitizeCacheFileName(name)
        val outFile = File(dir, "${UUID.randomUUID()}_$safeName")
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(outFile).use { output ->
                input.copyTo(output)
            }
        } ?: throw IllegalStateException("Unable to open input stream")
        return outFile
    }

    companion object {
        internal fun sanitizeCacheFileName(name: String): String {
            val cleaned = name
                .replace(Regex("[\\\\/\u0000]+"), "_")
                .replace("..", "_")
                .trim()
            return if (cleaned.isEmpty() || cleaned == ".") "file" else cleaned
        }
    }
}
