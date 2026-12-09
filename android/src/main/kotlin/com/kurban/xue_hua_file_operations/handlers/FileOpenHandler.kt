package com.kurban.xue_hua_file_operations.handlers

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel.Result
import java.io.File
import java.util.Locale

/**
 * Handles `openFile` and `openAppSettings` on Android.
 */
internal class FileOpenHandler(
    private val testHooks: TestHookSupport,
) {

    fun openAppSettings(context: Context?, result: Result) {
        if (context == null) {
            result.error("unknown", "Context is not available", null)
            return
        }
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
            result.success(true)
        } catch (_: ActivityNotFoundException) {
            result.error("unsupported", "Unable to open application settings", null)
        }
    }

    fun openFile(activity: Activity?, call: MethodCall, result: Result) {
        val path = call.argument<String>("path")
        val identifier = call.argument<String>("identifier")
        if (testHooks.tryOpenHook(path, identifier, result)) return
        if (activity == null) {
            result.error("unknown", "Activity is not available", null)
            return
        }

        if (path.isNullOrEmpty() && identifier.isNullOrEmpty()) {
            result.error("invalid_args", "Either path or identifier must be provided", null)
            return
        }

        var targetFile: File? = null
        var directUri: Uri? = null

        if (!path.isNullOrEmpty()) {
            when {
                path.startsWith("content://") -> {
                    directUri = path.toUri()
                }

                path.startsWith("file://") -> {
                    val pathFromUri = path.toUri().path
                    if (!pathFromUri.isNullOrEmpty()) {
                        val file = File(pathFromUri)
                        if (file.exists()) {
                            targetFile = file
                        } else if (identifier.isNullOrEmpty()) {
                            result.error("not_found", "File not found: $pathFromUri", null)
                            return
                        }
                    } else if (identifier.isNullOrEmpty()) {
                        result.error("not_found", "File not found: $path", null)
                        return
                    }
                }

                else -> {
                    val file = File(path)
                    if (file.exists()) {
                        targetFile = file
                    } else if (identifier.isNullOrEmpty()) {
                        result.error("not_found", "File not found: $path", null)
                        return
                    }
                }
            }
        }

        if (targetFile == null && directUri == null && !identifier.isNullOrEmpty()) {
            when {
                identifier.startsWith("file://") -> {
                    val pathFromUri = identifier.toUri().path
                    if (!pathFromUri.isNullOrEmpty()) {
                        val file = File(pathFromUri)
                        if (file.exists()) {
                            targetFile = file
                        } else {
                            result.error("not_found", "File not found: $pathFromUri", null)
                            return
                        }
                    }
                }

                !identifier.contains("://") -> {
                    val file = File(identifier)
                    if (file.exists()) {
                        targetFile = file
                    } else {
                        result.error("not_found", "File not found: $identifier", null)
                        return
                    }
                }

                else -> {
                    directUri = identifier.toUri()
                }
            }
        }

        val uri: Uri = when {
            targetFile != null -> {
                try {
                    FileProvider.getUriForFile(
                        activity,
                        "${activity.packageName}.xue_hua_file_operations.fileprovider",
                        targetFile,
                    )
                } catch (e: Exception) {
                    result.error(
                        "io_error",
                        "Unable to share file via FileProvider: ${e.message}",
                        null,
                    )
                    return
                }
            }

            directUri != null -> directUri
            else -> {
                result.error("not_found", "File not found: ${path ?: identifier}", null)
                return
            }
        }

        if (uri.scheme == "file") {
            result.error(
                "io_error",
                "file:// URIs cannot be shared with other apps; use a local path",
                null,
            )
            return
        }

        var mime: String? = null
        try {
            mime = activity.contentResolver.getType(uri)
        } catch (_: Exception) {
        }

        if (mime.isNullOrEmpty() || mime == "*/*" || mime == "application/octet-stream") {
            val name = targetFile?.name
                ?: path?.substringAfterLast('/')
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: ""
            val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (ext.isNotEmpty()) {
                val guessed = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                if (!guessed.isNullOrEmpty()) {
                    mime = guessed
                }
            }
        }

        val finalMime = mime.takeIf { !it.isNullOrEmpty() } ?: "*/*"

        try {
            activity.startActivity(buildViewChooser(activity, uri, finalMime))
            result.success(true)
        } catch (e: ActivityNotFoundException) {
            if (finalMime != "*/*") {
                try {
                    activity.startActivity(buildViewChooser(activity, uri, "*/*"))
                    result.success(true)
                    return
                } catch (_: Exception) {
                }
            }
            result.error("io_error", "Unable to open file: ${e.message}", null)
        } catch (e: Exception) {
            result.error("io_error", "Unable to open file: ${e.message}", null)
        }
    }

    private fun buildViewChooser(act: Activity, uri: Uri, mime: String): Intent {
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            clipData = ClipData.newUri(act.contentResolver, "open_file", uri)
        }
        return Intent.createChooser(viewIntent, null).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            clipData = viewIntent.clipData
        }
    }
}
