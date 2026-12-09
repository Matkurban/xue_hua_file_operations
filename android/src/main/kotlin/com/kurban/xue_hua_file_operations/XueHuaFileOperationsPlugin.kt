package com.kurban.xue_hua_file_operations

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.kurban.xue_hua_file_operations.contracts.CreateDocumentContract
import com.kurban.xue_hua_file_operations.gallery.GalleryPermissionHandler
import com.kurban.xue_hua_file_operations.gallery.GallerySaver
import com.kurban.xue_hua_file_operations.handlers.CameraCaptureHandler
import com.kurban.xue_hua_file_operations.handlers.DocumentPickerHandler
import com.kurban.xue_hua_file_operations.handlers.FileOpenHandler
import com.kurban.xue_hua_file_operations.handlers.FileSaveHandler
import com.kurban.xue_hua_file_operations.handlers.TestHookSupport
import com.kurban.xue_hua_file_operations.models.CaptureRequest
import com.kurban.xue_hua_file_operations.models.GalleryRequest
import com.kurban.xue_hua_file_operations.models.MediaReadAccess
import com.kurban.xue_hua_file_operations.picker.model.CustomMediaPickerConfig
import com.kurban.xue_hua_file_operations.picker.ui.CustomMediaPickerDialog
import io.flutter.embedding.engine.plugins.FlutterPlugin
import io.flutter.embedding.engine.plugins.activity.ActivityAware
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import io.flutter.plugin.common.MethodChannel.MethodCallHandler
import io.flutter.plugin.common.MethodChannel.Result
import java.io.FileNotFoundException
import kotlin.concurrent.thread

class XueHuaFileOperationsPlugin :
    FlutterPlugin,
    MethodCallHandler,
    ActivityAware {

    private lateinit var channel: MethodChannel
    private var applicationContext: Context? = null
    private var activity: Activity? = null

    private var pendingResult: Result? = null
    private var pendingWithData: Boolean = false
    private var pendingMaxFiles: Int? = null
    private var pendingSaveBytes: ByteArray? = null
    private var pendingSaveSourcePath: String? = null
    private var pendingSaveFileName: String = "file"
    private var pendingGalleryRequest: GalleryRequest? = null
    private var pendingPermissionOnly: Boolean = false
    private var pendingSingleAsMultiple: Boolean = false
    private var pendingCapture: CaptureRequest? = null
    private var pendingCustomPickerCall: MethodCall? = null
    private var pendingCustomPickerMultiple: Boolean = false
    private var activeCustomPickerDialog: CustomMediaPickerDialog? = null

    private var openDocumentLauncher: ActivityResultLauncher<Array<String>>? = null
    private var openMultipleDocumentsLauncher: ActivityResultLauncher<Array<String>>? = null
    private var openDocumentTreeLauncher: ActivityResultLauncher<Uri?>? = null
    private var createDocumentLauncher: ActivityResultLauncher<Pair<String, String>>? = null
    private var writeStoragePermissionLauncher: ActivityResultLauncher<String>? = null
    private var readMediaPermissionsLauncher: ActivityResultLauncher<Array<String>>? = null
    private var pickVisualMediaLauncher: ActivityResultLauncher<PickVisualMediaRequest>? = null
    private var pickMultipleVisualMediaLauncher:
            ActivityResultLauncher<PickVisualMediaRequest>? = null
    private var captureLauncher: ActivityResultLauncher<Intent>? = null
    private var cameraPermissionLauncher: ActivityResultLauncher<String>? = null

    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }
    private val testHooks = TestHookSupport { runnable -> mainHandler.post(runnable) }
    private val documentPickerHandler = DocumentPickerHandler()
    private val fileSaveHandler = FileSaveHandler()
    private val fileOpenHandler = FileOpenHandler(testHooks)
    private val cameraCaptureHandler = CameraCaptureHandler()
    private val galleryPermissionHandler = GalleryPermissionHandler()

    private fun backgroundContext(): Context? =
        applicationContext ?: activity?.applicationContext

    override fun onAttachedToEngine(flutterPluginBinding: FlutterPlugin.FlutterPluginBinding) {
        applicationContext = flutterPluginBinding.applicationContext
        channel = MethodChannel(flutterPluginBinding.binaryMessenger, "xue_hua_file_operations")
        channel.setMethodCallHandler(this)
    }

    override fun onMethodCall(call: MethodCall, result: Result) {
        when (call.method) {
            "pickFile" -> pickFile(call, result)
            "pickFiles" -> pickFiles(call, result)
            "pickDirectory" -> pickDirectory(result)
            "saveFile" -> saveFile(call, result)
            "saveToGallery" -> saveToGallery(call, result)
            "galleryPermissionStatus" ->
                result.success(
                    galleryPermissionHandler.galleryPermissionWireName(
                        activity,
                        applicationContext
                    )
                )

            "requestGalleryPermission" -> requestGalleryPermission(result)
            "openFile" -> fileOpenHandler.openFile(activity, call, result)
            "openAppSettings" -> fileOpenHandler.openAppSettings(
                activity ?: applicationContext,
                result
            )

            "capturePhoto" -> capture(call, result, isVideo = false)
            "captureVideo" -> capture(call, result, isVideo = true)
            "retrieveLostCapture" -> retrieveLostCapture(result)
            else -> result.notImplemented()
        }
    }

    private fun ensureActivity(result: Result): Activity? {
        val act = activity
        if (act == null) {
            result.error("unknown", "Activity is not available", null)
            return null
        }
        if (pendingResult != null) {
            result.error("invalid_args", "Another file operation is in progress", null)
            return null
        }
        if (openDocumentLauncher == null) {
            result.error(
                "unsupported",
                "Host Activity must extend FlutterFragmentActivity (ComponentActivity) " +
                        "to use file pickers",
                null,
            )
            return null
        }
        return act
    }

    private fun <I> safeLaunchPending(
        launcher: ActivityResultLauncher<I>?,
        input: I,
        unsupportedMessage: String,
    ) {
        if (launcher == null) {
            val res = pendingResult
            clearPending()
            res?.error("unsupported", unsupportedMessage, null)
            return
        }
        try {
            launcher.launch(input)
        } catch (_: ActivityNotFoundException) {
            val res = pendingResult
            clearPending()
            res?.error("unsupported", unsupportedMessage, null)
        }
    }

    private fun launchCustomMediaPicker(act: Activity, call: MethodCall, multiple: Boolean) {
        pendingCustomPickerCall = call
        pendingCustomPickerMultiple = multiple
        val mediaType = call.argument<String>("type") ?: "media"
        val access = galleryPermissionHandler.mediaReadAccess(act, mediaType)
        if (access == MediaReadAccess.DENIED) {
            val launcher = readMediaPermissionsLauncher
            if (launcher != null) {
                try {
                    launcher.launch(galleryPermissionHandler.requiredReadMediaPermissions(mediaType))
                    return
                } catch (_: ActivityNotFoundException) {
                }
            }
        }
        showCustomMediaPickerDialog(act, call, multiple, access)
    }

    private fun onReadMediaPermissionsResult() {
        val act = activity ?: return
        val call = pendingCustomPickerCall ?: return
        val multiple = pendingCustomPickerMultiple
        val mediaType = call.argument<String>("type") ?: "media"
        val access = galleryPermissionHandler.mediaReadAccess(act, mediaType)
        val existing = activeCustomPickerDialog
        if (existing != null && existing.isShowing) {
            existing.reloadMedia()
            return
        }
        showCustomMediaPickerDialog(act, call, multiple, access)
    }

    private fun showCustomMediaPickerDialog(
        act: Activity,
        call: MethodCall,
        multiple: Boolean,
        access: MediaReadAccess,
    ) {
        val mediaType = call.argument<String>("type") ?: "media"
        val optionsMap = call.argument<Map<*, *>>("mediaPickerOptions")
        val config = CustomMediaPickerConfig.fromArgs(
            context = act,
            mediaType = mediaType,
            multiple = multiple,
            maxFiles = pendingMaxFiles,
            withData = pendingWithData,
            optionsMap = optionsMap,
        )
        var dialogRef: CustomMediaPickerDialog? = null
        val dialog = CustomMediaPickerDialog(
            hostActivity = act,
            config = config,
            isLimitedAccess = access == MediaReadAccess.LIMITED,
            isPermissionDenied = access == MediaReadAccess.DENIED,
            onResult = { uris ->
                if (activeCustomPickerDialog !== dialogRef) return@CustomMediaPickerDialog
                activeCustomPickerDialog = null
                if (uris == null) {
                    val res = pendingResult
                    clearPending()
                    res?.success(null)
                } else if (multiple) {
                    onOpenMultipleDocumentsResult(uris)
                } else {
                    onOpenDocumentResult(uris.firstOrNull())
                }
            },
            onOpenInOtherApp = {
                if (activeCustomPickerDialog !== dialogRef) return@CustomMediaPickerDialog
                activeCustomPickerDialog = null
                launchSystemMediaOrDocumentPicker(call, multiple)
            },
            onLaunchCamera = {
                if (activeCustomPickerDialog !== dialogRef) return@CustomMediaPickerDialog
                activeCustomPickerDialog = null
                launchCameraFromCustomPicker(act, mediaType, multiple)
            },
            onManageLimitedPermission = {
                try {
                    readMediaPermissionsLauncher?.launch(
                        galleryPermissionHandler.requiredReadMediaPermissions(mediaType),
                    )
                } catch (_: ActivityNotFoundException) {
                }
            },
            onOpenAppSettings = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", act.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    act.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                }
            },
            onRecheckPermission = {
                val latest = galleryPermissionHandler.mediaReadAccess(act, mediaType)
                (latest == MediaReadAccess.DENIED) to (latest == MediaReadAccess.LIMITED)
            },
        )
        dialogRef = dialog
        activeCustomPickerDialog = dialog
        dialog.show()
    }

    private fun launchCameraFromCustomPicker(act: Activity, mediaType: String, multiple: Boolean) {
        val isVideo = mediaType == "video"
        val file = try {
            cameraCaptureHandler.createTempCaptureFile(act, isVideo)
        } catch (e: Exception) {
            val res = pendingResult
            clearPending()
            res?.error("io_error", e.message, null)
            return
        }
        val request = CaptureRequest(
            isVideo = isVideo,
            file = file,
            preferredCamera = "rear",
            maxDurationSeconds = null,
            maxWidth = null,
            maxHeight = null,
            imageQuality = null,
            withData = pendingWithData,
        )
        pendingSingleAsMultiple = multiple
        pendingCapture = request
        if (cameraCaptureHandler.isCameraPermissionDeclared(act) &&
            ContextCompat.checkSelfPermission(act, Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            val launcher = cameraPermissionLauncher
            if (launcher == null) {
                failCapture("unsupported", "Camera permission launcher is not available")
                return
            }
            try {
                launcher.launch(Manifest.permission.CAMERA)
            } catch (_: ActivityNotFoundException) {
                failCapture("unsupported", "Unable to request camera permission")
            }
            return
        }
        launchCamera(act, request)
    }

    private fun launchSystemMediaOrDocumentPicker(call: MethodCall, multiple: Boolean) {
        val photoRequest = documentPickerHandler.photoPickerRequest(call)
        if (photoRequest != null) {
            if (!multiple || pendingMaxFiles == 1) {
                val single = pickVisualMediaLauncher
                if (single != null) {
                    pendingSingleAsMultiple = multiple
                    try {
                        single.launch(photoRequest)
                        return
                    } catch (_: ActivityNotFoundException) {
                    }
                }
            } else {
                val multi = pickMultipleVisualMediaLauncher
                if (multi != null) {
                    try {
                        multi.launch(photoRequest)
                        return
                    } catch (_: ActivityNotFoundException) {
                    }
                }
            }
        }
        val launcher = if (multiple) openMultipleDocumentsLauncher else openDocumentLauncher
        safeLaunchPending(
            launcher = launcher,
            input = documentPickerHandler.mimeTypesFromArgs(call),
            unsupportedMessage = "No document picker is available on this device",
        )
    }

    private fun pickFile(call: MethodCall, result: Result) {
        val withData = call.argument<Boolean>("withData") ?: false
        if (testHooks.tryPickHook(
                multiple = false,
                withData = withData,
                maxFiles = null,
                result = result
            )
        ) {
            return
        }
        val act = ensureActivity(result) ?: return
        pendingResult = result
        pendingWithData = withData
        pendingMaxFiles = null
        if (documentPickerHandler.isCustomMediaPickerRequested(call)) {
            launchCustomMediaPicker(act, call, multiple = false)
            return
        }
        launchSystemMediaOrDocumentPicker(call, multiple = false)
    }

    private fun pickFiles(call: MethodCall, result: Result) {
        val withData = call.argument<Boolean>("withData") ?: false
        val maxFiles = call.argument<Int>("maxFiles")
        if (testHooks.tryPickHook(
                multiple = true,
                withData = withData,
                maxFiles = maxFiles,
                result = result
            )
        ) {
            return
        }
        val act = ensureActivity(result) ?: return
        pendingResult = result
        pendingWithData = withData
        pendingMaxFiles = maxFiles
        if (documentPickerHandler.isCustomMediaPickerRequested(call)) {
            launchCustomMediaPicker(act, call, multiple = true)
            return
        }
        launchSystemMediaOrDocumentPicker(call, multiple = true)
    }

    private fun pickDirectory(result: Result) {
        if (testHooks.tryPickDirHook(result)) return
        ensureActivity(result) ?: return
        pendingResult = result
        safeLaunchPending(
            launcher = openDocumentTreeLauncher,
            input = null,
            unsupportedMessage = "No directory picker is available on this device",
        )
    }

    private fun saveFile(call: MethodCall, result: Result) {
        if (testHooks.trySaveHook(call, result)) return
        ensureActivity(result) ?: return
        val rawFileName = call.argument<String>("fileName")
        val fileName = try {
            fileSaveHandler.sanitizeFileName(rawFileName)
        } catch (e: IllegalArgumentException) {
            result.error("invalid_args", e.message, null)
            return
        }
        val bytes = call.argument<ByteArray>("bytes")
        val sourcePath = call.argument<String>("sourcePath")
        if (bytes == null && sourcePath.isNullOrEmpty()) {
            result.error("invalid_args", "Either bytes or sourcePath must be provided", null)
            return
        }

        pendingResult = result
        pendingSaveBytes = bytes
        pendingSaveSourcePath = sourcePath
        pendingSaveFileName = fileName

        val mime =
            fileSaveHandler.guessMime(fileName, call.argument<List<String>>("allowedExtensions"))
        safeLaunchPending(
            launcher = createDocumentLauncher,
            input = mime to fileName,
            unsupportedMessage = "No document saver is available on this device",
        )
    }

    private fun saveToGallery(call: MethodCall, result: Result) {
        val rawFileName = call.argument<String>("fileName") ?: ""
        val fileName = try {
            GallerySaver.sanitizeFileName(rawFileName)
        } catch (e: IllegalArgumentException) {
            result.error("invalid_args", e.message, null)
            return
        }
        val bytes = call.argument<ByteArray>("bytes")
        val sourcePath = call.argument<String>("sourcePath")
        val type = call.argument<String>("type")
        val albumName = call.argument<String>("albumName")

        if (bytes == null && sourcePath.isNullOrEmpty()) {
            result.error("invalid_args", "Either bytes or sourcePath must be provided", null)
            return
        }
        if (type != "image" && type != "video") {
            result.error("invalid_args", "type must be image or video", null)
            return
        }

        val request = GalleryRequest(fileName, bytes, sourcePath, type, albumName)
        if (Build.VERSION.SDK_INT <= 28) {
            val act = activity
            if (act == null) {
                result.error("unknown", "Activity is not available", null)
                return
            }
            val granted = ContextCompat.checkSelfPermission(
                act,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                if (pendingResult != null) {
                    result.error("invalid_args", "Another file operation is in progress", null)
                    return
                }
                pendingResult = result
                pendingGalleryRequest = request
                galleryPermissionHandler.markWriteStorageRequested(activity, applicationContext)
                safeLaunchPending(
                    launcher = writeStoragePermissionLauncher,
                    input = Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    unsupportedMessage = "Host Activity must extend FlutterFragmentActivity (ComponentActivity) " +
                            "to request storage permission",
                )
                return
            }
        }

        executeGallerySave(request, result)
    }

    private fun requestGalleryPermission(result: Result) {
        if (Build.VERSION.SDK_INT >= 29) {
            result.success("granted")
            return
        }
        val act = activity
        if (act == null) {
            result.error("unknown", "Activity is not available", null)
            return
        }
        if (ContextCompat.checkSelfPermission(
                act,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            result.success("granted")
            return
        }
        if (pendingResult != null) {
            result.error("invalid_args", "Another file operation is in progress", null)
            return
        }
        pendingResult = result
        pendingPermissionOnly = true
        galleryPermissionHandler.markWriteStorageRequested(activity, applicationContext)
        safeLaunchPending(
            launcher = writeStoragePermissionLauncher,
            input = Manifest.permission.WRITE_EXTERNAL_STORAGE,
            unsupportedMessage = "Host Activity must extend FlutterFragmentActivity (ComponentActivity) " +
                    "to request storage permission",
        )
    }

    private fun executeGallerySave(request: GalleryRequest, result: Result) {
        val ctx = backgroundContext()
        if (ctx == null) {
            result.error("unknown", "Context is not available", null)
            return
        }
        thread {
            try {
                val saved = GallerySaver(ctx).save(
                    fileName = request.fileName,
                    bytes = request.bytes,
                    sourcePath = request.sourcePath,
                    type = request.type,
                    albumName = request.albumName,
                )
                mainHandler.post {
                    result.success(
                        mapOf(
                            "name" to saved.name,
                            "path" to saved.path,
                            "identifier" to saved.identifier,
                        ),
                    )
                }
            } catch (e: FileNotFoundException) {
                mainHandler.post { result.error("not_found", e.message, null) }
            } catch (e: SecurityException) {
                mainHandler.post { result.error("permission_denied", e.message, null) }
            } catch (e: IllegalArgumentException) {
                mainHandler.post { result.error("invalid_args", e.message, null) }
            } catch (e: Exception) {
                mainHandler.post { result.error("io_error", e.message, null) }
            }
        }
    }

    private fun onWriteStoragePermissionResult(granted: Boolean) {
        if (pendingPermissionOnly) {
            val res = pendingResult
            pendingPermissionOnly = false
            pendingResult = null
            res?.success(
                if (granted) "granted"
                else galleryPermissionHandler.galleryPermissionWireName(
                    activity,
                    applicationContext
                ),
            )
            return
        }
        val request = pendingGalleryRequest
        val res = pendingResult
        pendingGalleryRequest = null
        pendingResult = null
        if (res == null || request == null) return
        if (!granted) {
            res.error("permission_denied", "WRITE_EXTERNAL_STORAGE was denied", null)
            return
        }
        executeGallerySave(request, res)
    }

    private fun capture(call: MethodCall, result: Result, isVideo: Boolean) {
        val act = ensureActivity(result) ?: return
        if (captureLauncher == null || cameraPermissionLauncher == null) {
            result.error("unsupported", "Camera launchers are not available", null)
            return
        }
        val file = try {
            cameraCaptureHandler.createTempCaptureFile(act, isVideo)
        } catch (e: Exception) {
            result.error("io_error", e.message, null)
            return
        }
        val request = CaptureRequest(
            isVideo = isVideo,
            file = file,
            preferredCamera = call.argument<String>("preferredCamera") ?: "rear",
            maxDurationSeconds = call.argument<Int>("maxDurationSeconds"),
            maxWidth = call.argument<Number>("maxWidth")?.toDouble(),
            maxHeight = call.argument<Number>("maxHeight")?.toDouble(),
            imageQuality = call.argument<Int>("imageQuality"),
            withData = call.argument<Boolean>("withData") ?: false,
        )
        pendingResult = result
        pendingCapture = request

        if (cameraCaptureHandler.isCameraPermissionDeclared(act) &&
            ContextCompat.checkSelfPermission(act, Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            try {
                cameraPermissionLauncher?.launch(Manifest.permission.CAMERA)
            } catch (_: ActivityNotFoundException) {
                failCapture("unsupported", "Unable to request camera permission")
            }
            return
        }
        launchCamera(act, request)
    }

    private fun onCameraPermissionResult(granted: Boolean) {
        val request = pendingCapture
        val act = activity
        if (request == null || pendingResult == null) return
        if (!granted) {
            failCapture("permission_denied", "The user did not allow camera access.")
            return
        }
        if (act == null) {
            failCapture("unknown", "Activity is not available")
            return
        }
        launchCamera(act, request)
    }

    private fun launchCamera(act: Activity, request: CaptureRequest) {
        val intent = try {
            cameraCaptureHandler.buildCameraIntent(act, request)
        } catch (e: IllegalArgumentException) {
            failCapture("io_error", "Unable to share capture file via FileProvider: ${e.message}")
            return
        }
        cameraCaptureHandler.saveCaptureState(act, request)
        try {
            val launcher = captureLauncher
            if (launcher == null) {
                failCapture("unsupported", "Camera launcher is not available")
                return
            }
            launcher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            failCapture("unsupported", "No camera app is available on this device.")
        }
    }

    private fun failCapture(code: String, message: String?) {
        val result = pendingResult
        val request = pendingCapture
        clearPending()
        request?.file?.delete()
        cameraCaptureHandler.clearCaptureState(backgroundContext())
        result?.error(code, message, null)
    }

    private fun onCaptureResult(resultCode: Int) {
        val result = pendingResult
        val request = pendingCapture
        val asMultiple = pendingSingleAsMultiple
        val ctx = backgroundContext()
        if (result == null || request == null) {
            cameraCaptureHandler.markLostCaptureFinished(ctx, resultCode == Activity.RESULT_OK)
            return
        }
        clearPending()
        cameraCaptureHandler.clearCaptureState(ctx)
        if (resultCode != Activity.RESULT_OK) {
            request.file.delete()
            result.success(null)
            return
        }
        if (ctx == null) {
            result.error("unknown", "Context is not available", null)
            return
        }
        thread {
            try {
                val map = cameraCaptureHandler.captureToMap(ctx, request)
                mainHandler.post {
                    if (asMultiple) {
                        result.success(mapOf("files" to listOf(map)))
                    } else {
                        result.success(mapOf("file" to map))
                    }
                }
            } catch (e: Exception) {
                mainHandler.post { result.error("io_error", e.message, null) }
            }
        }
    }

    private fun retrieveLostCapture(result: Result) {
        val ctx = backgroundContext()
        val request = cameraCaptureHandler.consumeLostCaptureRequest(ctx)
        if (ctx == null || request == null) {
            result.success(null)
            return
        }
        thread {
            try {
                val map = cameraCaptureHandler.captureToMap(ctx, request)
                mainHandler.post {
                    result.success(
                        mapOf(
                            "files" to listOf(map),
                            "type" to if (request.isVideo) "video" else "image",
                        ),
                    )
                }
            } catch (e: Exception) {
                mainHandler.post {
                    result.success(
                        mapOf(
                            "files" to emptyList<Any>(),
                            "type" to if (request.isVideo) "video" else "image",
                            "errorCode" to "io_error",
                            "errorMessage" to e.message,
                        ),
                    )
                }
            }
        }
    }

    private fun onOpenDocumentResult(uri: Uri?) {
        val result = pendingResult ?: return
        val withData = pendingWithData
        val asMultiple = pendingSingleAsMultiple
        val ctx = backgroundContext()
        clearPending()
        if (uri == null) {
            result.success(null)
            return
        }
        if (ctx == null) {
            result.error("unknown", "Context is not available", null)
            return
        }
        thread {
            try {
                val map = documentPickerHandler.uriToMap(ctx, uri, withData)
                mainHandler.post {
                    if (asMultiple) {
                        result.success(mapOf("files" to listOf(map)))
                    } else {
                        result.success(mapOf("file" to map))
                    }
                }
            } catch (e: Exception) {
                mainHandler.post { result.error("io_error", e.message, null) }
            }
        }
    }

    private fun onOpenMultipleDocumentsResult(uris: List<Uri>) {
        val result = pendingResult ?: return
        val withData = pendingWithData
        val max = pendingMaxFiles
        val ctx = backgroundContext()
        clearPending()
        if (uris.isEmpty()) {
            result.success(null)
            return
        }
        if (max != null && uris.size > max) {
            result.error(
                "too_many_files",
                "Selected ${uris.size} files but maxFiles is $max",
                mapOf("selected" to uris.size, "maxFiles" to max),
            )
            return
        }
        if (ctx == null) {
            result.error("unknown", "Context is not available", null)
            return
        }
        thread {
            try {
                val files = uris.map { documentPickerHandler.uriToMap(ctx, it, withData) }
                mainHandler.post { result.success(mapOf("files" to files)) }
            } catch (e: Exception) {
                mainHandler.post { result.error("io_error", e.message, null) }
            }
        }
    }

    private fun onOpenDocumentTreeResult(uri: Uri?) {
        val result = pendingResult ?: return
        try {
            if (uri == null) {
                result.success(null)
            } else {
                try {
                    activity?.contentResolver?.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                } catch (_: Exception) {
                }
                val name = uri.lastPathSegment ?: "directory"
                result.success(
                    mapOf(
                        "path" to uri.toString(),
                        "name" to name,
                        "identifier" to uri.toString(),
                    ),
                )
            }
        } catch (e: Exception) {
            result.error("io_error", e.message, null)
        } finally {
            clearPending()
        }
    }

    private fun onCreateDocumentResult(uri: Uri?) {
        val result = pendingResult ?: return
        val bytes = pendingSaveBytes
        val sourcePath = pendingSaveSourcePath
        val fileName = pendingSaveFileName
        val ctx = backgroundContext()
        clearPending()
        if (uri == null) {
            result.success(null)
            return
        }
        if (ctx == null) {
            result.error("unknown", "Context is not available", null)
            return
        }
        thread {
            try {
                fileSaveHandler.writeToUri(ctx, uri, bytes, sourcePath)
                mainHandler.post {
                    result.success(
                        mapOf(
                            "path" to uri.toString(),
                            "name" to fileName,
                        ),
                    )
                }
            } catch (e: FileNotFoundException) {
                mainHandler.post { result.error("not_found", e.message, null) }
            } catch (e: Exception) {
                mainHandler.post { result.error("io_error", e.message, null) }
            }
        }
    }

    private fun clearPending() {
        pendingResult = null
        pendingWithData = false
        pendingMaxFiles = null
        pendingSaveBytes = null
        pendingSaveSourcePath = null
        pendingSaveFileName = "file"
        pendingGalleryRequest = null
        pendingPermissionOnly = false
        pendingSingleAsMultiple = false
        pendingCapture = null
        pendingCustomPickerCall = null
        pendingCustomPickerMultiple = false
    }

    private fun registerLaunchers(componentActivity: ComponentActivity) {
        unregisterLaunchers()
        val registry = componentActivity.activityResultRegistry
        openDocumentLauncher = registry.register(
            "xue_hua_file_operations/open_document",
            ActivityResultContracts.OpenDocument(),
        ) { uri -> onOpenDocumentResult(uri) }
        openMultipleDocumentsLauncher = registry.register(
            "xue_hua_file_operations/open_multiple_documents",
            ActivityResultContracts.OpenMultipleDocuments(),
        ) { uris -> onOpenMultipleDocumentsResult(uris) }
        openDocumentTreeLauncher = registry.register(
            "xue_hua_file_operations/open_document_tree",
            ActivityResultContracts.OpenDocumentTree(),
        ) { uri -> onOpenDocumentTreeResult(uri) }
        createDocumentLauncher = registry.register(
            "xue_hua_file_operations/create_document",
            CreateDocumentContract(),
        ) { uri -> onCreateDocumentResult(uri) }
        writeStoragePermissionLauncher = registry.register(
            "xue_hua_file_operations/write_storage_permission",
            ActivityResultContracts.RequestPermission(),
        ) { granted -> onWriteStoragePermissionResult(granted) }
        readMediaPermissionsLauncher = registry.register(
            "xue_hua_file_operations/read_media_permissions",
            ActivityResultContracts.RequestMultiplePermissions(),
        ) { _ -> onReadMediaPermissionsResult() }
        pickVisualMediaLauncher = registry.register(
            "xue_hua_file_operations/pick_visual_media",
            ActivityResultContracts.PickVisualMedia(),
        ) { uri -> onOpenDocumentResult(uri) }
        pickMultipleVisualMediaLauncher = registry.register(
            "xue_hua_file_operations/pick_multiple_visual_media",
            ActivityResultContracts.PickMultipleVisualMedia(),
        ) { uris -> onOpenMultipleDocumentsResult(uris) }
        captureLauncher = registry.register(
            "xue_hua_file_operations/capture",
            ActivityResultContracts.StartActivityForResult(),
        ) { activityResult -> onCaptureResult(activityResult.resultCode) }
        cameraPermissionLauncher = registry.register(
            "xue_hua_file_operations/camera_permission",
            ActivityResultContracts.RequestPermission(),
        ) { granted -> onCameraPermissionResult(granted) }
    }

    private fun unregisterLaunchers() {
        openDocumentLauncher?.unregister()
        openMultipleDocumentsLauncher?.unregister()
        openDocumentTreeLauncher?.unregister()
        createDocumentLauncher?.unregister()
        writeStoragePermissionLauncher?.unregister()
        readMediaPermissionsLauncher?.unregister()
        pickVisualMediaLauncher?.unregister()
        pickMultipleVisualMediaLauncher?.unregister()
        captureLauncher?.unregister()
        cameraPermissionLauncher?.unregister()
        openDocumentLauncher = null
        openMultipleDocumentsLauncher = null
        openDocumentTreeLauncher = null
        createDocumentLauncher = null
        writeStoragePermissionLauncher = null
        readMediaPermissionsLauncher = null
        pickVisualMediaLauncher = null
        pickMultipleVisualMediaLauncher = null
        captureLauncher = null
        cameraPermissionLauncher = null
    }

    private fun failPendingOnDetach() {
        val dialog = activeCustomPickerDialog
        activeCustomPickerDialog = null
        dialog?.dismissSilentlyForDetach()
        val result = pendingResult ?: return
        clearPending()
        result.error("cancelled", "Activity was detached during the operation", null)
    }

    override fun onDetachedFromEngine(binding: FlutterPlugin.FlutterPluginBinding) {
        channel.setMethodCallHandler(null)
        applicationContext = null
    }

    override fun onAttachedToActivity(binding: ActivityPluginBinding) {
        activity = binding.activity
        val componentActivity = binding.activity as? ComponentActivity
        if (componentActivity != null) {
            registerLaunchers(componentActivity)
        }
    }

    override fun onDetachedFromActivityForConfigChanges() {
        failPendingOnDetach()
        unregisterLaunchers()
        activity = null
    }

    override fun onReattachedToActivityForConfigChanges(binding: ActivityPluginBinding) {
        onAttachedToActivity(binding)
    }

    override fun onDetachedFromActivity() {
        failPendingOnDetach()
        unregisterLaunchers()
        activity = null
    }
}
