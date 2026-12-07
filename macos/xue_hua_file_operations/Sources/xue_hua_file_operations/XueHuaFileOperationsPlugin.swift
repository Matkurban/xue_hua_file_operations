import Cocoa
import FlutterMacOS

public class XueHuaFileOperationsPlugin: NSObject, FlutterPlugin {
    private let filePanelHandler = FilePanelHandler()
    private let fileOpenHandler = FileOpenHandler()
    private let cameraCapture = CameraCapture()

    public static func register(with registrar: FlutterPluginRegistrar) {
        let channel = FlutterMethodChannel(
            name: "xue_hua_file_operations",
            binaryMessenger: registrar.messenger
        )
        let instance = XueHuaFileOperationsPlugin()
        registrar.addMethodCallDelegate(instance, channel: channel)
    }

    public func handle(_ call: FlutterMethodCall, result: @escaping FlutterResult) {
        switch call.method {
        case "pickFile":
            filePanelHandler.pick(call: call, result: result, multiple: false, directory: false)
        case "pickFiles":
            filePanelHandler.pick(call: call, result: result, multiple: true, directory: false)
        case "pickDirectory":
            filePanelHandler.pick(call: call, result: result, multiple: false, directory: true)
        case "saveFile":
            filePanelHandler.saveFile(call: call, result: result)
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
            cameraCapture.capture(call: call, result: result, isVideo: false)
        case "captureVideo":
            cameraCapture.capture(call: call, result: result, isVideo: true)
        case "retrieveLostCapture":
            result(nil)
        default:
            result(FlutterMethodNotImplemented)
        }
    }
}
