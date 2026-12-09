package com.kurban.xue_hua_file_operations.gallery

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.kurban.xue_hua_file_operations.models.MediaReadAccess

internal class GalleryPermissionHandler {

    fun galleryPermissionWireName(activity: Activity?, appContext: Context?): String {
        if (Build.VERSION.SDK_INT >= 29) {
            return "granted"
        }
        val ctx = activity ?: appContext ?: return "denied"
        val granted = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            return "granted"
        }
        val requested = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_WRITE_STORAGE_REQUESTED, false)
        val showRationale = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                )
        return if (!requested || showRationale) "denied" else "permanentlyDenied"
    }

    fun markWriteStorageRequested(activity: Activity?, appContext: Context?) {
        val ctx = appContext ?: activity?.applicationContext ?: return
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_WRITE_STORAGE_REQUESTED, true)
        }
    }

    fun requiredReadMediaPermissions(mediaType: String): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                when (mediaType) {
                    "image" -> arrayOf(
                        Manifest.permission.READ_MEDIA_IMAGES,
                        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
                    )

                    "video" -> arrayOf(
                        Manifest.permission.READ_MEDIA_VIDEO,
                        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
                    )

                    else -> arrayOf(
                        Manifest.permission.READ_MEDIA_IMAGES,
                        Manifest.permission.READ_MEDIA_VIDEO,
                        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
                    )
                }
            }

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                when (mediaType) {
                    "image" -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
                    "video" -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
                    else -> arrayOf(
                        Manifest.permission.READ_MEDIA_IMAGES,
                        Manifest.permission.READ_MEDIA_VIDEO,
                    )
                }
            }

            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun mediaReadAccess(act: Activity, mediaType: String): MediaReadAccess {
        fun granted(perm: String): Boolean =
            ContextCompat.checkSelfPermission(act, perm) == PackageManager.PERMISSION_GRANTED

        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                val hasImages = granted(Manifest.permission.READ_MEDIA_IMAGES)
                val hasVideos = granted(Manifest.permission.READ_MEDIA_VIDEO)
                val full = when (mediaType) {
                    "image" -> hasImages
                    "video" -> hasVideos
                    else -> hasImages && hasVideos
                }
                if (full) return MediaReadAccess.FULL
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                    granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                ) {
                    return MediaReadAccess.LIMITED
                }
                if (mediaType == "media" && (hasImages || hasVideos)) {
                    return MediaReadAccess.LIMITED
                }
                MediaReadAccess.DENIED
            }

            else -> {
                if (granted(Manifest.permission.READ_EXTERNAL_STORAGE)) MediaReadAccess.FULL
                else MediaReadAccess.DENIED
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "xue_hua_file_operations"
        private const val KEY_WRITE_STORAGE_REQUESTED = "write_external_storage_requested"
    }
}
