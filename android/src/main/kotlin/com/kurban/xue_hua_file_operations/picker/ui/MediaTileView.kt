package com.kurban.xue_hua_file_operations.picker.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.kurban.xue_hua_file_operations.R
import com.kurban.xue_hua_file_operations.picker.model.CustomMediaPickerConfig
import com.kurban.xue_hua_file_operations.picker.model.MediaItem
import com.kurban.xue_hua_file_operations.picker.repository.MediaStoreRepository
import kotlin.math.roundToInt

/**
 * Reusable media thumbnail cell view that keeps its ImageView and badge
 * views allocated across binds so toggling selection never flickers.
 */
@SuppressLint("ViewConstructor")
internal class MediaTileView(
    context: Context,
    private val config: CustomMediaPickerConfig,
    private val repository: MediaStoreRepository,
    private val mainHandler: Handler,
    private val cellSizePx: Int,
    private val selectedItemsProvider: () -> List<MediaItem>,
    private val onThumbnailClicked: (MediaItem, Int) -> Unit,
    private val onBadgeClicked: (MediaItem) -> Unit,
) : FrameLayout(context) {

    private val density = context.resources.displayMetrics.density
    private val imageView = ImageView(context)
    private val durationView = TextView(context)
    private val badgeHitArea = FrameLayout(context)
    private val badgeCircle = FrameLayout(context)
    private val badgeNumber = TextView(context)
    private val badgeCheck = ImageView(context)

    private var boundItem: MediaItem? = null
    private var boundItemIndex: Int = -1

    init {
        setBackgroundColor(0x22888888)
        imageView.apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            setOnClickListener {
                val item = boundItem ?: return@setOnClickListener
                onThumbnailClicked(item, boundItemIndex)
            }
        }
        addView(imageView)

        durationView.apply {
            textSize = 11f
            setTextColor(Color.WHITE)
            setPadding(
                (6 * density).roundToInt(),
                (2 * density).roundToInt(),
                (6 * density).roundToInt(),
                (2 * density).roundToInt(),
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 6 * density
                setColor(0x88000000.toInt())
            }
            visibility = View.GONE
            layoutParams = LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.START,
            ).apply {
                marginStart = (5 * density).roundToInt()
                bottomMargin = (5 * density).roundToInt()
            }
        }
        addView(durationView)

        val hitSize = (38 * density).roundToInt()
        val badgeSize = (24 * density).roundToInt()
        badgeHitArea.apply {
            layoutParams = LayoutParams(hitSize, hitSize, Gravity.TOP or Gravity.END)
            setOnClickListener {
                val item = boundItem ?: return@setOnClickListener
                onBadgeClicked(item)
            }
        }
        badgeCircle.layoutParams =
            LayoutParams(badgeSize, badgeSize, Gravity.TOP or Gravity.END).apply {
                topMargin = (6 * density).roundToInt()
                marginEnd = (6 * density).roundToInt()
            }
        badgeNumber.apply {
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(config.theme.onPrimaryColor)
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        badgeCheck.apply {
            setImageResource(R.drawable.xh_ic_check)
            setColorFilter(config.theme.onPrimaryColor, PorterDuff.Mode.SRC_IN)
            val iconPx = (15 * density).roundToInt()
            visibility = View.GONE
            layoutParams = LayoutParams(iconPx, iconPx, Gravity.CENTER)
        }
        badgeCircle.addView(badgeNumber)
        badgeCircle.addView(badgeCheck)
        badgeHitArea.addView(badgeCircle)
        addView(badgeHitArea)
    }

    fun bind(item: MediaItem?, itemIndex: Int) {
        if (item == null) {
            boundItem = null
            boundItemIndex = -1
            visibility = View.INVISIBLE
            return
        }
        visibility = View.VISIBLE
        val itemChanged = boundItem?.id != item.id
        boundItem = item
        boundItemIndex = itemIndex

        if (itemChanged) {
            imageView.setImageBitmap(null)
            val targetId = item.id
            repository.loadThumbnail(
                item.uri,
                (cellSizePx * 1.5f).roundToInt().coerceAtLeast(1),
                item.isVideo,
            ) { bmp ->
                mainHandler.post {
                    if (boundItem?.id == targetId && bmp != null) {
                        imageView.setImageBitmap(bmp)
                    }
                }
            }
            if (item.isVideo) {
                durationView.text = MediaStoreRepository.formatDuration(item.durationMs)
                durationView.visibility = View.VISIBLE
            } else {
                durationView.visibility = View.GONE
            }
        }
        refreshBadgeOnly()
    }

    @SuppressLint("SetTextI18n")
    fun refreshBadgeOnly() {
        val item = boundItem ?: return
        val selected = selectedItemsProvider()
        val selIdx = selected.indexOfFirst { it.id == item.id }
        val isLimitDisabled = config.multiple && config.maxFiles != null &&
                selected.size >= config.maxFiles && selIdx < 0

        imageView.alpha = if (isLimitDisabled) 0.38f else 1f
        badgeCircle.alpha = if (isLimitDisabled) 0.45f else 1f

        if (selIdx >= 0) {
            badgeCircle.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(config.theme.primaryColor)
            }
            if (config.multiple) {
                badgeCheck.visibility = View.GONE
                badgeNumber.visibility = View.VISIBLE
                badgeNumber.text = "${selIdx + 1}"
            } else {
                badgeNumber.visibility = View.GONE
                badgeCheck.visibility = View.VISIBLE
            }
        } else {
            badgeNumber.visibility = View.GONE
            badgeCheck.visibility = View.GONE
            badgeCircle.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(config.theme.unselectedBadgeFillColor)
                setStroke(
                    (1.8f * density).roundToInt(),
                    config.theme.unselectedBadgeBorderColor,
                )
            }
        }
    }
}
