package com.kurban.xue_hua_file_operations.picker.adapter

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.recyclerview.widget.RecyclerView
import com.kurban.xue_hua_file_operations.picker.model.CustomMediaPickerConfig
import com.kurban.xue_hua_file_operations.picker.model.MediaItem
import com.kurban.xue_hua_file_operations.picker.repository.MediaStoreRepository
import kotlin.math.roundToInt

internal class SelectedStripHolder(
    private val container: FrameLayout,
    private val config: CustomMediaPickerConfig,
    private val repository: MediaStoreRepository,
    private val mainHandler: Handler,
    private val currentItemIdProvider: () -> Long?,
    private val onItemSelected: (MediaItem) -> Unit,
) : RecyclerView.ViewHolder(container) {

    private val density = container.resources.displayMetrics.density
    private val imageView = ImageView(container.context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        clipToOutline = true
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 8 * density
            setColor(0x33FFFFFF)
        }
        val pad = (2 * density).roundToInt()
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ).apply {
            setMargins(pad, pad, pad, pad)
        }
    }
    private var boundId: Long = -1L

    init {
        container.addView(imageView)
    }

    fun updateHighlightOnly() {
        val isCurrent = boundId != -1L && currentItemIdProvider() == boundId
        container.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 10 * density
            setColor(Color.TRANSPARENT)
            if (isCurrent) {
                setStroke((2.2f * density).roundToInt(), config.theme.primaryColor)
            }
        }
    }

    fun bind(item: MediaItem) {
        val idChanged = boundId != item.id
        boundId = item.id
        updateHighlightOnly()
        if (idChanged) {
            imageView.setImageBitmap(null)
            repository.loadThumbnail(
                item.uri,
                (120 * density).roundToInt(),
                item.isVideo,
            ) { bmp ->
                mainHandler.post {
                    if (boundId == item.id && bmp != null) {
                        imageView.setImageBitmap(bmp)
                    }
                }
            }
        }
        container.setOnClickListener { onItemSelected(item) }
    }
}
