package com.kurban.xue_hua_file_operations.picker.adapter

import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.VideoView
import androidx.recyclerview.widget.RecyclerView
import com.kurban.xue_hua_file_operations.R
import com.kurban.xue_hua_file_operations.picker.model.MediaItem
import com.kurban.xue_hua_file_operations.picker.repository.MediaStoreRepository
import com.kurban.xue_hua_file_operations.picker.ui.ZoomablePreviewImageView
import kotlin.math.roundToInt

internal class PreviewHolder(
    private val container: FrameLayout,
    private val repository: MediaStoreRepository,
    private val mainHandler: Handler,
    private val onToggleChrome: () -> Unit,
    private val onVideoStarted: (PreviewHolder) -> Unit,
    private val onVideoStopped: (PreviewHolder) -> Unit,
) : RecyclerView.ViewHolder(container) {

    private val imageView = ZoomablePreviewImageView(container.context) {
        onToggleChrome()
    }.apply {
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    }

    private val videoView = VideoView(container.context).apply {
        visibility = View.GONE
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER,
        )
    }

    private val playButton = FrameLayout(container.context).apply {
        val density = container.resources.displayMetrics.density
        val size = (66 * density).roundToInt()
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x78000000)
            setStroke((1.5f * density).roundToInt(), 0x55FFFFFF)
        }
        layoutParams = FrameLayout.LayoutParams(size, size, Gravity.CENTER)
        addView(ImageView(container.context).apply {
            setImageResource(R.drawable.xh_ic_play_arrow)
            setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
            val iconPx = (34 * density).roundToInt()
            layoutParams = FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER)
        })
        visibility = View.GONE
    }

    private var boundItem: MediaItem? = null

    init {
        container.addView(imageView)
        container.addView(videoView)
        container.addView(playButton)
    }

    fun resetVideoUi() {
        try {
            videoView.setOnCompletionListener(null)
            videoView.setOnErrorListener(null)
            videoView.stopPlayback()
        } catch (_: Exception) {
        }
        videoView.visibility = View.GONE
        imageView.visibility = View.VISIBLE
        playButton.visibility = if (boundItem?.isVideo == true) View.VISIBLE else View.GONE
    }

    fun bind(item: MediaItem) {
        boundItem = item
        resetVideoUi()
        imageView.resetZoom(animated = false)
        imageView.setImageBitmap(null)
        playButton.visibility = if (item.isVideo) View.VISIBLE else View.GONE

        val maxDim = maxOf(
            container.resources.displayMetrics.widthPixels,
            container.resources.displayMetrics.heightPixels,
        ).coerceAtMost(1920)
        val targetId = item.id
        repository.loadPreviewBitmap(item.uri, maxDim, item.isVideo) { bmp ->
            mainHandler.post {
                if (boundItem?.id == targetId && bmp != null) {
                    imageView.setImageBitmap(bmp)
                }
            }
        }

        playButton.setOnClickListener {
            onVideoStarted(this)
            imageView.visibility = View.GONE
            playButton.visibility = View.GONE
            videoView.visibility = View.VISIBLE
            videoView.setVideoURI(item.uri)
            videoView.setOnCompletionListener {
                resetVideoUi()
                onVideoStopped(this)
            }
            videoView.setOnErrorListener { _, _, _ ->
                resetVideoUi()
                onVideoStopped(this)
                true
            }
            videoView.start()
        }

        videoView.setOnClickListener {
            if (videoView.isPlaying) {
                videoView.pause()
                playButton.visibility = View.VISIBLE
            } else {
                videoView.start()
                playButton.visibility = View.GONE
            }
        }
    }
}
