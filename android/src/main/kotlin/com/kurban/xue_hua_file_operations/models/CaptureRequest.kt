package com.kurban.xue_hua_file_operations.models

import java.io.File

/** A camera capture waiting for the camera app or permission result. */
internal data class CaptureRequest(
    val isVideo: Boolean,
    val file: File,
    val preferredCamera: String,
    val maxDurationSeconds: Int?,
    val maxWidth: Double?,
    val maxHeight: Double?,
    val imageQuality: Int?,
    val withData: Boolean,
)
