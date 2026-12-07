import FlutterMacOS
import Photos

internal enum GallerySaver {
    private static let albumQueue = DispatchQueue(label: "com.kurban.xue_hua_file_operations.macos.gallery_album")

    static func permissionStatus(call _: FlutterMethodCall, result: @escaping FlutterResult) {
        result(wireName(for: PHPhotoLibrary.authorizationStatus(for: .readWrite)))
    }

    static func requestPermission(call _: FlutterMethodCall, result: @escaping FlutterResult) {
        if let missingKeyError = missingUsageDescriptionError() {
            result(missingKeyError)
            return
        }
        requestAccess(.readWrite) { status in
            result(wireName(for: status))
        }
    }

    static func save(call: FlutterMethodCall, result: @escaping FlutterResult) {
        let args = call.arguments as? [String: Any]
        let rawFileName = args?["fileName"] as? String ?? ""
        let flutterData = args?["bytes"] as? FlutterStandardTypedData
        let sourcePath = args?["sourcePath"] as? String
        let type = args?["type"] as? String
        let albumName = (args?["albumName"] as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines)

        let cleanName: String
        do {
            cleanName = try sanitizeFileName(rawFileName)
        } catch {
            result(FlutterError(
                code: "invalid_args",
                message: error.localizedDescription,
                details: nil
            ))
            return
        }

        if flutterData == nil, sourcePath == nil || sourcePath!.isEmpty {
            result(FlutterError(
                code: "invalid_args",
                message: "Either bytes or sourcePath must be provided",
                details: nil
            ))
            return
        }
        guard type == "image" || type == "video" else {
            result(FlutterError(
                code: "invalid_args",
                message: "type must be image or video",
                details: nil
            ))
            return
        }

        if let missingKeyError = missingUsageDescriptionError() {
            result(missingKeyError)
            return
        }

        let isVideo = type == "video"
        let wantsAlbum = !(albumName ?? "").isEmpty
        let effectiveName = ensureMediaExtension(
            fileName: cleanName,
            sourcePath: sourcePath,
            isVideo: isVideo
        )

        do {
            let fileURL = try prepareFileURL(
                fileName: effectiveName,
                bytes: flutterData?.data,
                sourcePath: sourcePath
            )
            requestAccess(.readWrite) { status in
                switch status {
                case .authorized:
                    if wantsAlbum, let albumName = albumName {
                        saveWithSerializedAlbum(
                            fileURL: fileURL,
                            displayName: effectiveName,
                            isVideo: isVideo,
                            albumName: albumName,
                            result: result
                        )
                    } else {
                        performSave(
                            fileURL: fileURL,
                            displayName: effectiveName,
                            isVideo: isVideo,
                            albumName: nil,
                            existingAlbum: nil,
                            result: result
                        )
                    }
                case .limited:
                    performSave(
                        fileURL: fileURL,
                        displayName: effectiveName,
                        isVideo: isVideo,
                        albumName: nil,
                        existingAlbum: nil,
                        result: result
                    )
                case .denied, .restricted:
                    try? FileManager.default.removeItem(at: fileURL)
                    result(FlutterError(
                        code: "permission_denied",
                        message: "Photo library access was denied",
                        details: nil
                    ))
                default:
                    performSave(
                        fileURL: fileURL,
                        displayName: effectiveName,
                        isVideo: isVideo,
                        albumName: nil,
                        existingAlbum: nil,
                        result: result
                    )
                }
            }
        } catch let error as NSError {
            let code = error.domain == NSCocoaErrorDomain &&
                error.code == NSFileReadNoSuchFileError
                ? "not_found"
                : "io_error"
            result(FlutterError(code: code, message: error.localizedDescription, details: nil))
        } catch {
            result(FlutterError(code: "io_error", message: error.localizedDescription, details: nil))
        }
    }

    private static func missingUsageDescriptionError() -> FlutterError? {
        guard Bundle.main.infoDictionary?["NSPhotoLibraryUsageDescription"] != nil else {
            return FlutterError(
                code: "invalid_args",
                message: "NSPhotoLibraryUsageDescription is missing from Info.plist",
                details: nil
            )
        }
        return nil
    }

    private static func sanitizeFileName(_ raw: String) throws -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty || trimmed == "." || trimmed == ".." ||
            trimmed.contains("/") || trimmed.contains("\\") || trimmed.contains("\0")
        {
            throw NSError(
                domain: "xue_hua_file_operations",
                code: -10,
                userInfo: [NSLocalizedDescriptionKey: "fileName must be a valid file name without path separators"]
            )
        }
        return trimmed
    }

    private static func ensureMediaExtension(
        fileName: String,
        sourcePath: String?,
        isVideo: Bool
    ) -> String {
        let ext = (fileName as NSString).pathExtension
        if !ext.isEmpty { return fileName }
        if let sourcePath = sourcePath {
            let sourceExt = (sourcePath as NSString).pathExtension
            if !sourceExt.isEmpty {
                return "\(fileName).\(sourceExt)"
            }
        }
        return isVideo ? "\(fileName).mp4" : fileName
    }

    private static func wireName(for status: PHAuthorizationStatus) -> String {
        switch status {
        case .authorized:
            return "granted"
        case .limited:
            return "limited"
        case .restricted:
            return "restricted"
        case .denied:
            return "permanentlyDenied"
        case .notDetermined:
            return "denied"
        @unknown default:
            return "denied"
        }
    }

    private static func requestAccess(
        _ level: PHAccessLevel,
        completion: @escaping (PHAuthorizationStatus) -> Void
    ) {
        let apply = {
            let existing = PHPhotoLibrary.authorizationStatus(for: level)
            if existing != .notDetermined {
                completion(existing)
                return
            }
            PHPhotoLibrary.requestAuthorization(for: level) { newStatus in
                DispatchQueue.main.async {
                    completion(newStatus)
                }
            }
        }
        if Thread.isMainThread {
            apply()
        } else {
            DispatchQueue.main.async(execute: apply)
        }
    }

    private static func prepareFileURL(
        fileName: String,
        bytes: Data?,
        sourcePath: String?
    ) throws -> URL {
        let temp = FileManager.default.temporaryDirectory
            .appendingPathComponent("xue_hua_gallery_\(UUID().uuidString)_\(fileName)")
        if let bytes = bytes {
            try bytes.write(to: temp, options: .atomic)
            return temp
        }
        let source = URL(fileURLWithPath: sourcePath!)
        let scoped = source.startAccessingSecurityScopedResource()
        defer {
            if scoped {
                source.stopAccessingSecurityScopedResource()
            }
        }
        guard FileManager.default.fileExists(atPath: source.path) else {
            throw NSError(
                domain: NSCocoaErrorDomain,
                code: NSFileReadNoSuchFileError,
                userInfo: [NSLocalizedDescriptionKey: "File not found: \(sourcePath!)"]
            )
        }
        try FileManager.default.copyItem(at: source, to: temp)
        return temp
    }

    private static func fetchWritableAlbum(named albumName: String) -> PHAssetCollection? {
        let collections = PHAssetCollection.fetchAssetCollections(
            with: .album,
            subtype: .albumRegular,
            options: nil
        )
        var existing: PHAssetCollection?
        collections.enumerateObjects { collection, _, stop in
            if collection.localizedTitle == albumName && collection.canPerform(.addContent) {
                existing = collection
                stop.pointee = true
            }
        }
        return existing
    }

    private static func saveWithSerializedAlbum(
        fileURL: URL,
        displayName: String,
        isVideo: Bool,
        albumName: String,
        result: @escaping FlutterResult
    ) {
        albumQueue.async {
            let semaphore = DispatchSemaphore(value: 0)
            let existingAlbum = fetchWritableAlbum(named: albumName)
            performSave(
                fileURL: fileURL,
                displayName: displayName,
                isVideo: isVideo,
                albumName: albumName,
                existingAlbum: existingAlbum,
                result: result,
                onComplete: { semaphore.signal() }
            )
            semaphore.wait()
        }
    }

    private static func performSave(
        fileURL: URL,
        displayName: String,
        isVideo: Bool,
        albumName: String?,
        existingAlbum: PHAssetCollection?,
        result: @escaping FlutterResult,
        onComplete: (() -> Void)? = nil
    ) {
        var localIdentifier: String?
        PHPhotoLibrary.shared().performChanges {
            let request: PHAssetChangeRequest?
            if isVideo {
                request = PHAssetChangeRequest.creationRequestForAssetFromVideo(atFileURL: fileURL)
            } else {
                request = PHAssetChangeRequest.creationRequestForAssetFromImage(atFileURL: fileURL)
            }
            guard let request = request,
                  let placeholder = request.placeholderForCreatedAsset
            else {
                return
            }
            localIdentifier = placeholder.localIdentifier
            if let albumName = albumName {
                add(placeholder, toAlbumNamed: albumName, existingAlbum: existingAlbum)
            }
        } completionHandler: { success, error in
            try? FileManager.default.removeItem(at: fileURL)
            onComplete?()
            DispatchQueue.main.async {
                if let error = error {
                    result(flutterError(from: error))
                    return
                }
                guard success, let localIdentifier = localIdentifier else {
                    result(FlutterError(
                        code: "io_error",
                        message: "Unable to save media to the photo library",
                        details: nil
                    ))
                    return
                }
                result([
                    "name": displayName,
                    "path": NSNull(),
                    "identifier": localIdentifier,
                ] as [String: Any])
            }
        }
    }

    private static func flutterError(from error: Error) -> FlutterError {
        let nsError = error as NSError
        if nsError.domain == PHPhotosError.errorDomain &&
            (nsError.code == 3310 || nsError.code == 3311)
        {
            return FlutterError(
                code: "permission_denied",
                message: nsError.localizedDescription,
                details: nil
            )
        }
        return FlutterError(
            code: "io_error",
            message: nsError.localizedDescription,
            details: nil
        )
    }

    private static func add(
        _ placeholder: PHObjectPlaceholder,
        toAlbumNamed albumName: String,
        existingAlbum: PHAssetCollection?
    ) {
        if let existingAlbum = existingAlbum,
           existingAlbum.canPerform(.addContent),
           let albumChange = PHAssetCollectionChangeRequest(for: existingAlbum)
        {
            albumChange.addAssets([placeholder] as NSArray)
        } else {
            let albumChange = PHAssetCollectionChangeRequest
                .creationRequestForAssetCollection(withTitle: albumName)
            albumChange.addAssets([placeholder] as NSArray)
        }
    }
}
