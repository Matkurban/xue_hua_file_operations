package com.kurban.xue_hua_file_operations.picker.model

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

/**
 * Resolved visual theme for the Android custom media picker.
 * Android 自定义媒体选择器的已解析视觉主题。
 */
data class CustomMediaPickerTheme(
    val isDark: Boolean,
    val backgroundColor: Int,
    val surfaceColor: Int,
    val primaryColor: Int,
    val onPrimaryColor: Int,
    val textColor: Int,
    val secondaryTextColor: Int,
    val iconColor: Int,
    val unselectedBadgeBorderColor: Int,
    val unselectedBadgeFillColor: Int,
    val scrimColor: Int,
    val handleColor: Int,
    val dateBubbleBackgroundColor: Int,
    val dateBubbleTextColor: Int,
    val sheetCornerRadiusDp: Float,
    val gridSpacingDp: Float,
) {
    companion object {
        fun fromMap(context: Context, map: Map<*, *>?): CustomMediaPickerTheme {
            val systemDark = (context.resources.configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val isDark = when (map?.get("brightness") as? String) {
                "dark" -> true
                "light" -> false
                else -> systemDark
            }

            fun color(key: String, lightDefault: Int, darkDefault: Int): Int {
                val raw = map?.get(key)
                if (raw is Number) return raw.toInt()
                return if (isDark) darkDefault else lightDefault
            }

            fun dp(key: String, defaultVal: Float): Float {
                val raw = map?.get(key)
                if (raw is Number) {
                    val value = raw.toFloat()
                    if (value.isFinite() && value >= 0f) return value
                }
                return defaultVal
            }

            return CustomMediaPickerTheme(
                isDark = isDark,
                backgroundColor = color("backgroundColor", 0xFFFFFFFF.toInt(), 0xFF1C1C1E.toInt()),
                surfaceColor = color("surfaceColor", 0xF2F3F4F6.toInt(), 0xF22C2C2E.toInt()),
                primaryColor = color("primaryColor", 0xFF2AABEE.toInt(), 0xFF2AABEE.toInt()),
                onPrimaryColor = color("onPrimaryColor", Color.WHITE, Color.WHITE),
                textColor = color("textColor", 0xFF111111.toInt(), 0xFFF5F5F7.toInt()),
                secondaryTextColor = color(
                    "secondaryTextColor",
                    0xFF7A8089.toInt(),
                    0xFF98989F.toInt(),
                ),
                iconColor = color("iconColor", 0xFF1A1A1A.toInt(), 0xFFF5F5F7.toInt()),
                unselectedBadgeBorderColor = color(
                    "unselectedBadgeBorderColor",
                    Color.WHITE,
                    Color.WHITE,
                ),
                unselectedBadgeFillColor = color(
                    "unselectedBadgeFillColor",
                    0x40000000,
                    0x40000000,
                ),
                scrimColor = color("scrimColor", 0x66000000, 0x80000000.toInt()),
                handleColor = color("handleColor", 0x408E8E93, 0x55AEAEB2),
                dateBubbleBackgroundColor = color(
                    "dateBubbleBackgroundColor",
                    0xF2FFFFFF.toInt(),
                    0xF22C2C2E.toInt(),
                ),
                dateBubbleTextColor = color(
                    "dateBubbleTextColor",
                    0xFF111111.toInt(),
                    0xFFF5F5F7.toInt(),
                ),
                sheetCornerRadiusDp = dp("sheetCornerRadius", 20f),
                gridSpacingDp = dp("gridSpacing", 2f),
            )
        }
    }
}
