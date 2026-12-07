import Foundation

/// Complete runtime configuration for launching the iOS custom media picker.
internal struct CustomMediaPickerConfig {
    let mediaType: String
    let multiple: Bool
    let maxFiles: Int?
    let withData: Bool
    let showCameraTile: Bool
    let allowOpenInOtherApp: Bool
    let crossAxisCount: Int
    let initialExpanded: Bool
    let enablePreview: Bool
    let theme: CustomMediaPickerTheme
    let strings: CustomMediaPickerStrings

    static func from(
        mediaType: String,
        multiple: Bool,
        maxFiles: Int?,
        withData: Bool,
        optionsDict: [String: Any]?
    ) -> CustomMediaPickerConfig {
        let themeDict = optionsDict?["theme"] as? [String: Any]
        let stringsDict = optionsDict?["strings"] as? [String: Any]
        let rawCols = (optionsDict?["crossAxisCount"] as? NSNumber)?.intValue ?? 3
        return CustomMediaPickerConfig(
            mediaType: mediaType,
            multiple: multiple,
            maxFiles: maxFiles,
            withData: withData,
            showCameraTile: (optionsDict?["showCameraTile"] as? Bool) ?? true,
            allowOpenInOtherApp: (optionsDict?["allowOpenInOtherApp"] as? Bool) ?? true,
            crossAxisCount: min(max(rawCols, 2), 6),
            initialExpanded: (optionsDict?["initialExpanded"] as? Bool) ?? false,
            enablePreview: (optionsDict?["enablePreview"] as? Bool) ?? true,
            theme: CustomMediaPickerTheme.from(dict: themeDict),
            strings: CustomMediaPickerStrings.from(dict: stringsDict)
        )
    }
}
