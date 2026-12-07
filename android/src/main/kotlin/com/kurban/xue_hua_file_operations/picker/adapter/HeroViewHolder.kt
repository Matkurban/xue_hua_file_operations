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

internal class HeroViewHolder(
    context: Context,
    private val root: LinearLayout,
    private val config: CustomMediaPickerConfig,
    private val repository: MediaStoreRepository,
    private val mainHandler: Handler,
    private val cellSizePx: Int,
    private val spacingPx: Int,
    private val selectedItemsProvider: () -> List<MediaItem>,
    private val onThumbnailClicked: (MediaItem, Int) -> Unit,
    private val onBadgeClicked: (MediaItem) -> Unit,
    private val onCameraTileCreated: (CameraPreviewTileView) -> Unit,
    private val onCameraTileClicked: () -> Unit,
) : RecyclerView.ViewHolder(root) {

    private val cameraTile = CameraPreviewTileView(context).apply {
        setCameraLabel(config.strings.cameraLabel)
    }
    private val rightColumn = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
    }
    private val rightTiles = ArrayList<MediaTileView>()

    init {
        val heroHeight = cellSizePx * 2 + spacingPx
        cameraTile.layoutParams = LinearLayout.LayoutParams(cellSizePx, heroHeight).apply {
            marginEnd = spacingPx
        }
        cameraTile.setOnClickListener { onCameraTileClicked() }
        root.addView(cameraTile)

        rightColumn.layoutParams = LinearLayout.LayoutParams(0, heroHeight, 1f)
        val rightCols = config.crossAxisCount - 1
        for (r in 0 until 2) {
            val rowLayout = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    cellSizePx,
                ).apply {
                    if (r == 0) bottomMargin = spacingPx
                }
            }
            for (c in 0 until rightCols) {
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
                    layoutParams =
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                            .apply {
                                if (c < rightCols - 1) marginEnd = spacingPx
                            }
                }
                rightTiles.add(tile)
                rowLayout.addView(tile)
            }
            rightColumn.addView(rowLayout)
        }
        root.addView(rightColumn)
        onCameraTileCreated(cameraTile)
        cameraTile.startPreview()
    }

    fun bind(currentItems: List<MediaItem>) {
        cameraTile.startPreview()
        for (idx in rightTiles.indices) {
            rightTiles[idx].bind(currentItems.getOrNull(idx), idx)
        }
    }

    fun refreshBadgesOnly() {
        for (tile in rightTiles) {
            tile.refreshBadgeOnly()
        }
    }
}
