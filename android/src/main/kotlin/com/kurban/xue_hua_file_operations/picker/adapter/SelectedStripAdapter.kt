package com.kurban.xue_hua_file_operations.picker.adapter

import android.os.Handler
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView
import com.kurban.xue_hua_file_operations.picker.model.CustomMediaPickerConfig
import com.kurban.xue_hua_file_operations.picker.model.MediaItem
import com.kurban.xue_hua_file_operations.picker.repository.MediaStoreRepository
import kotlin.math.roundToInt

internal class SelectedStripAdapter(
    private val config: CustomMediaPickerConfig,
    private val repository: MediaStoreRepository,
    private val mainHandler: Handler,
    private val selectedItemsProvider: () -> List<MediaItem>,
    private val currentItemIdProvider: () -> Long?,
    private val onItemSelected: (MediaItem) -> Unit,
) : RecyclerView.Adapter<SelectedStripHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SelectedStripHolder {
        val density = parent.resources.displayMetrics.density
        val size = (50 * density).roundToInt()
        val frame = FrameLayout(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(size, size).apply {
                marginEnd = (8 * density).roundToInt()
            }
        }
        return SelectedStripHolder(
            container = frame,
            config = config,
            repository = repository,
            mainHandler = mainHandler,
            currentItemIdProvider = currentItemIdProvider,
            onItemSelected = onItemSelected,
        )
    }

    override fun getItemCount(): Int = selectedItemsProvider().size

    override fun onBindViewHolder(holder: SelectedStripHolder, position: Int) {
        val item = selectedItemsProvider().getOrNull(position) ?: return
        holder.bind(item)
    }
}
