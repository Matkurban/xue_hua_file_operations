package com.kurban.xue_hua_file_operations.handlers

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.util.Locale

/**
 * Handles MIME resolution and content-URI writing for `saveFile`.
 */
internal class FileSaveHandler {

    fun sanitizeFileName(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") {
            throw IllegalArgumentException("fileName must be a non-empty file name")
        }
        if (trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains('\u0000')) {
            throw IllegalArgumentException("fileName cannot contain path separators")
        }
        return trimmed
    }

    fun guessMime(fileName: String, extensions: List<String>?): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
        }
        val first = extensions
            ?.asSequence()
            ?.map { it.trim().trimStart('.').lowercase(Locale.ROOT) }
            ?.firstOrNull { it.isNotEmpty() }
        if (!first.isNullOrEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(first)?.let { return it }
        }
        return "application/octet-stream"
    }

    fun writeToUri(ctx: Context, uri: Uri, bytes: ByteArray?, sourcePath: String?) {
        ctx.contentResolver.openOutputStream(uri)?.use { out ->
            if (bytes != null) {
                out.write(bytes)
            } else {
                val source = sourcePath
                    ?: throw IllegalArgumentException("sourcePath missing")
                val sourceFile = File(source)
                if (!sourceFile.exists()) {
                    throw FileNotFoundException("File not found: $source")
                }
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
            }
        } ?: throw IllegalStateException("Unable to open output stream")
    }
}
