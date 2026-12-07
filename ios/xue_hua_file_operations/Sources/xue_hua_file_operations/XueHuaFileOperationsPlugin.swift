import Flutter
import UIKit

public class XueHuaFileOperationsPlugin: NSObject, FlutterPlugin {
    private let cameraCapture = CameraCapture()
    private lazy var fileOpenHandler = FileOpenHandler { [weak self] in
        self?.rootViewController()
    }
    private lazy var documentPickerHandler = DocumentPickerHandler(
        rootViewControllerProvider: { [weak self] in self?.rootViewController() },
        fileOpenHandler: fileOpenHandler,
        cameraCapture: cameraCapture
    )

    public static func register(with registrar: FlutterPluginRegistrar) {
        let channel = FlutterMethodChannel(
            name: "xue_hua_file_operations",
            binaryMessenger: registrar.messenger()
        )
        let instance = XueHuaFileOperationsPlugin()
        registrar.addMethodCallDelegate(instance, channel: channel)
    }

    public func handle(_ call: FlutterMethodCall, result: @escaping FlutterResult) {
        switch call.method {
        case "pickFile":
            documentPickerHandler.pick(call: call, result: result, multiple: false, directory: false)
        case "pickFiles":
            documentPickerHandler.pick(call: call, result: result, multiple: true, directory: false)
        case "pickDirectory":
            documentPickerHandler.pick(call: call, result: result, multiple: false, directory: true)
        case "saveFile":
            documentPickerHandler.saveFile(call: call, result: result)
        case "saveToGallery":
            GallerySaver.save(call: call, result: result)
        case "galleryPermissionStatus":
            GallerySaver.permissionStatus(call: call, result: result)
        case "requestGalleryPermission":
            GallerySaver.requestPermission(call: call, result: result)
        case "openFile":
            fileOpenHandler.openFile(call: call, result: result)
        case "openAppSettings":
            fileOpenHandler.openAppSettings(result: result)
        case "capturePhoto":
            capture(call: call, result: result, isVideo: false)
        case "captureVideo":
            capture(call: call, result: result, isVideo: true)
        case "retrieveLostCapture":
            result(nil)
        default:
            result(FlutterMethodNotImplemented)
        }
    }

    private func capture(call: FlutterMethodCall, result: @escaping FlutterResult, isVideo: Bool) {
        guard !documentPickerHandler.isBusy, !cameraCapture.isBusy else {
            result(FlutterError(
                code: "invalid_args",
                message: "Another file operation is in progress",
                details: nil
            ))
            return
        }
        guard let presenter = rootViewController() else {
            result(FlutterError(code: "unknown", message: "No view controller", details: nil))
            return
        }
        cameraCapture.capture(call: call, result: result, isVideo: isVideo, presenter: presenter)
    }

    private func rootViewController() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        for scene in scenes {
            if let root = scene.windows.first(where: { $0.isKeyWindow })?.rootViewController {
                return topViewController(from: root)
            }
        }
        for scene in scenes {
            if let root = scene.windows.first(where: { $0.rootViewController != nil })?.rootViewController {
                return topViewController(from: root)
            }
        }
        return nil
    }

    private func topViewController(from root: UIViewController) -> UIViewController {
        if let presented = root.presentedViewController, !presented.isBeingDismissed {
            return topViewController(from: presented)
        }
        if let nav = root as? UINavigationController, let visible = nav.visibleViewController {
            return topViewController(from: visible)
        }
        if let tab = root as? UITabBarController, let selected = tab.selectedViewController {
            return topViewController(from: selected)
        }
        return root
    }
}
