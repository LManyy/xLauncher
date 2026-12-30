package com.xlauncher.folderwidget.model

import android.graphics.Color

enum class OverflowMode(val value: String) {
    FOLDER("folder"),
    SCROLL("scroll");

    companion object {
        fun fromValue(raw: String?): OverflowMode {
            return entries.firstOrNull { it.value == raw } ?: FOLDER
        }
    }
}

data class AppEntry(
    val packageName: String,
    val className: String
) {
    val key: String get() = "$packageName/$className"
}

data class WidgetConfig(
    val appWidgetId: Int,
    val title: String = "文件夹",
    val apps: List<AppEntry> = emptyList(),
    val iconSizeDp: Int = 52,
    val horizontalSpacingDp: Int = 6,
    val verticalSpacingDp: Int = 6,
    val paddingDp: Int = 0,
    val backgroundColor: Int = Color.BLACK,
    val backgroundAlphaPercent: Int = 35,
    val cornerRadiusDp: Int = 20,
    val overflowMode: OverflowMode = OverflowMode.FOLDER
)
