import Foundation

/// Resolved localized strings for the iOS custom media picker.
internal struct CustomMediaPickerStrings {
    let galleryTitle: String
    let allMedia: String
    let allVideos: String
    let openInOtherApp: String
    let done: String
    let cancel: String
    let maxSelectionReached: String
    let limitedAccessHint: String
    let managePermission: String
    let permissionDeniedMessage: String
    let openSettings: String
    let emptyAlbum: String
    let cameraLabel: String

    static func from(dict: [String: Any]?) -> CustomMediaPickerStrings {
        let isZh = (Locale.preferredLanguages.first ?? "").lowercased().hasPrefix("zh")

        func str(_ key: String, zh: String, en: String) -> String {
            if let value = dict?[key] as? String, !value.isEmpty {
                return value
            }
            return isZh ? zh : en
        }

        return CustomMediaPickerStrings(
            galleryTitle: str("galleryTitle", zh: "相册", en: "Gallery"),
            allMedia: str("allMedia", zh: "所有媒体", en: "All Media"),
            allVideos: str("allVideos", zh: "所有视频", en: "All Videos"),
            openInOtherApp: str("openInOtherApp", zh: "使用其它应用打开…", en: "Open in other app…"),
            done: str("done", zh: "完成", en: "Done"),
            cancel: str("cancel", zh: "取消", en: "Cancel"),
            maxSelectionReached: str(
                "maxSelectionReached",
                zh: "最多只能选择 {max} 个文件",
                en: "You can select up to {max} items"
            ),
            limitedAccessHint: str(
                "limitedAccessHint",
                zh: "已授权访问部分照片和视频",
                en: "Limited access to selected photos and videos"
            ),
            managePermission: str("managePermission", zh: "管理", en: "Manage"),
            permissionDeniedMessage: str(
                "permissionDeniedMessage",
                zh: "需要相册访问权限以浏览图片和视频",
                en: "Photo library permission is required to browse media"
            ),
            openSettings: str("openSettings", zh: "前往设置", en: "Open Settings"),
            emptyAlbum: str("emptyAlbum", zh: "暂无媒体文件", en: "No media found"),
            cameraLabel: str("cameraLabel", zh: "拍摄", en: "Camera")
        )
    }
}
