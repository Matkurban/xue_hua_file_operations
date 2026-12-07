import Cocoa
import FlutterMacOS

/// Handles `NSOpenPanel` and `NSSavePanel` operations on macOS.
internal final class FilePanelHandler {
    private static let testPickFileEnv = "XUE_HUA_TEST_PICK_FILE"
    private static let testPickFilesEnv = "XUE_HUA_TEST_PICK_FILES"
    private static let testPickDirEnv = "XUE_HUA_TEST_PICK_DIR"
    private static let testSaveFileEnv = "XUE_HUA_TEST_SAVE_FILE"

    private static func env(_ name: String) -> String? {
        let value = ProcessInfo.processInfo.environment[name]
        guard let value, !value.isEmpty else { return nil }
        return value
    }

    private static func testHookIsCancel(_ value: String) -> Bool {
        value == "CANCEL"
    }

    private static func splitColonPaths(_ value: String) -> [String] {
        value.split(separator: ":", omittingEmptySubsequences: true).map(String.init)
    }

    func pick(
        call: FlutterMethodCall,
        result: @escaping FlutterResult,
        multiple: Bool,
        directory: Bool
    ) {
        let args = call.arguments as? [String: Any]
        let withData = args?["withData"] as? Bool ?? false
        let maxFiles = args?["maxFiles"] as? Int

        if directory {
            if let hook = Self.env(Self.testPickDirEnv) {
                if Self.testHookIsCancel(hook) {
                    result(nil)
                    return
                }
                let url = URL(fileURLWithPath: hook)
                result([
                    "path": url.path,
                    "name": url.lastPathComponent,
                    "identifier": url.absoluteString,
                ])
                return
            }
        } else {
            let hookEnv = multiple ? Self.testPickFilesEnv : Self.testPickFileEnv
            var hook = Self.env(hookEnv)
            if multiple, hook == nil {
                hook = Self.env(Self.testPickFileEnv)
            }
            if let hook {
                if Self.testHookIsCancel(hook) {
                    result(nil)
                    return
                }
                let paths = Self.splitColonPaths(hook)
                if paths.isEmpty {
                    result(nil)
                    return
                }
                if !multiple {
                    DispatchQueue.global(qos: .userInitiated).async {
                        do {
                            let file = try Self.fileMap(
                                from: URL(fileURLWithPath: paths[0]),
                                withData: withData
                            )
                            DispatchQueue.main.async { result(["file": file]) }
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
                    return
                }
                if let max = maxFiles, paths.count > max {
                    result(FlutterError(
                        code: "too_many_files",
                        message: "Selected \(paths.count) files but maxFiles is \(max)",
                        details: ["selected": paths.count, "maxFiles": max]
                    ))
                    return
                }
                DispatchQueue.global(qos: .userInitiated).async {
                    do {
                        let files = try paths.map {
                            try Self.fileMap(from: URL(fileURLWithPath: $0), withData: withData)
                        }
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
                return
            }
        }

        let panel = NSOpenPanel()
        panel.canChooseFiles = !directory
        panel.canChooseDirectories = directory
        panel.allowsMultipleSelection = multiple && !directory
        panel.canCreateDirectories = false
        if let title = args?["dialogTitle"] as? String {
            panel.message = title
        }
        let types = UTTypeResolver.contentTypes(from: args)
        if !types.isEmpty, !directory {
            panel.allowedContentTypes = types
        }

        panel.begin { response in
            guard response == .OK else {
                result(nil)
                return
            }

            if directory {
                guard let url = panel.url else {
                    result(nil)
                    return
                }
                result([
                    "path": url.path,
                    "name": url.lastPathComponent,
                    "identifier": url.absoluteString,
                ])
                return
            }

            let urls = panel.urls
            if urls.isEmpty {
                result(nil)
                return
            }

            if multiple, let max = maxFiles, urls.count > max {
                result(FlutterError(
                    code: "too_many_files",
                    message: "Selected \(urls.count) files but maxFiles is \(max)",
                    details: ["selected": urls.count, "maxFiles": max]
                ))
                return
            }

            DispatchQueue.global(qos: .userInitiated).async {
                do {
                    if multiple {
                        let files = try urls.map { try Self.fileMap(from: $0, withData: withData) }
                        DispatchQueue.main.async { result(["files": files]) }
                    } else {
                        let file = try Self.fileMap(from: urls[0], withData: withData)
                        DispatchQueue.main.async { result(["file": file]) }
                    }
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
        }
    }

    func saveFile(call: FlutterMethodCall, result: @escaping FlutterResult) {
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

        let writeDest: (URL) -> Void = { url in
            do {
                if let flutterData = flutterData {
                    try flutterData.data.write(to: url, options: .atomic)
                } else if let sourcePath = sourcePath {
                    let source = URL(fileURLWithPath: sourcePath)
                    let access = source.startAccessingSecurityScopedResource()
                    defer {
                        if access {
                            source.stopAccessingSecurityScopedResource()
                        }
                    }
                    guard FileManager.default.fileExists(atPath: source.path) else {
                        result(FlutterError(
                            code: "not_found",
                            message: "File not found: \(sourcePath)",
                            details: nil
                        ))
                        return
                    }
                    if Self.isSameFile(source, url) {
                        result([
                            "path": url.path,
                            "name": url.lastPathComponent,
                        ])
                        return
                    }
                    let replacementDir = try FileManager.default.url(
                        for: .itemReplacementDirectory,
                        in: .userDomainMask,
                        appropriateFor: url,
                        create: true
                    )
                    defer {
                        try? FileManager.default.removeItem(at: replacementDir)
                    }
                    let tempURL = replacementDir.appendingPathComponent(url.lastPathComponent)
                    try FileManager.default.copyItem(at: source, to: tempURL)
                    _ = try FileManager.default.replaceItemAt(url, withItemAt: tempURL)
                }
                result([
                    "path": url.path,
                    "name": url.lastPathComponent,
                ])
            } catch {
                result(FlutterError(code: "io_error", message: error.localizedDescription, details: nil))
            }
        }

        if let hook = Self.env(Self.testSaveFileEnv) {
            if Self.testHookIsCancel(hook) {
                result(nil)
                return
            }
            writeDest(URL(fileURLWithPath: hook))
            return
        }

        let panel = NSSavePanel()
        panel.canCreateDirectories = true
        panel.nameFieldStringValue = trimmedName
        if let title = args?["dialogTitle"] as? String {
            panel.message = title
        }
        let types = UTTypeResolver.typesForExtensions(args?["allowedExtensions"] as? [String])
        if !types.isEmpty {
            panel.allowedContentTypes = types
        }

        panel.begin { response in
            guard response == .OK, let url = panel.url else {
                result(nil)
                return
            }
            writeDest(url)
        }
    }

    private static func isSameFile(_ a: URL, _ b: URL) -> Bool {
        if a.resolvingSymlinksInPath().standardizedFileURL ==
            b.resolvingSymlinksInPath().standardizedFileURL
        {
            return true
        }
        if let idA = try? a.resourceValues(forKeys: [.fileResourceIdentifierKey]).fileResourceIdentifier,
           let idB = try? b.resourceValues(forKeys: [.fileResourceIdentifierKey]).fileResourceIdentifier
        {
            return idA.isEqual(idB)
        }
        return false
    }

    private static func fileMap(from url: URL, withData: Bool) throws -> [String: Any?] {
        let access = url.startAccessingSecurityScopedResource()
        defer {
            if access {
                url.stopAccessingSecurityScopedResource()
            }
        }

        let values = try url.resourceValues(forKeys: [.fileSizeKey, .nameKey])
        let name = values.name ?? url.lastPathComponent
        var size = values.fileSize ?? 0
        var bytes: FlutterStandardTypedData?

        if withData {
            let data = try Data(contentsOf: url)
            bytes = FlutterStandardTypedData(bytes: data)
            size = data.count
        } else if size == 0 {
            let attrs = try FileManager.default.attributesOfItem(atPath: url.path)
            size = (attrs[.size] as? NSNumber)?.intValue ?? 0
        }

        return [
            "name": name,
            "size": size,
            "path": url.path,
            "bytes": bytes,
            "identifier": url.absoluteString,
        ]
    }
}
