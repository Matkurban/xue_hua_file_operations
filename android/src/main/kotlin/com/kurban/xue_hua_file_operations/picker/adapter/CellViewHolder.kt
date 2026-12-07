package com.kurban.xue_hua_file_operations.picker.adapter

import androidx.recyclerview.widget.RecyclerView
import com.kurban.xue_hua_file_operations.picker.ui.MediaTileView

internal class CellViewHolder(val tileView: MediaTileView) : RecyclerView.ViewHolder(tileView) {
    fun refreshBadgeOnly() = tileView.refreshBadgeOnly()
}
