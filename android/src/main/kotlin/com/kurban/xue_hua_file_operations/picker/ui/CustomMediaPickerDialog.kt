package com.kurban.xue_hua_file_operations.picker.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kurban.xue_hua_file_operations.R
import com.kurban.xue_hua_file_operations.picker.adapter.CellViewHolder
import com.kurban.xue_hua_file_operations.picker.adapter.HeroViewHolder
import com.kurban.xue_hua_file_operations.picker.adapter.MediaGridAdapter
import com.kurban.xue_hua_file_operations.picker.model.CustomMediaPickerConfig
import com.kurban.xue_hua_file_operations.picker.model.MediaAlbum
import com.kurban.xue_hua_file_operations.picker.model.MediaItem
import com.kurban.xue_hua_file_operations.picker.repository.MediaStoreRepository
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Customizable native sheet-style media picker for Android.
 */
class CustomMediaPickerDialog(
    private val hostActivity: Activity,
    private val config: CustomMediaPickerConfig,
    private var isLimitedAccess: Boolean,
    private var isPermissionDenied: Boolean,
    private val onResult: (List<Uri>?) -> Unit,
    private val onOpenInOtherApp: () -> Unit,
    private val onLaunchCamera: () -> Unit,
    private val onManageLimitedPermission: () -> Unit,
    private val onOpenAppSettings: () -> Unit,
    private val onRecheckPermission: () -> Pair<Boolean, Boolean>,
) : Dialog(hostActivity, android.R.style.Theme_Translucent_NoTitleBar) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val repository = MediaStoreRepository(hostActivity)
    private val sheetInterpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)

    private var albums: List<MediaAlbum> = emptyList()
    private var itemsByAlbum: Map<String, List<MediaItem>> = emptyMap()
    private var currentAlbumId: String = MediaAlbum.ID_ALL_MEDIA
    private var currentItems: List<MediaItem> = emptyList()
    private val selectedItems = ArrayList<MediaItem>()

    private var deliveredResult = false
    private var isDismissing = false
    private var suppressCallbacksOnDetach = false
    private var currentSheetOffsetY = 0f
    private var currentCornerRadiusPx = 0f
    private var collapsedTopOffsetPx = 0f
    private var screenHeightPx = 0
    private var screenWidthPx = 0
    private var cellSizePx = 0
    private var spacingPx = 0
    private var statusBarHeightPx = 0
    private var navBarHeightPx = 0

    private lateinit var scrimView: View
    private lateinit var sheetContainer: SheetGestureContainer
    private lateinit var dragHandlePill: View
    private lateinit var limitedBanner: LinearLayout
    private lateinit var topBarContainer: FrameLayout
    private lateinit var albumTitleText: TextView
    private lateinit var recyclerView: RecyclerView
    private lateinit var emptyStateContainer: LinearLayout
    private lateinit var bottomConfirmBar: FrameLayout
    private lateinit var confirmButton: TextView
    private lateinit var fastScrollThumb: FrameLayout
    private lateinit var dateBubbleView: TextView
    private var activeCameraTile: CameraPreviewTileView? = null
    private var activePopup: PopupWindow? = null
    private var activePreviewDialog: CustomMediaPreviewDialog? = null
    private var activeToast: Toast? = null
    private var sheetAnimator: ValueAnimator? = null

    private lateinit var gridAdapter: MediaGridAdapter
    private val hideDateBubbleRunnable = Runnable {
        dateBubbleView.animate().alpha(0f).setDuration(180).withEndAction {
            if (dateBubbleView.alpha <= 0.01f) {
                dateBubbleView.visibility = View.GONE
            }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        configureEdgeToEdgeWindow()

        val metrics = hostActivity.resources.displayMetrics
        val density = metrics.density
        screenHeightPx = metrics.heightPixels
        screenWidthPx = metrics.widthPixels
        spacingPx = (config.theme.gridSpacingDp * density).roundToInt().coerceAtLeast(0)
        cellSizePx =
            ((screenWidthPx - spacingPx * (config.crossAxisCount - 1)) / config.crossAxisCount)
                .coerceAtLeast(1)
        collapsedTopOffsetPx = screenHeightPx * 0.42f

        gridAdapter = MediaGridAdapter(
            context = hostActivity,
            config = config,
            repository = repository,
            mainHandler = mainHandler,
            cellSizePx = cellSizePx,
            spacingPx = spacingPx,
            hasHeroCameraHeader = { hasHeroCameraHeader() },
            heroRightItemCount = { heroRightItemCount() },
            adapterPositionToItemIndex = { pos -> adapterPositionToItemIndex(pos) },
            currentItemsProvider = { currentItems },
            selectedItemsProvider = { selectedItems },
            onThumbnailClicked = { item, index -> onThumbnailClicked(item, index) },
            onBadgeClicked = { item -> onBadgeClicked(item) },
            onCameraTileCreated = { tile -> activeCameraTile = tile },
            onCameraTileClicked = { handleLaunchCameraClick() },
        )

        val root = FrameLayout(hostActivity).apply {
            clipChildren = false
            clipToPadding = false
        }

        scrimView = View(hostActivity).apply {
            setBackgroundColor(config.theme.scrimColor)
            alpha = 0f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setOnClickListener { dismissAnimated() }
        }
        root.addView(scrimView)

        sheetContainer = SheetGestureContainer(
            context = hostActivity,
            isDismissingProvider = { isDismissing },
            currentSheetOffsetProvider = { currentSheetOffsetY },
            collapsedTopOffsetProvider = { collapsedTopOffsetPx },
            screenHeightProvider = { screenHeightPx },
            statusBarHeightProvider = { statusBarHeightPx },
            canGridScrollUpProvider = { recyclerView.canScrollVertically(-1) },
            ignoredViewsProvider = { listOf(fastScrollThumb, bottomConfirmBar) },
            onCancelAnimations = { sheetAnimator?.cancel() },
            onDismissPopups = { activePopup?.dismiss() },
            onApplyOffset = { offset -> applySheetOffset(offset) },
            onAnimateToOffset = { offset -> animateSheetToOffset(offset) },
            onDismissAnimated = { dismissAnimated() },
        ).apply {
            setBackgroundColor(config.theme.backgroundColor)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    val r = currentCornerRadiusPx
                    outline.setRoundRect(0, 0, view.width, view.height + r.roundToInt(), r)
                }
            }
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        root.addView(sheetContainer)

        val gridLayoutManager = GridLayoutManager(hostActivity, config.crossAxisCount).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int {
                    return if (hasHeroCameraHeader() && position == 0) config.crossAxisCount else 1
                }
            }
        }
        recyclerView = RecyclerView(hostActivity).apply {
            layoutManager = gridLayoutManager
            adapter = gridAdapter
            itemAnimator = null
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setPadding(0, dp(24), 0, dp(88))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        attachScrollListeners()
        sheetContainer.addView(recyclerView)

        emptyStateContainer = buildEmptyOrDeniedView(density)
        sheetContainer.addView(emptyStateContainer)

        dragHandlePill = View(hostActivity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 3 * density
                setColor(config.theme.handleColor)
            }
            layoutParams = FrameLayout.LayoutParams(
                (40 * density).roundToInt(),
                (5 * density).roundToInt(),
                Gravity.TOP or Gravity.CENTER_HORIZONTAL,
            ).apply {
                topMargin = (10 * density).roundToInt()
            }
        }
        sheetContainer.addView(dragHandlePill)

        limitedBanner = buildLimitedAccessBanner(density)
        limitedBanner.visibility =
            if (isLimitedAccess && !isPermissionDenied) View.VISIBLE else View.GONE
        sheetContainer.addView(limitedBanner)

        topBarContainer = buildFloatingTopBar(density)
        sheetContainer.addView(topBarContainer)

        buildFastScrollerOverlays(sheetContainer, density)

        bottomConfirmBar = buildBottomConfirmBar(density)
        root.addView(bottomConfirmBar)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            statusBarHeightPx = bars.top
            navBarHeightPx = bars.bottom
            applyStaticInsets()
            insets
        }

        setContentView(root)
        setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                dismissAnimated()
                true
            } else {
                false
            }
        }
        setOnDismissListener {
            cleanupResources()
            if (!deliveredResult && !suppressCallbacksOnDetach) {
                deliveredResult = true
                onResult(null)
            }
        }

        applySheetOffset(screenHeightPx.toFloat())
        root.post {
            val targetOffset = if (config.initialExpanded) 0f else collapsedTopOffsetPx
            animateSheetToOffset(targetOffset, durationMs = 300)
        }

        if (isPermissionDenied) {
            showDeniedState()
        } else {
            loadMediaAsync()
        }
    }

    /**
     * Dismisses the dialog immediately when the host Activity is detaching,
     * suppressing any async onResult/onDismiss callbacks to avoid racing with
     * newly attached requests.
     */
    fun dismissSilentlyForDetach() {
        suppressCallbacksOnDetach = true
        deliveredResult = true
        dismiss()
    }

    override fun dismiss() {
        isDismissing = true
        cleanupResources()
        super.dismiss()
    }

    private fun cleanupResources() {
        sheetAnimator?.cancel()
        sheetAnimator = null
        mainHandler.removeCallbacks(hideDateBubbleRunnable)
        activePopup?.dismiss()
        activePopup = null
        activePreviewDialog?.dismiss()
        activePreviewDialog = null
        activeToast?.cancel()
        activeToast = null
        activeCameraTile?.stopPreview()
        repository.release()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || !isShowing) return
        val (denied, limited) = onRecheckPermission()
        if (denied) {
            if (!isPermissionDenied) {
                isPermissionDenied = true
                isLimitedAccess = false
                limitedBanner.visibility = View.GONE
                selectedItems.clear()
                currentItems = emptyList()
                albums = emptyList()
                itemsByAlbum = emptyMap()
                gridAdapter.notifyDataSetChanged()
                refreshSelectionUI()
                applyStaticInsets()
                showDeniedState()
            }
            return
        }
        if (isPermissionDenied || limited != isLimitedAccess) {
            isPermissionDenied = false
            isLimitedAccess = limited
            limitedBanner.visibility = if (limited) View.VISIBLE else View.GONE
            emptyStateContainer.visibility = View.GONE
            recyclerView.visibility = View.VISIBLE
            applyStaticInsets()
            applySheetOffset(currentSheetOffsetY)
            loadMediaAsync()
        }
    }

    fun reloadMedia() {
        if (!isShowing) return
        val (denied, limited) = onRecheckPermission()
        isPermissionDenied = denied
        isLimitedAccess = limited
        limitedBanner.visibility = if (limited && !denied) View.VISIBLE else View.GONE
        applyStaticInsets()
        if (denied) {
            selectedItems.clear()
            currentItems = emptyList()
            albums = emptyList()
            itemsByAlbum = emptyMap()
            gridAdapter.notifyDataSetChanged()
            refreshSelectionUI()
            showDeniedState()
        } else {
            loadMediaAsync()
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
        controller.isAppearanceLightStatusBars = !config.theme.isDark
        controller.isAppearanceLightNavigationBars = !config.theme.isDark
    }

    private fun applyStaticInsets() {
        topBarContainer.setPadding(dp(14), statusBarHeightPx + dp(10), dp(14), dp(14))
        val bannerLp = limitedBanner.layoutParams as FrameLayout.LayoutParams
        bannerLp.topMargin = statusBarHeightPx + dp(62)
        limitedBanner.layoutParams = bannerLp

        val topPad = if (limitedBanner.visibility == View.VISIBLE) dp(64) else dp(24)
        recyclerView.setPadding(0, topPad, 0, navBarHeightPx + dp(92))
        bottomConfirmBar.setPadding(dp(16), dp(12), dp(16), dp(16) + navBarHeightPx)
    }

    private fun applySheetOffset(offsetY: Float) {
        val clamped = offsetY.coerceIn(0f, screenHeightPx.toFloat())
        currentSheetOffsetY = clamped
        sheetContainer.translationY = clamped

        val density = hostActivity.resources.displayMetrics.density
        val half = collapsedTopOffsetPx.coerceAtLeast(1f)
        val expandProgress = (1f - (clamped / half)).coerceIn(0f, 1f)

        val scrimFraction = if (clamped <= half) {
            1f
        } else {
            val dismissRange = (screenHeightPx - half).coerceAtLeast(1f)
            (1f - ((clamped - half) / dismissRange)).coerceIn(0f, 1f)
        }
        scrimView.alpha = scrimFraction
        if (bottomConfirmBar.visibility == View.VISIBLE && selectedItems.isNotEmpty()) {
            bottomConfirmBar.alpha = scrimFraction
        }

        val newRadius = config.theme.sheetCornerRadiusDp * density * (1f - expandProgress)
        if (abs(newRadius - currentCornerRadiusPx) > 0.25f) {
            currentCornerRadiusPx = newRadius
            sheetContainer.invalidateOutline()
        }

        dragHandlePill.alpha = (1f - expandProgress * 1.8f).coerceIn(0f, 1f)

        val topBarAlpha = if (isPermissionDenied) {
            1f
        } else {
            ((expandProgress - 0.35f) / 0.65f).coerceIn(0f, 1f)
        }
        topBarContainer.alpha = topBarAlpha
        topBarContainer.visibility = if (topBarAlpha > 0.02f) View.VISIBLE else View.INVISIBLE
        topBarContainer.translationY = -(1f - topBarAlpha) * (14 * density)
    }

    private fun animateSheetToOffset(
        targetOffsetY: Float,
        durationMs: Long = 260,
        onEnd: (() -> Unit)? = null,
    ) {
        sheetAnimator?.cancel()
        val startOffset = currentSheetOffsetY
        val target = targetOffsetY.coerceIn(0f, screenHeightPx.toFloat())
        if (abs(target - startOffset) < 1f) {
            applySheetOffset(target)
            onEnd?.invoke()
            return
        }
        sheetAnimator = ValueAnimator.ofFloat(startOffset, target).apply {
            duration = durationMs
            interpolator = sheetInterpolator
            addUpdateListener { anim ->
                applySheetOffset(anim.animatedValue as Float)
            }
            if (onEnd != null) {
                addListener(object : AnimatorListenerAdapter() {
                    private var cancelled = false
                    override fun onAnimationCancel(animation: Animator) {
                        cancelled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        if (!cancelled && !suppressCallbacksOnDetach) onEnd()
                    }
                })
            }
            start()
        }
    }

    private fun dismissAnimated(afterDismiss: (() -> Unit)? = null) {
        if (isDismissing) return
        isDismissing = true
        activePopup?.dismiss()
        activePopup = null
        activePreviewDialog?.dismiss()
        activePreviewDialog = null
        animateSheetToOffset(screenHeightPx.toFloat(), durationMs = 230) {
            super.dismiss()
            if (!suppressCallbacksOnDetach) {
                afterDismiss?.invoke()
            }
        }
    }

    private fun handleLaunchCameraClick() {
        if (isDismissing || deliveredResult) return
        deliveredResult = true
        dismissAnimated { onLaunchCamera() }
    }

    private fun dp(value: Int): Int =
        (value * hostActivity.resources.displayMetrics.density).roundToInt()

    private fun buildLimitedAccessBanner(density: Float): LinearLayout {
        return LinearLayout(hostActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(config.theme.surfaceColor)
            elevation = 4 * density
            setPadding(
                (16 * density).roundToInt(),
                (10 * density).roundToInt(),
                (16 * density).roundToInt(),
                (10 * density).roundToInt(),
            )
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP,
            )

            addView(TextView(hostActivity).apply {
                text = config.strings.limitedAccessHint
                textSize = 13f
                setTextColor(config.theme.secondaryTextColor)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })

            addView(TextView(hostActivity).apply {
                text = config.strings.managePermission
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(config.theme.primaryColor)
                setPadding(
                    (12 * density).roundToInt(),
                    (4 * density).roundToInt(),
                    0,
                    (4 * density).roundToInt(),
                )
                setOnClickListener { onManageLimitedPermission() }
            })
        }
    }

    private fun makeFloatingSurfaceDrawable(density: Float, isOval: Boolean): GradientDrawable {
        val strokeColor = if (config.theme.isDark) 0x22FFFFFF else 0x16000000
        return GradientDrawable().apply {
            shape = if (isOval) GradientDrawable.OVAL else GradientDrawable.RECTANGLE
            if (!isOval) cornerRadius = 22 * density
            setColor(config.theme.surfaceColor)
            setStroke((1 * density).roundToInt().coerceAtLeast(1), strokeColor)
        }
    }

    private fun buildFloatingTopBar(density: Float): FrameLayout {
        val bar = FrameLayout(hostActivity).apply {
            clipChildren = false
            clipToPadding = false
            setPadding(
                (14 * density).roundToInt(),
                (12 * density).roundToInt(),
                (14 * density).roundToInt(),
                (14 * density).roundToInt(),
            )
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP,
            )
        }

        val btnSize = (42 * density).roundToInt()
        val iconSize = (22 * density).roundToInt()
        val elevationPx = 5 * density

        val backBtn = FrameLayout(hostActivity).apply {
            elevation = elevationPx
            background = makeFloatingSurfaceDrawable(density, isOval = true)
            layoutParams =
                FrameLayout.LayoutParams(btnSize, btnSize, Gravity.START or Gravity.CENTER_VERTICAL)
            addView(ImageView(hostActivity).apply {
                setImageResource(R.drawable.xh_ic_arrow_back)
                setColorFilter(config.theme.iconColor, PorterDuff.Mode.SRC_IN)
                layoutParams = FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
            })
            setOnClickListener { dismissAnimated() }
        }
        bar.addView(backBtn)

        val albumPill = LinearLayout(hostActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            elevation = elevationPx
            setPadding((18 * density).roundToInt(), 0, (12 * density).roundToInt(), 0)
            background = makeFloatingSurfaceDrawable(density, isOval = false)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                btnSize,
                Gravity.CENTER,
            ).apply {
                marginStart = (64 * density).roundToInt()
                marginEnd = (64 * density).roundToInt()
            }
            setOnClickListener { showAlbumDropdown(this) }
        }

        albumTitleText = TextView(hostActivity).apply {
            text = config.strings.galleryTitle
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(config.theme.textColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        albumPill.addView(albumTitleText)

        albumPill.addView(ImageView(hostActivity).apply {
            setImageResource(R.drawable.xh_ic_arrow_drop_down)
            setColorFilter(config.theme.iconColor, PorterDuff.Mode.SRC_IN)
            val arrowSize = (20 * density).roundToInt()
            layoutParams = LinearLayout.LayoutParams(arrowSize, arrowSize).apply {
                marginStart = (2 * density).roundToInt()
            }
        })
        bar.addView(albumPill)

        if (config.allowOpenInOtherApp) {
            val moreBtn = FrameLayout(hostActivity).apply {
                elevation = elevationPx
                background = makeFloatingSurfaceDrawable(density, isOval = true)
                layoutParams = FrameLayout.LayoutParams(
                    btnSize,
                    btnSize,
                    Gravity.END or Gravity.CENTER_VERTICAL,
                )
                addView(ImageView(hostActivity).apply {
                    setImageResource(R.drawable.xh_ic_more_vert)
                    setColorFilter(config.theme.iconColor, PorterDuff.Mode.SRC_IN)
                    layoutParams = FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
                })
                setOnClickListener { showOverflowMenu(this) }
            }
            bar.addView(moreBtn)
        }

        return bar
    }

    private fun showAlbumDropdown(anchor: View) {
        if (isDismissing || deliveredResult || albums.isEmpty()) return
        activePopup?.dismiss()
        val density = hostActivity.resources.displayMetrics.density

        val card = LinearLayout(hostActivity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (8 * density).roundToInt(), 0, (8 * density).roundToInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18 * density
                setColor(config.theme.surfaceColor)
            }
            elevation = 12 * density
            alpha = 0f
            scaleX = 0.94f
            scaleY = 0.94f
        }

        val scrollView = ScrollView(hostActivity).apply {
            isVerticalScrollBarEnabled = false
        }
        val listLayout = LinearLayout(hostActivity).apply {
            orientation = LinearLayout.VERTICAL
        }

        for (album in albums) {
            val row = LinearLayout(hostActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    (14 * density).roundToInt(),
                    (8 * density).roundToInt(),
                    (16 * density).roundToInt(),
                    (8 * density).roundToInt(),
                )
                setOnClickListener {
                    selectAlbum(album)
                    activePopup?.dismiss()
                }
            }

            val thumbSize = (42 * density).roundToInt()
            val thumbView = ImageView(hostActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 8 * density
                    setColor(0x22888888)
                }
                layoutParams = LinearLayout.LayoutParams(thumbSize, thumbSize)
            }
            album.coverUri?.let { cover ->
                repository.loadThumbnail(cover, thumbSize * 2, album.coverIsVideo) { bmp ->
                    mainHandler.post { if (bmp != null) thumbView.setImageBitmap(bmp) }
                }
            }
            row.addView(thumbView)

            val titleView = TextView(hostActivity).apply {
                text = album.name
                textSize = 15f
                setTextColor(config.theme.textColor)
                typeface =
                    if (album.id == currentAlbumId) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    marginStart = (12 * density).roundToInt()
                }
            }
            row.addView(titleView)

            val countView = TextView(hostActivity).apply {
                text = " ${album.count}"
                textSize = 14f
                setTextColor(config.theme.secondaryTextColor)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    marginStart = (4 * density).roundToInt()
                }
            }
            row.addView(countView)

            listLayout.addView(row)
        }

        scrollView.addView(listLayout)
        val maxHeight = (screenHeightPx * 0.55f).roundToInt()
        card.addView(
            scrollView,
            LinearLayout.LayoutParams(
                (screenWidthPx * 0.68f).roundToInt(),
                minOf((albums.size * 58 * density).roundToInt(), maxHeight),
            ),
        )

        val popup = PopupWindow(
            card,
            (screenWidthPx * 0.68f).roundToInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true,
        ).apply {
            isOutsideTouchable = true
            elevation = 16 * density
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        activePopup = popup
        popup.showAsDropDown(
            anchor,
            -(screenWidthPx * 0.14f).roundToInt(),
            (6 * density).roundToInt(),
        )
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    private fun showOverflowMenu(anchor: View) {
        if (isDismissing || deliveredResult) return
        activePopup?.dismiss()
        val density = hostActivity.resources.displayMetrics.density

        val card = LinearLayout(hostActivity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                (14 * density).roundToInt(),
                (8 * density).roundToInt(),
                (16 * density).roundToInt(),
                (8 * density).roundToInt(),
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 16 * density
                setColor(config.theme.surfaceColor)
            }
            elevation = 12 * density
            alpha = 0f
            scaleX = 0.94f
            scaleY = 0.94f
        }

        val itemRow = LinearLayout(hostActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                (4 * density).roundToInt(),
                (10 * density).roundToInt(),
                (4 * density).roundToInt(),
                (10 * density).roundToInt(),
            )
            setOnClickListener {
                activePopup?.dismiss()
                if (isDismissing || deliveredResult) return@setOnClickListener
                deliveredResult = true
                dismissAnimated { onOpenInOtherApp() }
            }
        }
        itemRow.addView(ImageView(hostActivity).apply {
            setImageResource(R.drawable.xh_ic_open_in_new)
            setColorFilter(config.theme.iconColor, PorterDuff.Mode.SRC_IN)
            val iconPx = (20 * density).roundToInt()
            layoutParams = LinearLayout.LayoutParams(iconPx, iconPx).apply {
                marginEnd = (12 * density).roundToInt()
            }
        })
        itemRow.addView(TextView(hostActivity).apply {
            text = config.strings.openInOtherApp
            textSize = 15f
            setTextColor(config.theme.textColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        card.addView(itemRow)

        val popupWidth = (screenWidthPx * 0.62f).roundToInt()
        val popup = PopupWindow(card, popupWidth, ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            isOutsideTouchable = true
            elevation = 16 * density
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        activePopup = popup
        popup.showAsDropDown(anchor, -(popupWidth - anchor.width), (6 * density).roundToInt())
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildFastScrollerOverlays(parent: FrameLayout, density: Float) {
        dateBubbleView = TextView(hostActivity).apply {
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(config.theme.dateBubbleTextColor)
            setPadding(
                (14 * density).roundToInt(),
                (8 * density).roundToInt(),
                (14 * density).roundToInt(),
                (8 * density).roundToInt(),
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18 * density
                setColor(config.theme.dateBubbleBackgroundColor)
            }
            elevation = 8 * density
            visibility = View.GONE
            alpha = 0f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END,
            ).apply {
                marginEnd = (54 * density).roundToInt()
                topMargin = (72 * density).roundToInt()
            }
        }
        parent.addView(dateBubbleView)

        val thumbSize = (38 * density).roundToInt()
        fastScrollThumb = FrameLayout(hostActivity).apply {
            background = makeFloatingSurfaceDrawable(density, isOval = true)
            elevation = 6 * density
            visibility = View.GONE
            layoutParams =
                FrameLayout.LayoutParams(thumbSize, thumbSize, Gravity.TOP or Gravity.END).apply {
                    marginEnd = (6 * density).roundToInt()
                    topMargin = (72 * density).roundToInt()
                }
            addView(ImageView(hostActivity).apply {
                setImageResource(R.drawable.xh_ic_fast_scroll)
                setColorFilter(config.theme.iconColor, PorterDuff.Mode.SRC_IN)
                val iconPx = (20 * density).roundToInt()
                layoutParams = FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER)
            })
        }

        fastScrollThumb.setOnTouchListener { _, event ->
            val trackTop = (72 * density) + statusBarHeightPx
            val trackBottom =
                (parent.height - 96 * density - navBarHeightPx).coerceAtLeast(trackTop + 1f)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    val parentLoc = IntArray(2)
                    parent.getLocationOnScreen(parentLoc)
                    val localY = (event.rawY - parentLoc[1]).coerceIn(trackTop, trackBottom)
                    val fraction = ((localY - trackTop) / (trackBottom - trackTop)).coerceIn(0f, 1f)
                    val targetPos =
                        (fraction * (gridAdapter.itemCount - 1).coerceAtLeast(0)).roundToInt()
                    recyclerView.scrollToPosition(targetPos)
                    updateFastScrollPosition(fraction, showBubble = true)
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    scheduleHideDateBubble()
                    true
                }

                else -> false
            }
        }
        parent.addView(fastScrollThumb)
    }

    private fun attachScrollListeners() {
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                val range =
                    (rv.computeVerticalScrollRange() - rv.computeVerticalScrollExtent()).coerceAtLeast(
                        1
                    )
                val offset = rv.computeVerticalScrollOffset()
                val fraction = (offset.toFloat() / range.toFloat()).coerceIn(0f, 1f)
                val showThumb =
                    currentItems.size > config.crossAxisCount * 5 && currentSheetOffsetY <= 2f
                fastScrollThumb.visibility = if (showThumb) View.VISIBLE else View.GONE
                if (showThumb) {
                    updateFastScrollPosition(
                        fraction,
                        showBubble = rv.scrollState != RecyclerView.SCROLL_STATE_IDLE,
                    )
                }
            }

            override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    scheduleHideDateBubble()
                }
            }
        })
    }

    private fun updateFastScrollPosition(fraction: Float, showBubble: Boolean) {
        val density = hostActivity.resources.displayMetrics.density
        val parentHeight = (fastScrollThumb.parent as? View)?.height ?: return
        val trackTop = 72 * density + statusBarHeightPx
        val trackBottom =
            (parentHeight - 104 * density - navBarHeightPx).coerceAtLeast(trackTop + 1f)
        val y = trackTop + fraction * (trackBottom - trackTop)
        fastScrollThumb.translationY = y - (72 * density)
        dateBubbleView.translationY = y - (72 * density)

        val lm = recyclerView.layoutManager as? GridLayoutManager ?: return
        val firstVisible = lm.findFirstVisibleItemPosition().coerceAtLeast(0)
        val itemIndex = adapterPositionToItemIndex(firstVisible).coerceIn(
            0,
            (currentItems.size - 1).coerceAtLeast(0),
        )
        val item = currentItems.getOrNull(itemIndex)
        if (showBubble && item != null) {
            val label = MediaStoreRepository.formatMonthYear(item.dateAddedSec)
            if (label.isNotEmpty()) {
                mainHandler.removeCallbacks(hideDateBubbleRunnable)
                dateBubbleView.animate().cancel()
                dateBubbleView.text = label
                if (dateBubbleView.visibility != View.VISIBLE || dateBubbleView.alpha < 1f) {
                    dateBubbleView.visibility = View.VISIBLE
                    dateBubbleView.animate().alpha(1f).setDuration(120).start()
                }
            }
        }
    }

    private fun scheduleHideDateBubble() {
        mainHandler.removeCallbacks(hideDateBubbleRunnable)
        mainHandler.postDelayed(hideDateBubbleRunnable, 900)
    }

    private fun buildBottomConfirmBar(density: Float): FrameLayout {
        val bar = FrameLayout(hostActivity).apply {
            setBackgroundColor(config.theme.surfaceColor)
            elevation = 10 * density
            setPadding(
                (16 * density).roundToInt(),
                (12 * density).roundToInt(),
                (16 * density).roundToInt(),
                (16 * density).roundToInt(),
            )
            visibility = View.GONE
            alpha = 0f
            translationY = 48 * density
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            )
        }

        confirmButton = TextView(hostActivity).apply {
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(config.theme.onPrimaryColor)
            gravity = Gravity.CENTER
            setPadding(
                (22 * density).roundToInt(),
                (10 * density).roundToInt(),
                (22 * density).roundToInt(),
                (10 * density).roundToInt(),
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 22 * density
                setColor(config.theme.primaryColor)
            }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.CENTER_VERTICAL,
            )
            setOnClickListener { confirmAndFinish() }
        }
        bar.addView(confirmButton)
        return bar
    }

    private fun buildEmptyOrDeniedView(density: Float): LinearLayout {
        return LinearLayout(hostActivity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding((32 * density).roundToInt(), 0, (32 * density).roundToInt(), 0)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
    }

    private fun showDeniedState() {
        val density = hostActivity.resources.displayMetrics.density
        emptyStateContainer.removeAllViews()
        emptyStateContainer.visibility = View.VISIBLE
        recyclerView.visibility = View.GONE
        applySheetOffset(currentSheetOffsetY)

        emptyStateContainer.addView(TextView(hostActivity).apply {
            text = config.strings.permissionDeniedMessage
            textSize = 15f
            setTextColor(config.theme.secondaryTextColor)
            gravity = Gravity.CENTER
        })

        emptyStateContainer.addView(TextView(hostActivity).apply {
            text = config.strings.openSettings
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(config.theme.onPrimaryColor)
            setPadding(
                (22 * density).roundToInt(),
                (11 * density).roundToInt(),
                (22 * density).roundToInt(),
                (11 * density).roundToInt(),
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 22 * density
                setColor(config.theme.primaryColor)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = (18 * density).roundToInt()
            }
            setOnClickListener { onOpenAppSettings() }
        })
    }

    private fun showEmptyState() {
        emptyStateContainer.removeAllViews()
        emptyStateContainer.visibility = View.VISIBLE
        emptyStateContainer.addView(TextView(hostActivity).apply {
            text = config.strings.emptyAlbum
            textSize = 15f
            setTextColor(config.theme.secondaryTextColor)
            gravity = Gravity.CENTER
        })
    }

    private fun loadMediaAsync() {
        thread {
            val (loadedAlbums, loadedMap) = repository.loadMediaAndAlbums(
                config.mediaType,
                config.strings,
            )
            mainHandler.post {
                if (!isShowing || isDismissing) return@post
                albums = loadedAlbums
                itemsByAlbum = loadedMap
                val validIds = loadedMap[MediaAlbum.ID_ALL_MEDIA]?.map { it.id }?.toHashSet()
                    ?: emptySet()
                val pruned = selectedItems.removeAll { it.id !in validIds }
                val targetAlbum =
                    albums.firstOrNull { it.id == currentAlbumId } ?: albums.firstOrNull()
                if (targetAlbum != null) {
                    selectAlbum(targetAlbum)
                } else {
                    currentItems = emptyList()
                    gridAdapter.notifyDataSetChanged()
                    showEmptyState()
                }
                if (pruned) {
                    refreshSelectionUI()
                }
            }
        }
    }

    private fun selectAlbum(album: MediaAlbum) {
        currentAlbumId = album.id
        currentItems = itemsByAlbum[album.id].orEmpty()
        albumTitleText.text = if (album.isAllMedia) config.strings.galleryTitle else album.name
        if (currentItems.isEmpty() && !hasHeroCameraHeader()) {
            recyclerView.visibility = View.GONE
            showEmptyState()
        } else {
            emptyStateContainer.visibility = View.GONE
            recyclerView.visibility = View.VISIBLE
        }
        gridAdapter.notifyDataSetChanged()
        recyclerView.scrollToPosition(0)
    }

    private fun hasHeroCameraHeader(): Boolean =
        config.showCameraTile && currentAlbumId == MediaAlbum.ID_ALL_MEDIA

    private fun heroRightItemCount(): Int =
        if (hasHeroCameraHeader()) minOf(currentItems.size, 2 * (config.crossAxisCount - 1)) else 0

    private fun adapterPositionToItemIndex(adapterPos: Int): Int {
        if (!hasHeroCameraHeader()) return adapterPos
        if (adapterPos == 0) return 0
        return heroRightItemCount() + (adapterPos - 1)
    }

    private fun toggleSelection(item: MediaItem): Boolean {
        val existingIdx = selectedItems.indexOfFirst { it.id == item.id }
        if (existingIdx >= 0) {
            selectedItems.removeAt(existingIdx)
            refreshSelectionUI()
            return true
        }
        if (!config.multiple) {
            selectedItems.clear()
            selectedItems.add(item)
            refreshSelectionUI()
            return true
        }
        val limit = config.maxFiles
        if (limit != null && selectedItems.size >= limit) {
            val msg = config.strings.maxSelectionReached.replace("{max}", limit.toString())
            activeToast?.cancel()
            activeToast = Toast.makeText(hostActivity, msg, Toast.LENGTH_SHORT).also { it.show() }
            return false
        }
        selectedItems.add(item)
        refreshSelectionUI()
        return true
    }

    private fun onThumbnailClicked(item: MediaItem, itemIndex: Int) {
        if (isDismissing || deliveredResult) return
        if (config.enablePreview) {
            if (activePreviewDialog?.isShowing == true) return
            val preview = CustomMediaPreviewDialog(
                context = hostActivity,
                config = config,
                repository = repository,
                items = currentItems,
                initialIndex = itemIndex,
                selectedItems = selectedItems,
                onToggleSelection = { target -> toggleSelection(target) },
                onConfirmSelection = { confirmAndFinish() },
            )
            preview.setOnDismissListener {
                if (activePreviewDialog === preview) {
                    activePreviewDialog = null
                }
            }
            activePreviewDialog = preview
            preview.show()
        } else if (!config.multiple) {
            selectedItems.clear()
            selectedItems.add(item)
            confirmAndFinish()
        } else {
            toggleSelection(item)
        }
    }

    private fun onBadgeClicked(item: MediaItem) {
        if (isDismissing || deliveredResult) return
        if (!config.multiple) {
            selectedItems.clear()
            selectedItems.add(item)
            confirmAndFinish()
            return
        }
        toggleSelection(item)
    }

    private fun updateVisibleSelectionBadges() {
        for (i in 0 until recyclerView.childCount) {
            val child = recyclerView.getChildAt(i) ?: continue
            when (val holder = recyclerView.getChildViewHolder(child)) {
                is HeroViewHolder -> holder.refreshBadgesOnly()
                is CellViewHolder -> holder.refreshBadgeOnly()
            }
        }
    }

    private fun refreshSelectionUI() {
        updateVisibleSelectionBadges()
        val count = selectedItems.size
        val density = hostActivity.resources.displayMetrics.density
        if (count > 0) {
            confirmButton.text = "${config.strings.done} ($count)"
            bottomConfirmBar.animate().cancel()
            bottomConfirmBar.visibility = View.VISIBLE
            bottomConfirmBar.animate().alpha(1f).translationY(0f).setDuration(180).start()
        } else if (bottomConfirmBar.visibility == View.VISIBLE) {
            bottomConfirmBar.animate().cancel()
            bottomConfirmBar.animate()
                .alpha(0f)
                .translationY(48 * density)
                .setDuration(160)
                .withEndAction {
                    if (selectedItems.isEmpty()) {
                        bottomConfirmBar.visibility = View.GONE
                    }
                }
                .start()
        }
    }

    private fun confirmAndFinish() {
        if (isDismissing || deliveredResult) return
        if (selectedItems.isEmpty()) return
        val uris = selectedItems.map { it.uri }
        deliveredResult = true
        dismissAnimated { onResult(uris) }
    }
}
