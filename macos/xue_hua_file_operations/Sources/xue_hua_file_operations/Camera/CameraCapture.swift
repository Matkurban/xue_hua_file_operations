import AVFoundation
import Cocoa
import FlutterMacOS

/// Takes a photo or records a video with AVFoundation on macOS.
internal final class CameraCapture: NSObject, AVCapturePhotoCaptureDelegate,
    AVCaptureFileOutputRecordingDelegate, NSWindowDelegate
{
    private var request: CameraCaptureRequest?
    private var pendingResult: FlutterResult?
    private var session: AVCaptureSession?
    private var photoOutput: AVCapturePhotoOutput?
    private var movieOutput: AVCaptureMovieFileOutput?
    private var panel: NSPanel?
    private var previewLayer: AVCaptureVideoPreviewLayer?
    private var parentWindow: NSWindow?
    private var primaryButton: NSButton?
    private var stopButton: NSButton?
    private var cancelButton: NSButton?
    private var recordingURL: URL?
    private var cancelRequested = false
    private var isRecordingRequested = false
    private var isFinalizing = false
    private var sessionToken: UInt64 = 0
    private let sessionQueue = DispatchQueue(label: "xue_hua_file_operations.camera")

    var isBusy: Bool {
        pendingResult != nil
    }

    // MARK: - Entry point

    func capture(call: FlutterMethodCall, result: @escaping FlutterResult, isVideo: Bool) {
        let args = call.arguments as? [String: Any]
        let captureRequest = CameraCaptureRequest(
            isVideo: isVideo,
            preferFront: (args?["preferredCamera"] as? String) == "front",
            maxDurationSeconds: (args?["maxDurationSeconds"] as? NSNumber)?.intValue,
            maxWidth: (args?["maxWidth"] as? NSNumber)?.doubleValue,
            maxHeight: (args?["maxHeight"] as? NSNumber)?.doubleValue,
            imageQuality: (args?["imageQuality"] as? NSNumber)?.intValue,
            withData: args?["withData"] as? Bool ?? false
        )

        guard pendingResult == nil else {
            result(FlutterError(
                code: "invalid_args",
                message: "Another file operation is in progress",
                details: nil
            ))
            return
        }

        let info = Bundle.main.infoDictionary
        if info?["NSCameraUsageDescription"] == nil {
            result(FlutterError(
                code: "invalid_args",
                message: "NSCameraUsageDescription is missing from Info.plist",
                details: nil
            ))
            return
        }
        if isVideo, info?["NSMicrophoneUsageDescription"] == nil {
            result(FlutterError(
                code: "invalid_args",
                message: "NSMicrophoneUsageDescription is missing from Info.plist",
                details: nil
            ))
            return
        }

        sessionToken &+= 1
        let currentToken = sessionToken
        request = captureRequest
        pendingResult = result
        cancelRequested = false
        isRecordingRequested = false
        isFinalizing = false

        requestAccess(for: .video) { [weak self] granted in
            guard let self = self, self.sessionToken == currentToken else { return }
            guard granted else {
                self.finish(FlutterError(
                    code: "permission_denied",
                    message: "The user did not allow camera access.",
                    details: nil
                ), token: currentToken)
                return
            }
            if isVideo {
                self.requestAccess(for: .audio) { [weak self] audioGranted in
                    guard let self = self, self.sessionToken == currentToken else { return }
                    self.startSession(withAudio: audioGranted, token: currentToken)
                }
            } else {
                self.startSession(withAudio: false, token: currentToken)
            }
        }
    }

    private func requestAccess(for type: AVMediaType, completion: @escaping (Bool) -> Void) {
        switch AVCaptureDevice.authorizationStatus(for: type) {
        case .authorized:
            completion(true)
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: type) { granted in
                DispatchQueue.main.async { completion(granted) }
            }
        default:
            completion(false)
        }
    }

    // MARK: - Device selection

    private func pickDevice(preferFront: Bool) -> AVCaptureDevice? {
        var types: [AVCaptureDevice.DeviceType] = [.builtInWideAngleCamera]
        if #available(macOS 14.0, *) {
            types.append(.external)
        } else {
            types.append(.externalUnknown)
        }
        let discovery = AVCaptureDevice.DiscoverySession(
            deviceTypes: types,
            mediaType: .video,
            position: .unspecified
        )
        let devices = discovery.devices
        let builtIn = devices.filter { $0.deviceType == .builtInWideAngleCamera }
        let external = devices.filter { $0.deviceType != .builtInWideAngleCamera }
        let ordered = preferFront ? builtIn + external : external + builtIn
        return ordered.first ?? AVCaptureDevice.default(for: .video)
    }

    // MARK: - Session

    private func startSession(withAudio: Bool, token: UInt64) {
        guard sessionToken == token, let request = request else { return }
        guard let device = pickDevice(preferFront: request.preferFront) else {
            finish(FlutterError(
                code: "unsupported",
                message: "No camera was found on this Mac",
                details: nil
            ), token: token)
            return
        }

        let session = AVCaptureSession()
        session.beginConfiguration()
        do {
            let input = try AVCaptureDeviceInput(device: device)
            guard session.canAddInput(input) else {
                throw CameraCaptureError.configuration("Unable to use the camera input")
            }
            session.addInput(input)

            if request.isVideo {
                if withAudio, let mic = AVCaptureDevice.default(for: .audio),
                   let audioInput = try? AVCaptureDeviceInput(device: mic),
                   session.canAddInput(audioInput)
                {
                    session.addInput(audioInput)
                }
                let movie = AVCaptureMovieFileOutput()
                guard session.canAddOutput(movie) else {
                    throw CameraCaptureError.configuration("Unable to record video")
                }
                session.addOutput(movie)
                if let seconds = request.maxDurationSeconds, seconds > 0 {
                    movie.maxRecordedDuration = CMTime(seconds: Double(seconds), preferredTimescale: 600)
                }
                movieOutput = movie
            } else {
                let photo = AVCapturePhotoOutput()
                guard session.canAddOutput(photo) else {
                    throw CameraCaptureError.configuration("Unable to capture photos")
                }
                session.addOutput(photo)
                photoOutput = photo
            }
        } catch {
            session.commitConfiguration()
            finish(FlutterError(
                code: "io_error",
                message: error.localizedDescription,
                details: nil
            ), token: token)
            return
        }
        session.commitConfiguration()
        self.session = session

        showPanel(session: session)
        sessionQueue.async { [weak self] in
            session.startRunning()
            DispatchQueue.main.async {
                guard let self = self,
                      self.sessionToken == token,
                      self.session === session,
                      !self.cancelRequested,
                      !self.isFinalizing
                else { return }
                let hasActiveConnection = self.hasActiveVideoConnection()
                if session.isRunning && hasActiveConnection {
                    self.primaryButton?.isEnabled = true
                    self.scheduleTestAutomation(token: token)
                }
            }
        }
    }

    private func hasActiveVideoConnection() -> Bool {
        if let photo = photoOutput {
            return photo.connections.contains { $0.isActive && $0.isEnabled }
        }
        if let movie = movieOutput {
            return movie.connections.contains { $0.isActive && $0.isEnabled }
        }
        return false
    }

    // MARK: - Test hook

    private func scheduleTestAutomation(token: UInt64) {
        guard ProcessInfo.processInfo.environment["XUE_HUA_CAMERA_TEST_AUTO"] == "1" else {
            return
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { [weak self] in
            guard let self = self,
                  self.sessionToken == token,
                  self.pendingResult != nil,
                  self.primaryButton?.isEnabled == true
            else { return }
            self.primaryTapped()
        }
    }

    func fileOutput(
        _ output: AVCaptureFileOutput,
        didStartRecordingTo _: URL,
        from _: [AVCaptureConnection]
    ) {
        let token = sessionToken
        DispatchQueue.main.async { [weak self] in
            guard let self = self,
                  self.sessionToken == token,
                  self.movieOutput === output
            else { return }
            if self.cancelRequested {
                output.stopRecording()
                return
            }
            guard ProcessInfo.processInfo.environment["XUE_HUA_CAMERA_TEST_AUTO"] == "1" else {
                return
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) { [weak self] in
                guard let self = self,
                      self.sessionToken == token,
                      self.movieOutput === output,
                      output.isRecording
                else { return }
                self.stopTapped()
            }
        }
    }

    // MARK: - UI

    private func showPanel(session: AVCaptureSession) {
        guard let request = request else { return }
        let size = NSSize(width: 640, height: 520)
        let panel = NSPanel(
            contentRect: NSRect(origin: .zero, size: size),
            styleMask: [.titled, .closable],
            backing: .buffered,
            defer: false
        )
        panel.title = request.isVideo ? "Record Video" : "Take Photo"
        panel.delegate = self
        panel.isReleasedWhenClosed = false

        let content = NSView(frame: NSRect(origin: .zero, size: size))
        content.wantsLayer = true

        let preview = NSView(frame: NSRect(x: 0, y: 48, width: size.width, height: size.height - 48))
        preview.wantsLayer = true
        preview.autoresizingMask = [.width, .height]
        let layer = AVCaptureVideoPreviewLayer(session: session)
        layer.videoGravity = .resizeAspect
        layer.frame = preview.bounds
        layer.autoresizingMask = [.layerWidthSizable, .layerHeightSizable]
        preview.layer?.addSublayer(layer)
        previewLayer = layer
        preview.layer?.backgroundColor = NSColor.black.cgColor
        content.addSubview(preview)

        let cancel = NSButton(title: "Cancel", target: self, action: #selector(cancelTapped))
        cancel.frame = NSRect(x: 16, y: 10, width: 100, height: 28)
        cancel.keyEquivalent = "\u{1b}"
        content.addSubview(cancel)
        cancelButton = cancel

        let primary = NSButton(
            title: request.isVideo ? "Record" : "Take Photo",
            target: self,
            action: #selector(primaryTapped)
        )
        primary.frame = NSRect(x: size.width - 136, y: 10, width: 120, height: 28)
        primary.keyEquivalent = "\r"
        primary.isEnabled = false
        content.addSubview(primary)
        primaryButton = primary

        if request.isVideo {
            let stop = NSButton(title: "Stop", target: self, action: #selector(stopTapped))
            stop.frame = primary.frame
            stop.isHidden = true
            content.addSubview(stop)
            stopButton = stop
        }

        panel.contentView = content
        self.panel = panel

        if let parent = NSApp.keyWindow ?? NSApp.mainWindow {
            parentWindow = parent
            parent.beginSheet(panel, completionHandler: nil)
        } else {
            panel.center()
            panel.makeKeyAndOrderFront(nil)
        }
    }

    private func closePanel() {
        guard let panel = panel else { return }
        panel.delegate = nil
        if let parent = parentWindow {
            parent.endSheet(panel)
        }
        panel.orderOut(nil)
        self.panel = nil
        parentWindow = nil
        primaryButton = nil
        stopButton = nil
        cancelButton = nil
    }

    @objc private func primaryTapped() {
        guard let request = request, !cancelRequested, !isFinalizing else { return }
        if request.isVideo {
            startRecording()
        } else {
            takePhoto()
        }
    }

    @objc private func stopTapped() {
        guard let movie = movieOutput, movie.isRecording, !isFinalizing else { return }
        isFinalizing = true
        stopButton?.isEnabled = false
        movie.stopRecording()
    }

    @objc private func cancelTapped() {
        cancelCapture()
    }

    func windowWillClose(_: Notification) {
        cancelCapture()
    }

    private func cancelCapture() {
        guard pendingResult != nil else { return }
        let token = sessionToken
        cancelRequested = true
        primaryButton?.isEnabled = false
        stopButton?.isEnabled = false
        cancelButton?.isEnabled = false

        if let movie = movieOutput, (movie.isRecording || isRecordingRequested) {
            if movie.isRecording {
                movie.stopRecording()
            }
            return
        }
        finish(nil, token: token)
    }

    // MARK: - Photo

    private func takePhoto() {
        guard let session = session, session.isRunning,
              let output = photoOutput,
              hasActiveVideoConnection(),
              !isFinalizing,
              !cancelRequested
        else { return }
        isFinalizing = true
        primaryButton?.isEnabled = false
        var settings = AVCapturePhotoSettings()
        if output.availablePhotoCodecTypes.contains(.jpeg) {
            settings = AVCapturePhotoSettings(format: [AVVideoCodecKey: AVVideoCodecType.jpeg])
        }
        output.capturePhoto(with: settings, delegate: self)
    }

    func photoOutput(
        _ output: AVCapturePhotoOutput,
        didFinishProcessingPhoto photo: AVCapturePhoto,
        error: Error?
    ) {
        let token = sessionToken
        DispatchQueue.main.async { [weak self] in
            guard let self = self,
                  self.sessionToken == token,
                  self.photoOutput === output,
                  self.pendingResult != nil
            else { return }
            if self.cancelRequested {
                self.finish(nil, token: token)
                return
            }
            if let error = error {
                self.finish(FlutterError(
                    code: "io_error",
                    message: error.localizedDescription,
                    details: nil
                ), token: token)
                return
            }
            guard let data = photo.fileDataRepresentation(), let request = self.request else {
                self.finish(FlutterError(
                    code: "io_error",
                    message: "The camera did not return a photo",
                    details: nil
                ), token: token)
                return
            }
            DispatchQueue.global(qos: .userInitiated).async {
                do {
                    let (url, map) = try self.savePhoto(data: data, request: request)
                    DispatchQueue.main.async {
                        guard self.sessionToken == token, self.pendingResult != nil, !self.cancelRequested else {
                            try? FileManager.default.removeItem(at: url)
                            return
                        }
                        self.finish(["file": map], token: token)
                    }
                } catch {
                    DispatchQueue.main.async {
                        guard self.sessionToken == token, self.pendingResult != nil else { return }
                        self.finish(FlutterError(
                            code: "io_error",
                            message: error.localizedDescription,
                            details: nil
                        ), token: token)
                    }
                }
            }
        }
    }

    private func savePhoto(data: Data, request: CameraCaptureRequest) throws -> (URL, [String: Any?]) {
        let name = "\(UUID().uuidString).jpg"
        let url = try cacheDirectory().appendingPathComponent(name)
        let validMaxW = request.maxWidth.flatMap { $0.isFinite && $0 > 0 ? $0 : nil }
        let validMaxH = request.maxHeight.flatMap { $0.isFinite && $0 > 0 ? $0 : nil }
        let validQuality = request.imageQuality.flatMap { $0 >= 0 && $0 <= 100 ? $0 : nil }
        let needsEncode = validMaxW != nil || validMaxH != nil || validQuality != nil
        if !needsEncode {
            try data.write(to: url)
            return (url, try map(for: url, name: name, withData: request.withData))
        }

        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let props = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any],
              var width = (props[kCGImagePropertyPixelWidth] as? NSNumber)?.doubleValue,
              var height = (props[kCGImagePropertyPixelHeight] as? NSNumber)?.doubleValue,
              width > 0, height > 0
        else {
            throw CameraCaptureError.configuration("Unable to read the captured photo")
        }

        // Account for EXIF orientation 5...8 where width and height swap after transform.
        if let orientation = (props[kCGImagePropertyOrientation] as? NSNumber)?.intValue,
           (5...8).contains(orientation)
        {
            swap(&width, &height)
        }

        let (targetWidth, targetHeight) = Self.targetSize(
            width: width,
            height: height,
            maxWidth: validMaxW,
            maxHeight: validMaxH
        )
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: max(targetWidth, targetHeight),
        ]
        guard let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary),
              let destination = CGImageDestinationCreateWithURL(
                  url as CFURL, "public.jpeg" as CFString, 1, nil
              )
        else {
            throw CameraCaptureError.configuration("Unable to encode the captured photo")
        }
        let quality = Double(validQuality ?? 100) / 100
        CGImageDestinationAddImage(
            destination,
            image,
            [kCGImageDestinationLossyCompressionQuality: quality] as CFDictionary
        )
        guard CGImageDestinationFinalize(destination) else {
            throw CameraCaptureError.configuration("Unable to write the captured photo")
        }
        return (url, try map(for: url, name: name, withData: request.withData))
    }

    static func targetSize(
        width: Double, height: Double, maxWidth: Double?, maxHeight: Double?
    ) -> (Double, Double) {
        var factor = 1.0
        if let maxWidth = maxWidth, maxWidth.isFinite, maxWidth > 0 {
            factor = max(factor, width / maxWidth)
        }
        if let maxHeight = maxHeight, maxHeight.isFinite, maxHeight > 0 {
            factor = max(factor, height / maxHeight)
        }
        if factor <= 1 {
            return (width, height)
        }
        return (max(1, (width / factor).rounded(.down)), max(1, (height / factor).rounded(.down)))
    }

    // MARK: - Video

    private func startRecording() {
        guard let session = session, session.isRunning,
              let movie = movieOutput,
              hasActiveVideoConnection(),
              !movie.isRecording,
              !isRecordingRequested,
              !isFinalizing,
              !cancelRequested
        else { return }
        let token = sessionToken
        do {
            let url = try cacheDirectory().appendingPathComponent("\(UUID().uuidString).mov")
            recordingURL = url
            isRecordingRequested = true
            primaryButton?.isHidden = true
            stopButton?.isHidden = false
            stopButton?.isEnabled = true
            movie.startRecording(to: url, recordingDelegate: self)
        } catch {
            isRecordingRequested = false
            finish(FlutterError(
                code: "io_error",
                message: error.localizedDescription,
                details: nil
            ), token: token)
        }
    }

    func fileOutput(
        _ output: AVCaptureFileOutput,
        didFinishRecordingTo outputFileURL: URL,
        from _: [AVCaptureConnection],
        error: Error?
    ) {
        let token = sessionToken
        DispatchQueue.main.async { [weak self] in
            guard let self = self,
                  self.sessionToken == token,
                  self.movieOutput === output,
                  self.pendingResult != nil
            else {
                try? FileManager.default.removeItem(at: outputFileURL)
                return
            }
            self.isRecordingRequested = false
            let nsError = error as NSError?
            let finishedOK = nsError == nil
                || (nsError?.userInfo[AVErrorRecordingSuccessfullyFinishedKey] as? Bool) == true
            if self.cancelRequested {
                try? FileManager.default.removeItem(at: outputFileURL)
                self.finish(nil, token: token)
                return
            }
            guard finishedOK else {
                try? FileManager.default.removeItem(at: outputFileURL)
                self.finish(FlutterError(
                    code: "io_error",
                    message: nsError?.localizedDescription ?? "Recording failed",
                    details: nil
                ), token: token)
                return
            }
            let withData = self.request?.withData ?? false
            DispatchQueue.global(qos: .userInitiated).async {
                do {
                    let map = try self.map(
                        for: outputFileURL,
                        name: outputFileURL.lastPathComponent,
                        withData: withData
                    )
                    DispatchQueue.main.async {
                        guard self.sessionToken == token, self.pendingResult != nil, !self.cancelRequested else {
                            try? FileManager.default.removeItem(at: outputFileURL)
                            return
                        }
                        self.finish(["file": map], token: token)
                    }
                } catch {
                    DispatchQueue.main.async {
                        try? FileManager.default.removeItem(at: outputFileURL)
                        guard self.sessionToken == token, self.pendingResult != nil else { return }
                        self.finish(FlutterError(
                            code: "io_error",
                            message: error.localizedDescription,
                            details: nil
                        ), token: token)
                    }
                }
            }
        }
    }

    // MARK: - Helpers

    private func cacheDirectory() throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("xue_hua_file_operations", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private func map(for url: URL, name: String, withData: Bool) throws -> [String: Any?] {
        var size = (try? url.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0
        var bytes: FlutterStandardTypedData?
        if withData {
            let data = try Data(contentsOf: url)
            bytes = FlutterStandardTypedData(bytes: data)
            size = data.count
        }
        return [
            "name": name,
            "size": size,
            "path": url.path,
            "bytes": bytes,
            "identifier": url.absoluteString,
        ]
    }

    private func finish(_ value: Any?, token: UInt64) {
        guard sessionToken == token else { return }
        sessionToken &+= 1
        let result = pendingResult
        pendingResult = nil
        request = nil
        cancelRequested = false
        isRecordingRequested = false
        isFinalizing = false
        recordingURL = nil
        let session = self.session
        let layer = previewLayer
        self.session = nil
        previewLayer = nil
        photoOutput = nil
        movieOutput = nil
        closePanel()
        sessionQueue.async {
            session?.stopRunning()
            _ = layer
        }
        result?(value)
    }
}
