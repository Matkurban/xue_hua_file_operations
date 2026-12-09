package com.kurban.xue_hua_file_operations.picker.adapter

import android.content.Context
import android.os.Handler
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import com.kurban.xue_hua_file_operations.picker.model.CustomMediaPickerConfig
import com.kurban.xue_hua_file_operations.picker.model.MediaItem
import com.kurban.xue_hua_file_operations.picker.repository.MediaStoreRepository
import com.kurban.xue_hua_file_operations.picker.ui.CameraPreviewTileView
import com.kurban.xue_hua_file_operations.picker.ui.MediaTileView

internal class MediaGridAdapter(
    private val context: Context,
    private val config: CustomMediaPickerConfig,
    private val repository: MediaStoreRepository,
    private val mainHandler: Handler,
    private val cellSizePx: Int,
    private val spacingPx: Int,
    private val hasHeroCameraHeader: () -> Boolean,
    private val heroRightItemCount: () -> Int,
    private val adapterPositionToItemIndex: (Int) -> Int,
    private val currentItemsProvider: () -> List<MediaItem>,
    private val selectedItemsProvider: () -> List<MediaItem>,
    private val onThumbnailClicked: (MediaItem, Int) -> Unit,
    private val onBadgeClicked: (MediaItem) -> Unit,
    private val onCameraTileCreated: (CameraPreviewTileView) -> Unit,
    private val onCameraTileClicked: () -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    override fun getItemViewType(position: Int): Int {
        return if (hasHeroCameraHeader() && position == 0) TYPE_HERO else TYPE_CELL
    }

    override fun getItemCount(): Int {
        val items = currentItemsProvider()
        return if (hasHeroCameraHeader()) {
            1 + (items.size - heroRightItemCount()).coerceAtLeast(0)
        } else {
            items.size
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return if (viewType == TYPE_HERO) {
            val heroHeight = cellSizePx * 2 + spacingPx
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    heroHeight + spacingPx,
                )
                setPadding(0, 0, 0, spacingPx)
            }
            HeroViewHolder(
                context = context,
                root = row,
                config = config,
                repository = repository,
                mainHandler = mainHandler,
                cellSizePx = cellSizePx,
                spacingPx = spacingPx,
                selectedItemsProvider = selectedItemsProvider,
                onThumbnailClicked = onThumbnailClicked,
                onBadgeClicked = onBadgeClicked,
                onCameraTileCreated = onCameraTileCreated,
                onCameraTileClicked = onCameraTileClicked,
            )
        } else {
            val tile = MediaTileView(
                context = context,
                config = config,
                repository = repository,
                mainHandler = mainHandler,
                cellSizePx = cellSizePx,
                selectedItemsProvider = selectedItemsProvider,
                onThumbnailClicked = onThumbnailClicked,
                onBadgeClicked = onBadgeClicked,
            ).apply {
                layoutParams = RecyclerView.LayoutParams(cellSizePx, cellSizePx).apply {
                    bottomMargin = spacingPx
                }
            }
            CellViewHolder(tile)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val items = currentItemsProvider()
        if (holder is HeroViewHolder) {
            holder.bind(items)
        } else if (holder is CellViewHolder) {
            val itemIdx = adapterPositionToItemIndex(position)
            val item = items.getOrNull(itemIdx)
            val col =
                (if (hasHeroCameraHeader()) position - 1 else position) % config.crossAxisCount
            val lp = holder.tileView.layoutParams as RecyclerView.LayoutParams
            lp.marginEnd = if (col < config.crossAxisCount - 1) spacingPx else 0
            holder.tileView.layoutParams = lp
            holder.tileView.bind(item, itemIdx)
        }
    }

    companion object {
        private const val TYPE_HERO = 0
        private const val TYPE_CELL = 1
    }
}
