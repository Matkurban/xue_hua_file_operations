package com.kurban.xue_hua_file_operations.picker.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.AttributeSet
import android.util.Size
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.kurban.xue_hua_file_operations.R

/**
 * Live rear-camera preview tile rendered inside the top-left 1x2 slot of the
 * media grid. Gracefully degrades to a static dark camera button with a vector
 * icon when camera permission is not granted or no camera hardware is available.
 */
class CameraPreviewTileView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private val textureView = TextureView(context)
    private val badgeContainer = FrameLayout(context)
    private val fallbackContainer = LinearLayout(context)
    private val fallbackLabelView = TextView(context)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateLock = Any()

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewSurface: Surface? = null
    private var previewSize: Size = Size(640, 480)

    @Volatile
    private var isStarted = false

    @Volatile
    private var isOpening = false

    init {
        setBackgroundColor(0xFF202225.toInt())
        clipToOutline = true

        textureView.layoutParams = LayoutParams(
            LayoutParams.MATCH_PARENT,
            LayoutParams.MATCH_PARENT,
        )
        addView(textureView)

        val density = resources.displayMetrics.density

        fallbackContainer.apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            )
            addView(ImageView(context).apply {
                setImageResource(R.drawable.xh_ic_camera)
                setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
                val iconPx = (30 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(iconPx, iconPx)
            })
            fallbackLabelView.apply {
                setTextColor(Color.WHITE)
                textSize = 13f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT,
                    LayoutParams.WRAP_CONTENT,
                ).apply {
                    topMargin = (6 * density).toInt()
                }
            }
            addView(fallbackLabelView)
        }
        addView(fallbackContainer)

        badgeContainer.apply {
            val badgePx = (32 * density).toInt()
            val marginPx = (8 * density).toInt()
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x55000000)
            }
            layoutParams = LayoutParams(badgePx, badgePx, Gravity.TOP or Gravity.END).apply {
                topMargin = marginPx
                marginEnd = marginPx
            }
            addView(ImageView(context).apply {
                setImageResource(R.drawable.xh_ic_camera)
                setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
                val iconPx = (18 * density).toInt()
                layoutParams = LayoutParams(iconPx, iconPx, Gravity.CENTER)
            })
            visibility = GONE
        }
        addView(badgeContainer)

        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(
                surface: SurfaceTexture,
                width: Int,
                height: Int,
            ) {
                if (isStarted) {
                    openCameraIfPermitted(width, height)
                }
            }

            override fun onSurfaceTextureSizeChanged(
                surface: SurfaceTexture,
                width: Int,
                height: Int,
            ) {
                configureTransform(width, height)
            }

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                closeCamera()
                return true
            }

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
        }
    }

    fun setCameraLabel(label: String) {
        fallbackLabelView.text = label
    }

    fun startPreview() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) {
            synchronized(stateLock) {
                isStarted = false
            }
            showFallbackOnMain()
            return
        }
        val alreadyActive = synchronized(stateLock) {
            isStarted = true
            cameraDevice != null || isOpening
        }
        if (fallbackContainer.visibility != GONE) {
            fallbackContainer.visibility = GONE
        }
        if (badgeContainer.visibility != VISIBLE) {
            badgeContainer.visibility = VISIBLE
        }
        if (!alreadyActive && textureView.isAvailable) {
            openCameraIfPermitted(textureView.width, textureView.height)
        }
    }

    fun stopPreview() {
        synchronized(stateLock) {
            isStarted = false
        }
        closeCamera()
    }

    private fun showFallbackOnMain() {
        mainHandler.post {
            fallbackContainer.visibility = VISIBLE
            badgeContainer.visibility = GONE
        }
    }

    @SuppressLint("MissingPermission")
    private fun openCameraIfPermitted(viewWidth: Int, viewHeight: Int) {
        synchronized(stateLock) {
            if (!isStarted || cameraDevice != null || isOpening) return
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPermission) {
                showFallbackOnMain()
                return
            }
            isOpening = true
        }

        try {
            val manager =
                context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            if (manager == null) {
                handleOpenFailure()
                return
            }
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: manager.cameraIdList.firstOrNull()
            if (cameraId == null) {
                handleOpenFailure()
                return
            }

            val chars = manager.getCameraCharacteristics(cameraId)
            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val choices = map?.getOutputSizes(SurfaceTexture::class.java)
            if (!choices.isNullOrEmpty()) {
                previewSize = choices.minByOrNull { size ->
                    kotlin.math.abs(size.width * size.height - 640 * 480)
                } ?: choices.first()
            }

            val handler = startBackgroundThreadLocked()
            configureTransform(viewWidth, viewHeight)
            manager.openCamera(
                cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        val shouldStart = synchronized(stateLock) {
                            isOpening = false
                            if (!isStarted) {
                                false
                            } else {
                                cameraDevice = camera
                                true
                            }
                        }
                        if (!shouldStart) {
                            try {
                                camera.close()
                            } catch (_: Exception) {
                            }
                            closeCamera()
                            return
                        }
                        createPreviewSession(camera)
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        synchronized(stateLock) {
                            isOpening = false
                            if (cameraDevice === camera) {
                                cameraDevice = null
                            }
                        }
                        try {
                            camera.close()
                        } catch (_: Exception) {
                        }
                        closeCamera()
                        showFallbackOnMain()
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        synchronized(stateLock) {
                            isOpening = false
                            if (cameraDevice === camera) {
                                cameraDevice = null
                            }
                        }
                        try {
                            camera.close()
                        } catch (_: Exception) {
                        }
                        closeCamera()
                        showFallbackOnMain()
                    }
                },
                handler,
            )
        } catch (_: Exception) {
            handleOpenFailure()
        }
    }

    private fun handleOpenFailure() {
        synchronized(stateLock) {
            isOpening = false
        }
        closeCamera()
        showFallbackOnMain()
    }

    private fun createPreviewSession(camera: CameraDevice) {
        val surfaceTexture = textureView.surfaceTexture ?: run {
            closeCamera()
            showFallbackOnMain()
            return
        }
        surfaceTexture.setDefaultBufferSize(previewSize.width, previewSize.height)
        val surface = Surface(surfaceTexture)
        val handler: Handler?
        synchronized(stateLock) {
            previewSurface?.release()
            previewSurface = surface
            handler = cameraHandler
            if (!isStarted || cameraDevice !== camera) {
                surface.release()
                previewSurface = null
                return
            }
        }
        try {
            val requestBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(surface)
                set(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                )
            }
            val callback = object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    val activeHandler: Handler?
                    val canRun = synchronized(stateLock) {
                        activeHandler = cameraHandler
                        if (cameraDevice !== camera || !isStarted) {
                            false
                        } else {
                            captureSession = session
                            true
                        }
                    }
                    if (!canRun) {
                        try {
                            session.close()
                        } catch (_: Exception) {
                        }
                        return
                    }
                    try {
                        session.setRepeatingRequest(requestBuilder.build(), null, activeHandler)
                    } catch (_: Exception) {
                    }
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    try {
                        session.close()
                    } catch (_: Exception) {
                    }
                    closeCamera()
                    showFallbackOnMain()
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val config = SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR,
                    listOf(OutputConfiguration(surface)),
                    { command -> handler?.post(command) ?: command.run() },
                    callback,
                )
                camera.createCaptureSession(config)
            } else {
                @Suppress("DEPRECATION")
                camera.createCaptureSession(listOf(surface), callback, handler)
            }
        } catch (_: Exception) {
            closeCamera()
            showFallbackOnMain()
        }
    }

    private fun currentDisplayRotation(): Int {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display?.rotation ?: Surface.ROTATION_0
            } else {
                @Suppress("DEPRECATION")
                (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
                    ?.defaultDisplay?.rotation ?: Surface.ROTATION_0
            }
        } catch (_: Exception) {
            Surface.ROTATION_0
        }
    }

    private fun configureTransform(viewWidth: Int, viewHeight: Int) {
        if (viewWidth <= 0 || viewHeight <= 0) return
        val rotation = currentDisplayRotation()
        val matrix = Matrix()
        val viewRect = RectF(0f, 0f, viewWidth.toFloat(), viewHeight.toFloat())
        val centerX = viewRect.centerX()
        val centerY = viewRect.centerY()

        if (rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270) {
            val bufferRect =
                RectF(0f, 0f, previewSize.height.toFloat(), previewSize.width.toFloat())
            bufferRect.offset(centerX - bufferRect.centerX(), centerY - bufferRect.centerY())
            matrix.setRectToRect(viewRect, bufferRect, Matrix.ScaleToFit.FILL)
            val scale = maxOf(
                viewHeight.toFloat() / previewSize.height.toFloat(),
                viewWidth.toFloat() / previewSize.width.toFloat(),
            )
            matrix.postScale(scale, scale, centerX, centerY)
            matrix.postRotate((90 * (rotation - 2)).toFloat(), centerX, centerY)
        } else {
            val bufferW = previewSize.height.toFloat()
            val bufferH = previewSize.width.toFloat()
            val scale = maxOf(viewWidth / bufferW, viewHeight / bufferH)
            val scaledW = bufferW * scale
            val scaledH = bufferH * scale
            matrix.setScale(scaledW / viewWidth, scaledH / viewHeight, centerX, centerY)
            if (rotation == Surface.ROTATION_180) {
                matrix.postRotate(180f, centerX, centerY)
            }
        }
        textureView.setTransform(matrix)
    }

    private fun startBackgroundThreadLocked(): Handler {
        synchronized(stateLock) {
            cameraHandler?.let { return it }
            val thread = HandlerThread("XueHuaCameraTile").also { it.start() }
            val handler = Handler(thread.looper)
            cameraThread = thread
            cameraHandler = handler
            return handler
        }
    }

    private fun closeCamera() {
        val sessionToClose: CameraCaptureSession?
        val deviceToClose: CameraDevice?
        val surfaceToRelease: Surface?
        val threadToQuit: HandlerThread?
        synchronized(stateLock) {
            isOpening = false
            sessionToClose = captureSession
            captureSession = null
            deviceToClose = cameraDevice
            cameraDevice = null
            surfaceToRelease = previewSurface
            previewSurface = null
            threadToQuit = cameraThread
            cameraThread = null
            cameraHandler = null
        }
        try {
            sessionToClose?.close()
        } catch (_: Exception) {
        }
        try {
            deviceToClose?.close()
        } catch (_: Exception) {
        }
        try {
            surfaceToRelease?.release()
        } catch (_: Exception) {
        }
        threadToQuit?.quitSafely()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        synchronized(stateLock) {
            isStarted = false
        }
        closeCamera()
    }
}
