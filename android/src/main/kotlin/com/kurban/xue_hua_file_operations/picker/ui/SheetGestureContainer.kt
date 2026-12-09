package com.kurban.xue_hua_file_operations.picker.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Unified nested-scroll gesture container that coordinates vertical sheet
 * dragging with RecyclerView scrolling seamlessly in both directions.
 */
@SuppressLint("ViewConstructor")
internal class SheetGestureContainer(
    context: Context,
    private val isDismissingProvider: () -> Boolean,
    private val currentSheetOffsetProvider: () -> Float,
    private val collapsedTopOffsetProvider: () -> Float,
    private val screenHeightProvider: () -> Int,
    private val statusBarHeightProvider: () -> Int,
    private val canGridScrollUpProvider: () -> Boolean,
    private val ignoredViewsProvider: () -> List<View>,
    private val onCancelAnimations: () -> Unit,
    private val onDismissPopups: () -> Unit,
    private val onApplyOffset: (Float) -> Unit,
    private val onAnimateToOffset: (Float) -> Unit,
    private val onDismissAnimated: () -> Unit,
) : FrameLayout(context) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val density = context.resources.displayMetrics.density
    private var velocityTracker: VelocityTracker? = null

    private var downX = 0f
    private var downY = 0f
    private var lastRawY = 0f
    private var isDraggingSheet = false
    private var ignoreGesture = false
    private var startedInFullscreen = false

    private fun isPointInView(view: View, rawX: Float, rawY: Float): Boolean {
        if (view.visibility != View.VISIBLE) return false
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val rect = Rect(loc[0], loc[1], loc[0] + view.width, loc[1] + view.height)
        return rect.contains(rawX.roundToInt(), rawY.roundToInt())
    }

    private fun addMovementAdjusted(ev: MotionEvent) {
        val tracker = velocityTracker ?: return
        val adjusted = MotionEvent.obtain(ev)
        adjusted.offsetLocation(0f, translationY)
        tracker.addMovement(adjusted)
        adjusted.recycle()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (isDismissingProvider()) return true
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isDraggingSheet = false
                ignoreGesture = ignoredViewsProvider().any { isPointInView(it, ev.rawX, ev.rawY) }
                if (!ignoreGesture) {
                    onCancelAnimations()
                    downX = ev.rawX
                    downY = ev.rawY
                    lastRawY = ev.rawY
                    startedInFullscreen = currentSheetOffsetProvider() <= 2f
                    velocityTracker?.recycle()
                    velocityTracker = VelocityTracker.obtain()
                    addMovementAdjusted(ev)
                }
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                if (ignoreGesture) return false
                addMovementAdjusted(ev)
                val dx = ev.rawX - downX
                val dy = ev.rawY - downY
                if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                    val currentOffset = currentSheetOffsetProvider()
                    val isHalfOrMid = currentOffset > 2f
                    val isGridAtTop = !canGridScrollUpProvider()
                    val topAreaPx = statusBarHeightProvider() + (72 * density).roundToInt()
                    val isInTopArea = (downY - currentOffset) < topAreaPx
                    if (isHalfOrMid || (dy > 0f && (isGridAtTop || isInTopArea))) {
                        onDismissPopups()
                        isDraggingSheet = true
                        lastRawY = ev.rawY
                        return true
                    }
                }
                return false
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.recycle()
                velocityTracker = null
                isDraggingSheet = false
                return false
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (isDismissingProvider()) return true
        addMovementAdjusted(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true

            MotionEvent.ACTION_MOVE -> {
                val deltaY = ev.rawY - lastRawY
                lastRawY = ev.rawY
                if (!isDraggingSheet) {
                    val dy = ev.rawY - downY
                    if (abs(dy) > touchSlop) {
                        isDraggingSheet = true
                    } else {
                        return true
                    }
                }
                val nextOffset = (currentSheetOffsetProvider() + deltaY).coerceAtLeast(0f)
                onApplyOffset(nextOffset)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isDraggingSheet) {
                    velocityTracker?.computeCurrentVelocity(1000)
                    val velocityDpPerSec = (velocityTracker?.yVelocity ?: 0f) / density
                    settleSheetAfterDrag(velocityDpPerSec)
                }
                velocityTracker?.recycle()
                velocityTracker = null
                isDraggingSheet = false
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun settleSheetAfterDrag(velocityDpPerSec: Float) {
        val offset = currentSheetOffsetProvider()
        val half = collapsedTopOffsetProvider()
        val screenHeight = screenHeightProvider()
        when {
            velocityDpPerSec < -550f -> onAnimateToOffset(0f)
            velocityDpPerSec > 1800f -> onDismissAnimated()
            velocityDpPerSec > 550f -> {
                if (startedInFullscreen && offset < half * 1.15f) {
                    onAnimateToOffset(half)
                } else {
                    onDismissAnimated()
                }
            }

            offset < half * 0.5f -> onAnimateToOffset(0f)
            offset <= half + screenHeight * 0.17f -> onAnimateToOffset(half)
            else -> onDismissAnimated()
        }
    }
}
