import Cocoa
import FlutterMacOS

/// Handles `openFile` and `openAppSettings` on macOS.
internal final class FileOpenHandler {
    private static let testOpenFileEnv = "XUE_HUA_TEST_OPEN_FILE"

    func openFile(call: FlutterMethodCall, result: @escaping FlutterResult) {
        let args = call.arguments as? [String: Any]
        let path = args?["path"] as? String
        let identifier = args?["identifier"] as? String

        let url: URL?
        if let path = path, !path.isEmpty {
            if path.hasPrefix("file://"), let fileURL = URL(string: path) {
                url = fileURL
            } else {
                url = URL(fileURLWithPath: path)
            }
        } else if let identifier = identifier, !identifier.isEmpty {
            if identifier.hasPrefix("/") {
                url = URL(fileURLWithPath: identifier)
            } else if let parsed = URL(string: identifier), let scheme = parsed.scheme, !scheme.isEmpty {
                url = parsed
            } else {
                url = URL(fileURLWithPath: identifier)
            }
        } else {
            result(FlutterError(
                code: "invalid_args",
                message: "Either path or identifier must be provided",
                details: nil
            ))
            return
        }

        guard let targetURL = url else {
            result(FlutterError(code: "not_found", message: "Invalid file URL", details: nil))
            return
        }

        if targetURL.isFileURL {
            guard FileManager.default.fileExists(atPath: targetURL.path) else {
                result(FlutterError(code: "not_found", message: "File not found", details: nil))
                return
            }
        }

        if ProcessInfo.processInfo.environment[Self.testOpenFileEnv] == "skip" {
            result(true)
            return
        }

        let ok = NSWorkspace.shared.open(targetURL)
        if ok {
            result(true)
        } else {
            result(FlutterError(code: "io_error", message: "Unable to open file", details: nil))
        }
    }

    func openAppSettings(result: @escaping FlutterResult) {
        let apply = {
            let candidates = [
                "x-apple.systempreferences:com.apple.preference.security?Privacy_Photos",
                "x-apple.systempreferences:com.apple.settings.PrivacySecurity.extension?Privacy_Photos",
                "x-apple.systempreferences:",
            ]
            for spec in candidates {
                if let url = URL(string: spec), NSWorkspace.shared.open(url) {
                    result(true)
                    return
                }
            }
            result(FlutterError(
                code: "unsupported",
                message: "Unable to open System Settings",
                details: nil
            ))
        }
        if Thread.isMainThread {
            apply()
        } else {
            DispatchQueue.main.async(execute: apply)
        }
    }
}
