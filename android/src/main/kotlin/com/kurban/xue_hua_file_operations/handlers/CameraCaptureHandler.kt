package com.kurban.xue_hua_file_operations.handlers

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.hardware.camera2.CameraCharacteristics
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.net.toUri
import com.kurban.xue_hua_file_operations.camera.CaptureImageResizer
import com.kurban.xue_hua_file_operations.models.CaptureRequest
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

/**
 * Helper for camera intent preparation, lost-capture state persistence,
 * and post-capture photo resizing / map encoding.
 */
internal class CameraCaptureHandler {

    fun createTempCaptureFile(ctx: Context, isVideo: Boolean): File {
        val dir = File(ctx.cacheDir, CaptureImageResizer.CAPTURE_DIR).apply { mkdirs() }
        return File.createTempFile(
            UUID.randomUUID().toString(),
            if (isVideo) ".mp4" else ".jpg",
            dir
        )
    }

    fun isCameraPermissionDeclared(ctx: Context): Boolean {
        return try {
            val info = if (Build.VERSION.SDK_INT >= 33) {
                ctx.packageManager.getPackageInfo(
                    ctx.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
            }
            info.requestedPermissions?.contains(Manifest.permission.CAMERA) == true
        } catch (_: Exception) {
            false
        }
    }

    fun buildCameraIntent(act: Activity, request: CaptureRequest): Intent {
        val intent = Intent(
            if (request.isVideo) MediaStore.ACTION_VIDEO_CAPTURE else MediaStore.ACTION_IMAGE_CAPTURE,
        )
        if (request.preferredCamera == "front") {
            intent.putExtra(
                "android.intent.extras.CAMERA_FACING",
                CameraCharacteristics.LENS_FACING_FRONT,
            )
            intent.putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
            intent.putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
        } else {
            intent.putExtra(
                "android.intent.extras.CAMERA_FACING",
                CameraCharacteristics.LENS_FACING_BACK,
            )
        }
        request.maxDurationSeconds?.takeIf { it > 0 }?.let {
            if (request.isVideo) intent.putExtra(MediaStore.EXTRA_DURATION_LIMIT, it)
        }
        val uri = FileProvider.getUriForFile(
            act,
            "${act.packageName}.xue_hua_file_operations.fileprovider",
            request.file,
        )
        intent.putExtra(MediaStore.EXTRA_OUTPUT, uri)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        grantCameraUriPermissions(act, intent, uri)
        return intent
    }

    @Suppress("QueryPermissionsNeeded")
    private fun grantCameraUriPermissions(act: Activity, intent: Intent, uri: Uri) {
        val handlers: List<ResolveInfo> = try {
            if (Build.VERSION.SDK_INT >= 33) {
                act.packageManager.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                act.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        } catch (_: Exception) {
            emptyList()
        }
        for (info in handlers) {
            act.grantUriPermission(
                info.activityInfo.packageName,
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }

    fun captureToMap(ctx: Context, request: CaptureRequest): Map<String, Any?> {
        if (!request.file.exists() || request.file.length() == 0L) {
            throw FileNotFoundException("The camera did not produce a file")
        }
        val path = if (request.isVideo) {
            request.file.path
        } else {
            CaptureImageResizer(ctx).resizeIfNeeded(
                request.file.path,
                request.maxWidth,
                request.maxHeight,
                request.imageQuality,
            )
        }
        return fileToMap(File(path), request.withData)
    }

    private fun fileToMap(file: File, withData: Boolean): Map<String, Any?> {
        val bytes = if (withData) file.readBytes() else null
        return mapOf(
            "name" to file.name,
            "size" to (bytes?.size?.toLong() ?: file.length()),
            "path" to file.absolutePath,
            "bytes" to bytes,
            "identifier" to file.toUri().toString(),
        )
    }

    fun saveCaptureState(ctx: Context, request: CaptureRequest) {
        ctx.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_CAPTURE_PATH, request.file.absolutePath)
            putBoolean(KEY_CAPTURE_IS_VIDEO, request.isVideo)
            putBoolean(KEY_CAPTURE_FINISHED, false)
            if (request.maxWidth != null) {
                putString(KEY_CAPTURE_MAX_WIDTH, request.maxWidth.toString())
            } else {
                remove(KEY_CAPTURE_MAX_WIDTH)
            }
            if (request.maxHeight != null) {
                putString(KEY_CAPTURE_MAX_HEIGHT, request.maxHeight.toString())
            } else {
                remove(KEY_CAPTURE_MAX_HEIGHT)
            }
            if (request.imageQuality != null) {
                putInt(KEY_CAPTURE_QUALITY, request.imageQuality)
            } else {
                remove(KEY_CAPTURE_QUALITY)
            }
        }
    }

    fun clearCaptureState(ctx: Context?) {
        ctx?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)?.edit {
            remove(KEY_CAPTURE_PATH)
            remove(KEY_CAPTURE_IS_VIDEO)
            remove(KEY_CAPTURE_FINISHED)
            remove(KEY_CAPTURE_MAX_WIDTH)
            remove(KEY_CAPTURE_MAX_HEIGHT)
            remove(KEY_CAPTURE_QUALITY)
        }
    }

    fun markLostCaptureFinished(ctx: Context?, success: Boolean) {
        val prefs = ctx?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?: return
        val path = prefs.getString(KEY_CAPTURE_PATH, null) ?: return
        if (success) {
            prefs.edit { putBoolean(KEY_CAPTURE_FINISHED, true) }
        } else {
            File(path).delete()
            clearCaptureState(ctx)
        }
    }

    fun consumeLostCaptureRequest(ctx: Context?): CaptureRequest? {
        val prefs = ctx?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?: return null
        val path = prefs.getString(KEY_CAPTURE_PATH, null) ?: return null
        if (!prefs.getBoolean(KEY_CAPTURE_FINISHED, false)) return null
        val isVideo = prefs.getBoolean(KEY_CAPTURE_IS_VIDEO, false)
        val maxWidth = prefs.getString(KEY_CAPTURE_MAX_WIDTH, null)?.toDoubleOrNull()
        val maxHeight = prefs.getString(KEY_CAPTURE_MAX_HEIGHT, null)?.toDoubleOrNull()
        val quality = if (prefs.contains(KEY_CAPTURE_QUALITY)) {
            prefs.getInt(KEY_CAPTURE_QUALITY, 100)
        } else {
            null
        }
        clearCaptureState(ctx)
        return CaptureRequest(
            isVideo = isVideo,
            file = File(path),
            preferredCamera = "rear",
            maxDurationSeconds = null,
            maxWidth = maxWidth,
            maxHeight = maxHeight,
            imageQuality = quality,
            withData = false,
        )
    }

    companion object {
        private const val PREFS_NAME = "xue_hua_file_operations"
        private const val KEY_CAPTURE_PATH = "capture_path"
        private const val KEY_CAPTURE_IS_VIDEO = "capture_is_video"
        private const val KEY_CAPTURE_FINISHED = "capture_finished"
        private const val KEY_CAPTURE_MAX_WIDTH = "capture_max_width"
        private const val KEY_CAPTURE_MAX_HEIGHT = "capture_max_height"
        private const val KEY_CAPTURE_QUALITY = "capture_image_quality"
    }
}
