package com.kurban.xue_hua_file_operations.models

/** Result returned after saving media to the system gallery. */
internal data class GallerySaveResult(
    val name: String,
    val path: String?,
    val identifier: String?,
)
