import Flutter
import UIKit

/// Handles `openFile`, security-scoped bookmark resolution, and `openAppSettings` on iOS.
internal final class FileOpenHandler: NSObject, UIDocumentInteractionControllerDelegate {
    static let bookmarkPrefix = "xuehua-bookmark:"

    private let rootViewControllerProvider: () -> UIViewController?
    private var documentInteractionController: UIDocumentInteractionController?
    private var documentInteractionScopedAccess = false

    init(rootViewControllerProvider: @escaping () -> UIViewController?) {
        self.rootViewControllerProvider = rootViewControllerProvider
        super.init()
    }

    func openFile(call: FlutterMethodCall, result: @escaping FlutterResult) {
        let args = call.arguments as? [String: Any]
        let path = args?["path"] as? String
        let identifier = args?["identifier"] as? String

        let hasPath = path != nil && !(path!.isEmpty)
        let hasIdentifier = identifier != nil && !(identifier!.isEmpty)
        if !hasPath, !hasIdentifier {
            result(FlutterError(
                code: "invalid_args",
                message: "Either path or identifier must be provided",
                details: nil
            ))
            return
        }

        guard let resolved = resolveURL(path: path, identifier: identifier) else {
            result(FlutterError(
                code: "not_found",
                message: "Unable to resolve path or identifier",
                details: nil
            ))
            return
        }

        if resolved.url.isFileURL {
            presentDocumentInteraction(for: resolved.url, result: result)
            return
        }

        UIApplication.shared.open(resolved.url, options: [:]) { success in
            if success {
                result(true)
            } else {
                result(FlutterError(code: "io_error", message: "Unable to open file", details: nil))
            }
        }
    }

    func openAppSettings(result: @escaping FlutterResult) {
        guard let url = URL(string: UIApplication.openSettingsURLString) else {
            result(FlutterError(
                code: "unsupported",
                message: "Unable to open Settings",
                details: nil
            ))
            return
        }
        let apply = {
            UIApplication.shared.open(url, options: [:]) { success in
                if success {
                    result(true)
                } else {
                    result(FlutterError(
                        code: "unsupported",
                        message: "Unable to open Settings",
                        details: nil
                    ))
                }
            }
        }
        if Thread.isMainThread {
            apply()
        } else {
            DispatchQueue.main.async(execute: apply)
        }
    }

    func securityScopedBookmarkIdentifier(for url: URL) throws -> String {
        let access = url.startAccessingSecurityScopedResource()
        defer {
            if access {
                url.stopAccessingSecurityScopedResource()
            }
        }
        let bookmark = try url.bookmarkData(
            options: [],
            includingResourceValuesForKeys: nil,
            relativeTo: nil
        )
        return Self.bookmarkPrefix + bookmark.base64EncodedString()
    }

    private func releaseCurrentScopedAccess() {
        if documentInteractionScopedAccess {
            documentInteractionController?.url?.stopAccessingSecurityScopedResource()
            documentInteractionScopedAccess = false
        }
        documentInteractionController = nil
    }

    private func presentDocumentInteraction(for url: URL, result: @escaping FlutterResult) {
        guard let presenter = rootViewControllerProvider() else {
            result(FlutterError(code: "unknown", message: "No view controller", details: nil))
            return
        }

        // Release any previously active security-scoped resource before opening a new one.
        releaseCurrentScopedAccess()

        // Acquire security-scoped access BEFORE checking file existence so
        // bookmarked URLs outside the app container do not falsely fail.
        let access = url.startAccessingSecurityScopedResource()
        if !FileManager.default.fileExists(atPath: url.path) {
            if access {
                url.stopAccessingSecurityScopedResource()
            }
            result(FlutterError(code: "not_found", message: "File not found", details: nil))
            return
        }

        let controller = UIDocumentInteractionController(url: url)
        controller.delegate = self
        documentInteractionController = controller
        documentInteractionScopedAccess = access
        let presented = controller.presentPreview(animated: true)
            || controller.presentOpenInMenu(
                from: presenter.view.bounds,
                in: presenter.view,
                animated: true
            )
        if !presented {
            if access {
                url.stopAccessingSecurityScopedResource()
            }
            documentInteractionScopedAccess = false
            documentInteractionController = nil
            result(FlutterError(code: "io_error", message: "Unable to open file", details: nil))
        } else {
            result(true)
        }
    }

    private func resolveURL(path: String?, identifier: String?) -> ResolvedFileURL? {
        if let identifier = identifier, !identifier.isEmpty {
            if identifier.hasPrefix(Self.bookmarkPrefix) {
                let encoded = String(identifier.dropFirst(Self.bookmarkPrefix.count))
                if let data = Data(base64Encoded: encoded) {
                    var isStale = false
                    if let url = try? URL(
                        resolvingBookmarkData: data,
                        options: [],
                        relativeTo: nil,
                        bookmarkDataIsStale: &isStale
                    ) {
                        return ResolvedFileURL(url: url)
                    }
                }
            } else if identifier.hasPrefix("/") {
                return ResolvedFileURL(url: URL(fileURLWithPath: identifier))
            } else if let url = URL(string: identifier), let scheme = url.scheme, !scheme.isEmpty {
                return ResolvedFileURL(url: url)
            }
        }
        if let path = path, !path.isEmpty {
            if path.hasPrefix("file://"), let url = URL(string: path) {
                return ResolvedFileURL(url: url)
            }
            return ResolvedFileURL(url: URL(fileURLWithPath: path))
        }
        return nil
    }

    // MARK: - UIDocumentInteractionControllerDelegate

    func documentInteractionControllerDidEndPreview(_: UIDocumentInteractionController) {
        releaseCurrentScopedAccess()
    }

    func documentInteractionController(
        _: UIDocumentInteractionController,
        willBeginSendingToApplication _: String?
    ) {
        // Keep security-scoped access until dismissal.
    }

    func documentInteractionControllerDidDismissOpenInMenu(_: UIDocumentInteractionController) {
        releaseCurrentScopedAccess()
    }

    func documentInteractionControllerViewControllerForPreview(
        _: UIDocumentInteractionController
    ) -> UIViewController {
        rootViewControllerProvider() ?? UIViewController()
    }
}
