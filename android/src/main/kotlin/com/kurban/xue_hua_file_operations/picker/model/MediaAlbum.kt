package com.kurban.xue_hua_file_operations.picker.model

import android.net.Uri

/**
 * A virtual or device album bucket displayed in the album selector popover.
 * 相册下拉浮窗中展示的虚拟相册或设备相册分组。
 */
data class MediaAlbum(
    val id: String,
    val name: String,
    val count: Int,
    val coverUri: Uri?,
    val coverIsVideo: Boolean = false,
    val isAllMedia: Boolean = false,
    val isAllVideos: Boolean = false,
) {
    companion object {
        const val ID_ALL_MEDIA = "__all_media__"
        const val ID_ALL_VIDEOS = "__all_videos__"
    }
}
