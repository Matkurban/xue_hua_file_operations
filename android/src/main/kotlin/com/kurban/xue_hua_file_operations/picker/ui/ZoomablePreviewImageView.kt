package com.kurban.xue_hua_file_operations.picker.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PointF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView

/**
 * Lightweight pinch-to-zoom & double-tap zoom ImageView for full-screen
 * preview that yields horizontal swipes to the parent RecyclerView at 1x zoom.
 */
@SuppressLint("ClickableViewAccessibility", "ViewConstructor")
internal class ZoomablePreviewImageView(
    context: Context,
    private val onSingleTap: () -> Unit,
) : ImageView(context) {

    private var currentScale = 1f
    private val minScale = 1f
    private val maxScale = 3.5f
    private val lastTouch = PointF()
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var translateX = 0f
    private var translateY = 0f

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val next = (currentScale * detector.scaleFactor).coerceIn(minScale, maxScale)
                currentScale = next
                if (currentScale <= 1.01f) {
                    resetZoom(animated = true)
                } else {
                    applyZoomTransform()
                }
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                activePointerId = MotionEvent.INVALID_POINTER_ID
            }
        },
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                onSingleTap()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (currentScale > 1.05f) {
                    resetZoom(animated = true)
                } else {
                    currentScale = 2.4f
                    translateX = 0f
                    translateY = 0f
                    applyZoomTransform()
                }
                return true
            }
        },
    )

    init {
        scaleType = ScaleType.FIT_CENTER
    }

    fun resetZoom(animated: Boolean = true) {
        animate().cancel()
        currentScale = 1f
        translateX = 0f
        translateY = 0f
        activePointerId = MotionEvent.INVALID_POINTER_ID
        if (animated) {
            animate()
                .scaleX(1f)
                .scaleY(1f)
                .translationX(0f)
                .translationY(0f)
                .setDuration(160)
                .start()
        } else {
            scaleX = 1f
            scaleY = 1f
            translationX = 0f
            translationY = 0f
        }
    }

    private fun applyZoomTransform() {
        animate().cancel()
        val maxTx = ((width * (currentScale - 1f)) / 2f).coerceAtLeast(0f)
        val maxTy = ((height * (currentScale - 1f)) / 2f).coerceAtLeast(0f)
        translateX = translateX.coerceIn(-maxTx, maxTx)
        translateY = translateY.coerceIn(-maxTy, maxTy)
        scaleX = currentScale
        scaleY = currentScale
        translationX = translateX
        translationY = translateY
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                lastTouch.set(event.rawX, event.rawY)
                parent?.requestDisallowInterceptTouchEvent(currentScale > 1.05f)
            }

            MotionEvent.ACTION_MOVE -> {
                if (currentScale > 1.05f && !scaleDetector.isInProgress) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    if (activePointerId == MotionEvent.INVALID_POINTER_ID) {
                        activePointerId = event.getPointerId(0)
                        lastTouch.set(event.rawX, event.rawY)
                    } else {
                        translateX += (event.rawX - lastTouch.x)
                        translateY += (event.rawY - lastTouch.y)
                        lastTouch.set(event.rawX, event.rawY)
                        applyZoomTransform()
                    }
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                activePointerId = MotionEvent.INVALID_POINTER_ID
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activePointerId = MotionEvent.INVALID_POINTER_ID
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }
}
