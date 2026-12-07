import Flutter
import Photos
import PhotosUI
import UIKit
import UniformTypeIdentifiers

/// Handles file/media/directory picking and `saveFile` export on iOS.
internal final class DocumentPickerHandler: NSObject,
    UIDocumentPickerDelegate,
    PHPickerViewControllerDelegate,
    UIAdaptivePresentationControllerDelegate
{
    private let rootViewControllerProvider: () -> UIViewController?
    private let fileOpenHandler: FileOpenHandler
    private let cameraCapture: CameraCapture

    private var pendingResult: FlutterResult?
    private var pendingWithData = false
    private var pendingMaxFiles: Int?
    private var pendingMode: FileOperationMode = .pickFile
    private var saveFileName: String = "file"
    private var pendingExportTempDir: URL?

    var isBusy: Bool {
        pendingResult != nil
    }

    init(
        rootViewControllerProvider: @escaping () -> UIViewController?,
        fileOpenHandler: FileOpenHandler,
        cameraCapture: CameraCapture
    ) {
        self.rootViewControllerProvider = rootViewControllerProvider
        self.fileOpenHandler = fileOpenHandler
        self.cameraCapture = cameraCapture
        super.init()
    }

    func pick(
        call: FlutterMethodCall,
        result: @escaping FlutterResult,
        multiple: Bool,
        directory: Bool
    ) {
        guard pendingResult == nil, !cameraCapture.isBusy else {
            result(FlutterError(
                code: "invalid_args",
                message: "Another file operation is in progress",
                details: nil
            ))
            return
        }
        guard let presenter = rootViewControllerProvider() else {
            result(FlutterError(code: "unknown", message: "No view controller", details: nil))
            return
        }

        let args = call.arguments as? [String: Any]
        pendingResult = result
        pendingWithData = args?["withData"] as? Bool ?? false
        pendingMaxFiles = args?["maxFiles"] as? Int
        pendingMode = directory ? .pickDirectory : (multiple ? .pickFiles : .pickFile)

        if !directory, let mediaType = photoPickerType(from: args) {
            if isCustomMediaPickerRequested(from: args) {
                presentCustomMediaPicker(
                    type: mediaType,
                    multiple: multiple,
                    maxFiles: pendingMaxFiles,
                    withData: pendingWithData,
                    args: args,
                    presenter: presenter
                )
                return
            }
            presentPhotoPicker(
                type: mediaType,
                multiple: multiple,
                maxFiles: pendingMaxFiles,
                presenter: presenter
            )
            return
        }

        let picker = makeOpenPicker(directory: directory, args: args)
        picker.delegate = self
        picker.presentationController?.delegate = self
        picker.allowsMultipleSelection = multiple && !directory
        presenter.present(picker, animated: true)
    }

    func saveFile(call: FlutterMethodCall, result: @escaping FlutterResult) {
        guard pendingResult == nil, !cameraCapture.isBusy else {
            result(FlutterError(
                code: "invalid_args",
                message: "Another file operation is in progress",
                details: nil
            ))
            return
        }
        guard let presenter = rootViewControllerProvider() else {
            result(FlutterError(code: "unknown", message: "No view controller", details: nil))
            return
        }

        let args = call.arguments as? [String: Any]
        let rawFileName = args?["fileName"] as? String ?? ""
        let trimmedName = rawFileName.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmedName.isEmpty || trimmedName == "." || trimmedName == ".." ||
            rawFileName.contains("/") || rawFileName.contains("\\") || rawFileName.contains("\0")
        {
            result(FlutterError(
                code: "invalid_args",
                message: "fileName must be a non-empty file name without path separators",
                details: nil
            ))
            return
        }

        let flutterData = args?["bytes"] as? FlutterStandardTypedData
        let sourcePath = args?["sourcePath"] as? String
        if flutterData == nil, sourcePath == nil || sourcePath!.isEmpty {
            result(FlutterError(
                code: "invalid_args",
                message: "Either bytes or sourcePath must be provided",
                details: nil
            ))
            return
        }

        let exportDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("xue_hua_export", isDirectory: true)
            .appendingPathComponent(UUID().uuidString, isDirectory: true)
        let tempURL = exportDir.appendingPathComponent(trimmedName)

        do {
            try FileManager.default.createDirectory(at: exportDir, withIntermediateDirectories: true)
            if let flutterData = flutterData {
                try flutterData.data.write(to: tempURL, options: .atomic)
            } else if let sourcePath = sourcePath {
                let source = URL(fileURLWithPath: sourcePath)
                guard FileManager.default.fileExists(atPath: source.path) else {
                    try? FileManager.default.removeItem(at: exportDir)
                    result(FlutterError(
                        code: "not_found",
                        message: "File not found: \(sourcePath)",
                        details: nil
                    ))
                    return
                }
                try FileManager.default.copyItem(at: source, to: tempURL)
            }

            pendingResult = result
            pendingMode = .saveFile
            saveFileName = trimmedName
            pendingExportTempDir = exportDir

            let picker = UIDocumentPickerViewController(forExporting: [tempURL], asCopy: true)
            picker.delegate = self
            picker.presentationController?.delegate = self
            presenter.present(picker, animated: true)
        } catch {
            try? FileManager.default.removeItem(at: exportDir)
            result(FlutterError(code: "io_error", message: error.localizedDescription, details: nil))
        }
    }

    private func makeOpenPicker(
        directory: Bool,
        args: [String: Any]?
    ) -> UIDocumentPickerViewController {
        let types: [UTType] = directory ? [.folder] : UTTypeResolver.contentTypes(from: args)
        return UIDocumentPickerViewController(
            forOpeningContentTypes: types,
            asCopy: !directory
        )
    }

    private func isCustomMediaPickerRequested(from args: [String: Any]?) -> Bool {
        guard let opts = args?["mediaPickerOptions"] as? [String: Any] else { return false }
        return (opts["mode"] as? String) == "custom"
    }

    private func photoPickerType(from args: [String: Any]?) -> String? {
        if let mimes = args?["allowedMimeTypes"] as? [String],
           mimes.contains(where: { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty })
        {
            return nil
        }
        if let exts = args?["allowedExtensions"] as? [String],
           exts.contains(where: { !$0.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: ".")).isEmpty })
        {
            return nil
        }
        switch args?["type"] as? String {
        case "image": return "image"
        case "video": return "video"
        case "media": return "media"
        default: return nil
        }
    }

    private func presentCustomMediaPicker(
        type: String,
        multiple: Bool,
        maxFiles: Int?,
        withData: Bool,
        args: [String: Any]?,
        presenter: UIViewController
    ) {
        let openWithStatus: (PHAuthorizationStatus) -> Void = { [weak self] status in
            guard let self = self else { return }
            let optionsDict = args?["mediaPickerOptions"] as? [String: Any]
            let config = CustomMediaPickerConfig.from(
                mediaType: type,
                multiple: multiple,
                maxFiles: maxFiles,
                withData: withData,
                optionsDict: optionsDict
            )
            let controller = CustomMediaPickerViewController(
                config: config,
                authStatus: status,
                onComplete: { [weak self] assets in
                    guard let self = self else { return }
                    let result = self.pendingResult
                    let mode = self.pendingMode
                    let includeData = self.pendingWithData
                    self.clearPending()
                    guard let result = result else { return }
                    guard let assets = assets, !assets.isEmpty else {
                        result(nil)
                        return
                    }
                    PhotoLibraryRepository().exportAssets(assets, withData: includeData) { maps, error in
                        if let error = error {
                            result(FlutterError(
                                code: "io_error",
                                message: error.localizedDescription,
                                details: nil
                            ))
                            return
                        }
                        if mode == .pickFile {
                            if let first = maps.first {
                                result(["file": first])
                            } else {
                                result(nil)
                            }
                        } else {
                            result(["files": maps])
                        }
                    }
                },
                onOpenInOtherApp: { [weak self] in
                    guard let self = self else { return }
                    guard let topPresenter = self.rootViewControllerProvider() else {
                        let result = self.pendingResult
                        self.clearPending()
                        result?(FlutterError(
                            code: "unknown",
                            message: "No view controller available",
                            details: nil
                        ))
                        return
                    }
                    self.presentPhotoPicker(
                        type: type,
                        multiple: multiple,
                        maxFiles: maxFiles,
                        presenter: topPresenter
                    )
                },
                onLaunchCamera: { [weak self] in
                    guard let self = self else { return }
                    let result = self.pendingResult
                    let mode = self.pendingMode
                    let includeData = self.pendingWithData
                    self.clearPending()
                    guard let result = result else { return }
                    guard let topPresenter = self.rootViewControllerProvider() else {
                        result(FlutterError(
                            code: "unknown",
                            message: "No view controller available",
                            details: nil
                        ))
                        return
                    }
                    let captureCall = FlutterMethodCall(
                        methodName: type == "video" ? "captureVideo" : "capturePhoto",
                        arguments: ["preferredCamera": "rear", "withData": includeData]
                    )
                    self.cameraCapture.capture(
                        call: captureCall,
                        result: { captureRes in
                            if mode == .pickFiles,
                               let dict = captureRes as? [String: Any],
                               let file = dict["file"]
                            {
                                result(["files": [file]])
                            } else {
                                result(captureRes)
                            }
                        },
                        isVideo: type == "video",
                        presenter: topPresenter
                    )
                }
            )
            let activePresenter = self.rootViewControllerProvider() ?? presenter
            activePresenter.present(controller, animated: false)
        }

        let currentStatus = PHPhotoLibrary.authorizationStatus(for: .readWrite)
        if currentStatus == .notDetermined {
            PHPhotoLibrary.requestAuthorization(for: .readWrite) { newStatus in
                DispatchQueue.main.async {
                    openWithStatus(newStatus)
                }
            }
        } else {
            DispatchQueue.main.async {
                openWithStatus(currentStatus)
            }
        }
    }

    private func presentPhotoPicker(
        type: String,
        multiple: Bool,
        maxFiles: Int?,
        presenter: UIViewController
    ) {
        var config = PHPickerConfiguration(photoLibrary: .shared())
        switch type {
        case "image": config.filter = .images
        case "video": config.filter = .videos
        default: config.filter = .any(of: [.images, .videos])
        }
        config.selectionLimit = multiple ? (maxFiles ?? 0) : 1
        config.preferredAssetRepresentationMode = .current
        let picker = PHPickerViewController(configuration: config)
        picker.delegate = self
        picker.presentationController?.delegate = self
        presenter.present(picker, animated: true)
    }

    private func loadPhotoPickerResults(
        _ results: [PHPickerResult],
        withData: Bool,
        completion: @escaping ([[String: Any?]], Error?) -> Void
    ) {
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            guard let self = self else { return }
            let group = DispatchGroup()
            var maps = [[String: Any?]?](repeating: nil, count: results.count)
            var firstError: Error?
            let lock = NSLock()

            for (index, item) in results.enumerated() {
                group.enter()
                let provider = item.itemProvider
                let assetIdentifier = item.assetIdentifier
                let typeIdentifier = provider.hasItemConformingToTypeIdentifier(
                    UTType.movie.identifier
                ) ? UTType.movie.identifier : UTType.image.identifier
                provider.loadFileRepresentation(forTypeIdentifier: typeIdentifier) { [weak self] url, error in
                    defer { group.leave() }
                    guard let self = self else { return }
                    if let url = url {
                        do {
                            let map = try self.copiedFileMap(
                                from: url,
                                name: url.lastPathComponent,
                                withData: withData,
                                identifier: assetIdentifier
                            )
                            lock.lock()
                            maps[index] = map
                            lock.unlock()
                            return
                        } catch {
                            lock.lock()
                            if firstError == nil {
                                firstError = error
                            }
                            lock.unlock()
                            return
                        }
                    }
                    lock.lock()
                    if firstError == nil {
                        firstError = error ?? NSError(
                            domain: "xue_hua_file_operations",
                            code: -1,
                            userInfo: [
                                NSLocalizedDescriptionKey: "Unable to load picked media",
                            ]
                        )
                    }
                    lock.unlock()
                }
            }

            group.notify(queue: .main) {
                if let error = firstError {
                    completion([], error)
                } else {
                    completion(maps.compactMap { $0 }, nil)
                }
            }
        }
    }

    private func fileMap(from url: URL, withData: Bool) throws -> [String: Any?] {
        let access = url.startAccessingSecurityScopedResource()
        defer {
            if access {
                url.stopAccessingSecurityScopedResource()
            }
        }

        let values = try url.resourceValues(forKeys: [.nameKey])
        let name = values.name ?? url.lastPathComponent
        return try copiedFileMap(
            from: url,
            name: name,
            withData: withData,
            identifier: url.absoluteString
        )
    }

    private func copiedFileMap(
        from url: URL,
        name: String,
        withData: Bool,
        identifier: String?
    ) throws -> [String: Any?] {
        let cacheURL = FileManager.default.temporaryDirectory
            .appendingPathComponent("xue_hua_file_operations", isDirectory: true)
        try FileManager.default.createDirectory(at: cacheURL, withIntermediateDirectories: true)
        let dest = cacheURL.appendingPathComponent("\(UUID().uuidString)_\(name)")
        if FileManager.default.fileExists(atPath: dest.path) {
            try FileManager.default.removeItem(at: dest)
        }
        try FileManager.default.copyItem(at: url, to: dest)

        var size = (try? dest.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0
        var bytes: FlutterStandardTypedData?
        if withData {
            let data = try Data(contentsOf: dest)
            bytes = FlutterStandardTypedData(bytes: data)
            size = data.count
        }

        return [
            "name": name,
            "size": size,
            "path": dest.path,
            "bytes": bytes,
            "identifier": identifier,
        ]
    }

    private func clearPending() {
        pendingResult = nil
        pendingWithData = false
        pendingMaxFiles = nil
        pendingMode = .pickFile
        saveFileName = "file"
        if let dir = pendingExportTempDir {
            try? FileManager.default.removeItem(at: dir)
            pendingExportTempDir = nil
        }
    }

    // MARK: - UIAdaptivePresentationControllerDelegate

    func presentationControllerDidDismiss(_: UIPresentationController) {
        let result = pendingResult
        clearPending()
        result?(nil)
    }

    // MARK: - UIDocumentPickerDelegate

    func documentPickerWasCancelled(_: UIDocumentPickerViewController) {
        let result = pendingResult
        clearPending()
        result?(nil)
    }

    func documentPicker(
        _: UIDocumentPickerViewController,
        didPickDocumentsAt urls: [URL]
    ) {
        let result = pendingResult
        let mode = pendingMode
        let withData = pendingWithData
        let maxFiles = pendingMaxFiles
        let fileName = saveFileName
        clearPending()
        guard let result = result else { return }

        switch mode {
        case .pickFile:
            guard let url = urls.first else {
                result(nil)
                return
            }
            DispatchQueue.global(qos: .userInitiated).async { [weak self] in
                guard let self = self else { return }
                do {
                    let map = try self.fileMap(from: url, withData: withData)
                    DispatchQueue.main.async { result(["file": map]) }
                } catch {
                    DispatchQueue.main.async {
                        result(FlutterError(
                            code: "io_error",
                            message: error.localizedDescription,
                            details: nil
                        ))
                    }
                }
            }
        case .pickFiles:
            if let max = maxFiles, urls.count > max {
                result(FlutterError(
                    code: "too_many_files",
                    message: "Selected \(urls.count) files but maxFiles is \(max)",
                    details: ["selected": urls.count, "maxFiles": max]
                ))
                return
            }
            DispatchQueue.global(qos: .userInitiated).async { [weak self] in
                guard let self = self else { return }
                do {
                    let files = try urls.map { try self.fileMap(from: $0, withData: withData) }
                    DispatchQueue.main.async { result(["files": files]) }
                } catch {
                    DispatchQueue.main.async {
                        result(FlutterError(
                            code: "io_error",
                            message: error.localizedDescription,
                            details: nil
                        ))
                    }
                }
            }
        case .pickDirectory:
            guard let url = urls.first else {
                result(nil)
                return
            }
            do {
                let identifier = try fileOpenHandler.securityScopedBookmarkIdentifier(for: url)
                result([
                    "path": url.path,
                    "name": url.lastPathComponent,
                    "identifier": identifier,
                ])
            } catch {
                result(FlutterError(code: "io_error", message: error.localizedDescription, details: nil))
            }
        case .saveFile:
            guard let url = urls.first else {
                result(nil)
                return
            }
            result([
                "path": url.path,
                "name": fileName,
            ])
        }
    }

    // MARK: - PHPickerViewControllerDelegate

    func picker(
        _ picker: PHPickerViewController,
        didFinishPicking results: [PHPickerResult]
    ) {
        let result = pendingResult
        let mode = pendingMode
        let withData = pendingWithData
        clearPending()

        picker.dismiss(animated: true) { [weak self] in
            guard let result = result else { return }
            if results.isEmpty {
                result(nil)
                return
            }
            guard let self = self else {
                result(nil)
                return
            }
            self.loadPhotoPickerResults(results, withData: withData) { maps, error in
                if let error = error {
                    result(FlutterError(
                        code: "io_error",
                        message: error.localizedDescription,
                        details: nil
                    ))
                    return
                }
                if mode == .pickFile {
                    if let first = maps.first {
                        result(["file": first])
                    } else {
                        result(nil)
                    }
                } else {
                    result(["files": maps])
                }
            }
        }
    }
}
