package com.kurban.xue_hua_file_operations.picker.adapter

import android.os.Handler
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView
import com.kurban.xue_hua_file_operations.picker.model.MediaItem
import com.kurban.xue_hua_file_operations.picker.repository.MediaStoreRepository

internal class PreviewAdapter(
    private val items: List<MediaItem>,
    private val repository: MediaStoreRepository,
    private val mainHandler: Handler,
    private val onToggleChrome: () -> Unit,
    private val onVideoStarted: (PreviewHolder) -> Unit,
    private val onVideoStopped: (PreviewHolder) -> Unit,
) : RecyclerView.Adapter<PreviewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PreviewHolder {
        val container = FrameLayout(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        return PreviewHolder(
            container = container,
            repository = repository,
            mainHandler = mainHandler,
            onToggleChrome = onToggleChrome,
            onVideoStarted = onVideoStarted,
            onVideoStopped = onVideoStopped,
        )
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: PreviewHolder, position: Int) {
        holder.bind(items[position])
    }
}
