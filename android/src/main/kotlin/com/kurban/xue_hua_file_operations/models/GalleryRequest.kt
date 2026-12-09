package com.kurban.xue_hua_file_operations.models

/** Request payload for saving an image or video to the system gallery. */
internal data class GalleryRequest(
    val fileName: String,
    val bytes: ByteArray?,
    val sourcePath: String?,
    val type: String,
    val albumName: String?,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as GalleryRequest

        if (fileName != other.fileName) return false
        if (!bytes.contentEquals(other.bytes)) return false
        if (sourcePath != other.sourcePath) return false
        if (type != other.type) return false
        if (albumName != other.albumName) return false

        return true
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + (bytes?.contentHashCode() ?: 0)
        result = 31 * result + sourcePath.hashCode()
        result = 31 * result + type.hashCode()
        result = 31 * result + albumName.hashCode()
        return result
    }
}
