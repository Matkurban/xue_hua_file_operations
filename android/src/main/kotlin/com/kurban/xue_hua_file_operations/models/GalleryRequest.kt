package com.kurban.xue_hua_file_operations.models

/** Request payload for saving an image or video to the system gallery. */
internal data class GalleryRequest(
    val fileName: String,
    val bytes: ByteArray?,
    val sourcePath: String?,
    val type: String,
    val albumName: String?,
)
