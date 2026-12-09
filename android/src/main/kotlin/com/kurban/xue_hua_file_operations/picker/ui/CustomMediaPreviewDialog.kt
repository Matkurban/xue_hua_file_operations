package com.kurban.xue_hua_file_operations.picker.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.kurban.xue_hua_file_operations.R
import com.kurban.xue_hua_file_operations.picker.adapter.PreviewAdapter
import com.kurban.xue_hua_file_operations.picker.adapter.PreviewHolder
import com.kurban.xue_hua_file_operations.picker.adapter.SelectedStripAdapter
import com.kurban.xue_hua_file_operations.picker.adapter.SelectedStripHolder
import com.kurban.xue_hua_file_operations.picker.model.CustomMediaPickerConfig
import com.kurban.xue_hua_file_operations.picker.model.MediaItem
import com.kurban.xue_hua_file_operations.picker.repository.MediaStoreRepository
import kotlin.math.roundToInt

/**
 * Full-screen immersive native media preview dialog for Android.
 */
class CustomMediaPreviewDialog(
    context: Context,
    private val config: CustomMediaPickerConfig,
    private val repository: MediaStoreRepository,
    private val items: List<MediaItem>,
    initialIndex: Int,
    private val selectedItems: MutableList<MediaItem>,
    private val onToggleSelection: (MediaItem) -> Boolean,
    private val onConfirmSelection: () -> Unit,
) : Dialog(context, android.R.style.Theme_Translucent_NoTitleBar) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val easeOutInterpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    private var currentIndex: Int = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    private var isChromeVisible = true
    private var isDismissing = false
    private var statusBarHeightPx = 0
    private var navBarHeightPx = 0

    private lateinit var rootContainer: FrameLayout
    private lateinit var contentContainer: FrameLayout
    private lateinit var recyclerView: RecyclerView
    private lateinit var topChrome: FrameLayout
    private lateinit var bottomChrome: LinearLayout
    private lateinit var counterView: TextView
    private lateinit var selectBadgeContainer: FrameLayout
    private lateinit var selectBadgeNumber: TextView
    private lateinit var selectBadgeCheck: ImageView
    private lateinit var selectedStripRecycler: RecyclerView
    private lateinit var confirmButton: TextView
    private var activeVideoHolder: PreviewHolder? = null
    private var lastRenderedStripIds: List<Long> = emptyList()

    private lateinit var selectedStripAdapter: SelectedStripAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        configureEdgeToEdgeWindow()

        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).roundToInt()

        selectedStripAdapter = SelectedStripAdapter(
            config = config,
            repository = repository,
            mainHandler = mainHandler,
            selectedItemsProvider = { selectedItems },
            currentItemIdProvider = { items.getOrNull(currentIndex)?.id },
            onItemSelected = { item ->
                val targetIndex = items.indexOfFirst { it.id == item.id }
                if (targetIndex >= 0 && targetIndex != currentIndex) {
                    stopActiveVideo()
                    currentIndex = targetIndex
                    recyclerView.scrollToPosition(targetIndex)
                    refreshControls()
                }
            },
        )

        rootContainer = FrameLayout(context).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
        }

        contentContainer = FrameLayout(context).apply {
            scaleX = 0.93f
            scaleY = 0.93f
            alpha = 0f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        rootContainer.addView(contentContainer)

        recyclerView = RecyclerView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
            adapter = PreviewAdapter(
                items = items,
                repository = repository,
                mainHandler = mainHandler,
                onToggleChrome = { toggleChrome() },
                onVideoStarted = { holder ->
                    if (activeVideoHolder !== holder) {
                        stopActiveVideo()
                        activeVideoHolder = holder
                    }
                },
                onVideoStopped = { holder ->
                    if (activeVideoHolder === holder) {
                        activeVideoHolder = null
                    }
                },
            )
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val snapHelper = PagerSnapHelper()
        snapHelper.attachToRecyclerView(recyclerView)
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    val snapView = snapHelper.findSnapView(rv.layoutManager) ?: return
                    val pos = rv.getChildAdapterPosition(snapView)
                    if (pos in items.indices && pos != currentIndex) {
                        stopActiveVideo()
                        currentIndex = pos
                        refreshControls()
                    }
                }
            }
        })
        contentContainer.addView(recyclerView)

        topChrome = FrameLayout(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP,
            )
        }

        val topRow = FrameLayout(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(52),
            )
        }

        val backButton = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x52000000)
                setStroke(dp(1), 0x26FFFFFF)
            }
            layoutParams =
                FrameLayout.LayoutParams(dp(40), dp(40), Gravity.START or Gravity.CENTER_VERTICAL)
            addView(ImageView(context).apply {
                setImageResource(R.drawable.xh_ic_arrow_back)
                setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
                layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
            })
            setOnClickListener { dismissAnimated() }
        }
        topRow.addView(backButton)

        counterView = TextView(context).apply {
            textSize = 15f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(5), dp(12), dp(5))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14).toFloat()
                setColor(0x48000000)
            }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            )
        }
        topRow.addView(counterView)

        val badgeHitArea = FrameLayout(context).apply {
            layoutParams =
                FrameLayout.LayoutParams(dp(44), dp(44), Gravity.END or Gravity.CENTER_VERTICAL)
            setOnClickListener {
                val item = items.getOrNull(currentIndex) ?: return@setOnClickListener
                if (onToggleSelection(item)) {
                    animateBadgeBounce()
                    refreshControls()
                }
            }
        }
        selectBadgeContainer = FrameLayout(context).apply {
            layoutParams = FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER)
        }
        selectBadgeNumber = TextView(context).apply {
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        selectBadgeCheck = ImageView(context).apply {
            setImageResource(R.drawable.xh_ic_check)
            setColorFilter(config.theme.onPrimaryColor, PorterDuff.Mode.SRC_IN)
            layoutParams = FrameLayout.LayoutParams(dp(17), dp(17), Gravity.CENTER)
            visibility = View.GONE
        }
        selectBadgeContainer.addView(selectBadgeNumber)
        selectBadgeContainer.addView(selectBadgeCheck)
        badgeHitArea.addView(selectBadgeContainer)
        topRow.addView(badgeHitArea)

        topChrome.addView(topRow)
        contentContainer.addView(topChrome)

        bottomChrome = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            )
        }

        selectedStripRecycler = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
            adapter = selectedStripAdapter
            itemAnimator = null
            clipToPadding = false
            setPadding(dp(16), dp(8), dp(16), dp(8))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(68),
            )
        }
        bottomChrome.addView(selectedStripRecycler)

        val actionRow = FrameLayout(context).apply {
            setPadding(dp(16), dp(6), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        confirmButton = TextView(context).apply {
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(config.theme.onPrimaryColor)
            gravity = Gravity.CENTER
            setPadding(dp(22), dp(10), dp(22), dp(10))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(22).toFloat()
                setColor(config.theme.primaryColor)
            }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.CENTER_VERTICAL,
            )
            setOnClickListener {
                if (isDismissing) return@setOnClickListener
                if (!config.multiple && selectedItems.isEmpty()) {
                    items.getOrNull(currentIndex)?.let { onToggleSelection(it) }
                }
                if (selectedItems.isNotEmpty()) {
                    dismissAnimated { onConfirmSelection() }
                }
            }
        }
        actionRow.addView(confirmButton)
        bottomChrome.addView(actionRow)
        contentContainer.addView(bottomChrome)

        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            statusBarHeightPx = bars.top
            navBarHeightPx = bars.bottom
            topChrome.setPadding(dp(14), statusBarHeightPx + dp(6), dp(14), dp(18))
            bottomChrome.setPadding(0, dp(16), 0, navBarHeightPx + dp(4))
            insets
        }

        setContentView(rootContainer)
        setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                dismissAnimated()
                true
            } else {
                false
            }
        }

        recyclerView.scrollToPosition(currentIndex)
        refreshControls()

        rootContainer.post {
            rootContainer.animate()
                .alpha(1f)
                .setDuration(220)
                .setInterpolator(DecelerateInterpolator())
                .start()
            contentContainer.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(240)
                .setInterpolator(easeOutInterpolator)
                .start()
        }
    }

    private fun configureEdgeToEdgeWindow() {
        val win = window ?: return
        win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        WindowCompat.setDecorFitsSystemWindows(win, false)
        win.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        @Suppress("DEPRECATION")
        win.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        win.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            win.attributes = win.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val controller = WindowCompat.getInsetsController(win, win.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
    }

    private fun dismissAnimated(afterDismiss: (() -> Unit)? = null) {
        if (isDismissing) return
        isDismissing = true
        stopActiveVideo()
        rootContainer.animate()
            .alpha(0f)
            .setDuration(190)
            .setInterpolator(DecelerateInterpolator())
            .start()
        contentContainer.animate()
            .alpha(0f)
            .scaleX(0.93f)
            .scaleY(0.93f)
            .setDuration(190)
            .setInterpolator(DecelerateInterpolator())
            .setListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled) {
                        super@CustomMediaPreviewDialog.dismiss()
                        afterDismiss?.invoke()
                    }
                }
            })
            .start()
    }

    override fun dismiss() {
        isDismissing = true
        if (::rootContainer.isInitialized) {
            rootContainer.animate().cancel()
        }
        if (::contentContainer.isInitialized) {
            contentContainer.animate().setListener(null).cancel()
        }
        stopActiveVideo()
        super.dismiss()
    }

    private fun toggleChrome() {
        isChromeVisible = !isChromeVisible
        val targetAlpha = if (isChromeVisible) 1f else 0f
        topChrome.animate().cancel()
        bottomChrome.animate().cancel()
        topChrome.animate().alpha(targetAlpha).setDuration(180).withStartAction {
            if (isChromeVisible) topChrome.visibility = View.VISIBLE
        }.withEndAction {
            if (!isChromeVisible) topChrome.visibility = View.INVISIBLE
        }.start()
        bottomChrome.animate().alpha(targetAlpha).setDuration(180).withStartAction {
            if (isChromeVisible) bottomChrome.visibility = View.VISIBLE
        }.withEndAction {
            if (!isChromeVisible) bottomChrome.visibility = View.INVISIBLE
        }.start()
    }

    private fun animateBadgeBounce() {
        selectBadgeContainer.scaleX = 0.8f
        selectBadgeContainer.scaleY = 0.8f
        selectBadgeContainer.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(180)
            .setInterpolator(easeOutInterpolator)
            .start()
    }

    private fun stopActiveVideo() {
        activeVideoHolder?.resetVideoUi()
        activeVideoHolder = null
    }

    private fun refreshControls() {
        counterView.text = "${currentIndex + 1} / ${items.size}"
        val currentItem = items.getOrNull(currentIndex)
        val selIdx = if (currentItem != null) {
            selectedItems.indexOfFirst { it.id == currentItem.id }
        } else {
            -1
        }
        val limitReached = config.multiple && config.maxFiles != null &&
                selectedItems.size >= config.maxFiles && selIdx < 0

        val density = context.resources.displayMetrics.density
        if (selIdx >= 0) {
            selectBadgeContainer.alpha = 1f
            selectBadgeContainer.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(config.theme.primaryColor)
            }
            if (config.multiple) {
                selectBadgeCheck.visibility = View.GONE
                selectBadgeNumber.visibility = View.VISIBLE
                selectBadgeNumber.text = "${selIdx + 1}"
                selectBadgeNumber.setTextColor(config.theme.onPrimaryColor)
            } else {
                selectBadgeNumber.visibility = View.GONE
                selectBadgeCheck.visibility = View.VISIBLE
            }
        } else {
            selectBadgeNumber.visibility = View.GONE
            selectBadgeCheck.visibility = View.GONE
            selectBadgeContainer.alpha = if (limitReached) 0.45f else 1f
            selectBadgeContainer.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(config.theme.unselectedBadgeFillColor)
                setStroke((2 * density).roundToInt(), config.theme.unselectedBadgeBorderColor)
            }
        }

        val count = selectedItems.size
        confirmButton.text =
            if (count > 0) "${config.strings.done} ($count)" else config.strings.done
        confirmButton.alpha = if (count > 0 || !config.multiple) 1f else 0.78f

        if (config.multiple && selectedItems.isNotEmpty()) {
            selectedStripRecycler.visibility = View.VISIBLE
            val stripIds = selectedItems.map { it.id }
            if (stripIds != lastRenderedStripIds) {
                lastRenderedStripIds = stripIds
                selectedStripAdapter.notifyDataSetChanged()
            } else {
                updateVisibleStripHighlights()
            }
        } else {
            lastRenderedStripIds = emptyList()
            selectedStripRecycler.visibility = View.GONE
        }
    }

    private fun updateVisibleStripHighlights() {
        for (i in 0 until selectedStripRecycler.childCount) {
            val child = selectedStripRecycler.getChildAt(i) ?: continue
            (selectedStripRecycler.getChildViewHolder(child) as? SelectedStripHolder)
                ?.updateHighlightOnly()
        }
    }
}
