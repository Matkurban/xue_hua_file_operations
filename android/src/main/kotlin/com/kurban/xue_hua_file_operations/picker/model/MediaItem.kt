package com.kurban.xue_hua_file_operations.picker.model

import android.net.Uri

/**
 * A single image or video entry queried from Android MediaStore.
 * 从 Android MediaStore 查询得到的单条图片或视频媒体项。
 */
data class MediaItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val isVideo: Boolean,
    val durationMs: Long,
    val dateAddedSec: Long,
    val bucketId: String,
    val bucketName: String,
    val size: Long,
)
