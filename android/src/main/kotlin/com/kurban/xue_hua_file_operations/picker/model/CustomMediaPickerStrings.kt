package com.kurban.xue_hua_file_operations.picker.model

import java.util.Locale

/**
 * Resolved localized strings for the Android custom media picker.
 * Android 自定义媒体选择器的已解析本地化文案。
 */
data class CustomMediaPickerStrings(
    val galleryTitle: String,
    val allMedia: String,
    val allVideos: String,
    val openInOtherApp: String,
    val done: String,
    val cancel: String,
    val maxSelectionReached: String,
    val limitedAccessHint: String,
    val managePermission: String,
    val permissionDeniedMessage: String,
    val openSettings: String,
    val emptyAlbum: String,
    val cameraLabel: String,
) {
    companion object {
        fun fromMap(map: Map<*, *>?): CustomMediaPickerStrings {
            val isZh = Locale.getDefault().language.lowercase(Locale.ROOT).startsWith("zh")
            fun str(key: String, zhDefault: String, enDefault: String): String {
                val custom = map?.get(key) as? String
                if (!custom.isNullOrEmpty()) return custom
                return if (isZh) zhDefault else enDefault
            }

            return CustomMediaPickerStrings(
                galleryTitle = str("galleryTitle", "相册", "Gallery"),
                allMedia = str("allMedia", "所有媒体", "All Media"),
                allVideos = str("allVideos", "所有视频", "All Videos"),
                openInOtherApp = str("openInOtherApp", "使用其它应用打开…", "Open in other app…"),
                done = str("done", "完成", "Done"),
                cancel = str("cancel", "取消", "Cancel"),
                maxSelectionReached = str(
                    "maxSelectionReached",
                    "最多只能选择 {max} 个文件",
                    "You can select up to {max} items",
                ),
                limitedAccessHint = str(
                    "limitedAccessHint",
                    "已授权访问部分照片和视频",
                    "Limited access to selected photos and videos",
                ),
                managePermission = str("managePermission", "管理", "Manage"),
                permissionDeniedMessage = str(
                    "permissionDeniedMessage",
                    "需要相册访问权限以浏览图片和视频",
                    "Photo library permission is required to browse media",
                ),
                openSettings = str("openSettings", "前往设置", "Open Settings"),
                emptyAlbum = str("emptyAlbum", "暂无媒体文件", "No media found"),
                cameraLabel = str("cameraLabel", "拍摄", "Camera"),
            )
        }
    }
}
