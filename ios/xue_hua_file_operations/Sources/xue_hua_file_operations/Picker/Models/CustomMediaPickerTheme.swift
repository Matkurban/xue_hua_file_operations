import UIKit

/// Resolved visual theme for the iOS custom media picker.
internal struct CustomMediaPickerTheme {
    let isDark: Bool
    let backgroundColor: UIColor
    let surfaceColor: UIColor
    let primaryColor: UIColor
    let onPrimaryColor: UIColor
    let textColor: UIColor
    let secondaryTextColor: UIColor
    let iconColor: UIColor
    let unselectedBadgeBorderColor: UIColor
    let unselectedBadgeFillColor: UIColor
    let scrimColor: UIColor
    let handleColor: UIColor
    let dateBubbleBackgroundColor: UIColor
    let dateBubbleTextColor: UIColor
    let sheetCornerRadius: CGFloat
    let gridSpacing: CGFloat

    static func from(dict: [String: Any]?) -> CustomMediaPickerTheme {
        let systemDark = UITraitCollection.current.userInterfaceStyle == .dark
        let isDark: Bool
        switch dict?["brightness"] as? String {
        case "dark": isDark = true
        case "light": isDark = false
        default: isDark = systemDark
        }

        func color(_ key: String, light: UInt32, dark: UInt32) -> UIColor {
            if let num = dict?[key] as? NSNumber {
                return UIColor(argb32: num.uint32Value)
            }
            return UIColor(argb32: isDark ? dark : light)
        }

        func cgFloat(_ key: String, defaultVal: CGFloat) -> CGFloat {
            if let num = dict?[key] as? NSNumber {
                let raw = num.doubleValue
                if raw.isFinite && raw >= 0 {
                    return CGFloat(raw)
                }
            }
            return defaultVal
        }

        return CustomMediaPickerTheme(
            isDark: isDark,
            backgroundColor: color("backgroundColor", light: 0xFFFF_FFFF, dark: 0xFF1C_1C1E),
            surfaceColor: color("surfaceColor", light: 0xF2F3_F4F6, dark: 0xF22C_2C2E),
            primaryColor: color("primaryColor", light: 0xFF2A_ABEE, dark: 0xFF2A_ABEE),
            onPrimaryColor: color("onPrimaryColor", light: 0xFFFF_FFFF, dark: 0xFFFF_FFFF),
            textColor: color("textColor", light: 0xFF11_1111, dark: 0xFFF5_F5F7),
            secondaryTextColor: color("secondaryTextColor", light: 0xFF7A_8089, dark: 0xFF98_989F),
            iconColor: color("iconColor", light: 0xFF1A_1A1A, dark: 0xFFF5_F5F7),
            unselectedBadgeBorderColor: color("unselectedBadgeBorderColor", light: 0xFFFF_FFFF, dark: 0xFFFF_FFFF),
            unselectedBadgeFillColor: color("unselectedBadgeFillColor", light: 0x4000_0000, dark: 0x4000_0000),
            scrimColor: color("scrimColor", light: 0x6600_0000, dark: 0x8000_0000),
            handleColor: color("handleColor", light: 0x408E_8E93, dark: 0x55AE_AEB2),
            dateBubbleBackgroundColor: color("dateBubbleBackgroundColor", light: 0xF2FF_FFFF, dark: 0xF22C_2C2E),
            dateBubbleTextColor: color("dateBubbleTextColor", light: 0xFF11_1111, dark: 0xFFF5_F5F7),
            sheetCornerRadius: cgFloat("sheetCornerRadius", defaultVal: 20),
            gridSpacing: cgFloat("gridSpacing", defaultVal: 2)
        )
    }
}
