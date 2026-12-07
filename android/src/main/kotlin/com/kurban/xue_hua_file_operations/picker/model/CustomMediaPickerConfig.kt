package com.kurban.xue_hua_file_operations.picker.model

import android.content.Context

/**
 * Full runtime configuration for launching the Android custom media picker.
 * 启动 Android 自定义媒体选择器的完整运行时配置。
 */
data class CustomMediaPickerConfig(
    val mediaType: String,
    val multiple: Boolean,
    val maxFiles: Int?,
    val withData: Boolean,
    val showCameraTile: Boolean,
    val allowOpenInOtherApp: Boolean,
    val crossAxisCount: Int,
    val initialExpanded: Boolean,
    val enablePreview: Boolean,
    val theme: CustomMediaPickerTheme,
    val strings: CustomMediaPickerStrings,
) {
    companion object {
        fun fromArgs(
            context: Context,
            mediaType: String,
            multiple: Boolean,
            maxFiles: Int?,
            withData: Boolean,
            optionsMap: Map<*, *>?,
        ): CustomMediaPickerConfig {
            val themeMap = optionsMap?.get("theme") as? Map<*, *>
            val stringsMap = optionsMap?.get("strings") as? Map<*, *>
            val rawCols = (optionsMap?.get("crossAxisCount") as? Number)?.toInt() ?: 3
            return CustomMediaPickerConfig(
                mediaType = mediaType,
                multiple = multiple,
                maxFiles = maxFiles,
                withData = withData,
                showCameraTile = (optionsMap?.get("showCameraTile") as? Boolean) ?: true,
                allowOpenInOtherApp = (optionsMap?.get("allowOpenInOtherApp") as? Boolean) ?: true,
                crossAxisCount = rawCols.coerceIn(2, 6),
                initialExpanded = (optionsMap?.get("initialExpanded") as? Boolean) ?: false,
                enablePreview = (optionsMap?.get("enablePreview") as? Boolean) ?: true,
                theme = CustomMediaPickerTheme.fromMap(context, themeMap),
                strings = CustomMediaPickerStrings.fromMap(stringsMap),
            )
        }
    }
}
