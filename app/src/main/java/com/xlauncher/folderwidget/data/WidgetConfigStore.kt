package com.xlauncher.folderwidget.data

import android.content.Context
import android.graphics.Color
import com.xlauncher.folderwidget.model.AppEntry
import com.xlauncher.folderwidget.model.OverflowMode
import com.xlauncher.folderwidget.model.WidgetConfig
import org.json.JSONArray
import org.json.JSONObject

class WidgetConfigStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun load(appWidgetId: Int): WidgetConfig {
        val raw = prefs.getString(keyFor(appWidgetId), null)
            ?: return loadDefault(appWidgetId)
        return parseConfig(appWidgetId, raw, includeApps = true)
    }

    fun save(config: WidgetConfig) {
        val appsArray = JSONArray()
        config.apps.forEach { app ->
            appsArray.put(
                JSONObject().apply {
                    put("pkg", app.packageName)
                    put("cls", app.className)
                }
            )
        }
        val styleJson = buildStyleJson(config)
        val fullJson = JSONObject(styleJson.toString()).apply {
            put("title", config.title)
            put("apps", appsArray)
        }
        prefs.edit()
            .putString(keyFor(config.appWidgetId), fullJson.toString())
            .putString(KEY_DEFAULT_STYLE, styleJson.toString())
            .apply()
    }

    fun delete(appWidgetId: Int) {
        prefs.edit().remove(keyFor(appWidgetId)).apply()
    }

    private fun loadDefault(appWidgetId: Int): WidgetConfig {
        val raw = prefs.getString(KEY_DEFAULT_STYLE, null)
            ?: return WidgetConfig(appWidgetId = appWidgetId)
        return parseConfig(appWidgetId, raw, includeApps = false)
    }

    private fun buildStyleJson(config: WidgetConfig): JSONObject {
        return JSONObject().apply {
            put("iconSizeDp", config.iconSizeDp)
            put("horizontalSpacingDp", config.horizontalSpacingDp)
            put("verticalSpacingDp", config.verticalSpacingDp)
            put("paddingDp", config.paddingDp)
            put("backgroundColor", config.backgroundColor)
            put("backgroundAlphaPercent", config.backgroundAlphaPercent)
            put("cornerRadiusDp", config.cornerRadiusDp)
            put("overflowMode", config.overflowMode.value)
        }
    }

    private fun parseConfig(appWidgetId: Int, raw: String, includeApps: Boolean): WidgetConfig {
        return runCatching {
            val obj = JSONObject(raw)
            val apps = if (includeApps) {
                val appsArray = obj.optJSONArray("apps") ?: JSONArray()
                buildList {
                    for (i in 0 until appsArray.length()) {
                        val item = appsArray.optJSONObject(i) ?: continue
                        val pkg = item.optString("pkg", "")
                        val cls = item.optString("cls", "")
                        if (pkg.isNotEmpty() && cls.isNotEmpty()) {
                            add(AppEntry(pkg, cls))
                        }
                    }
                }
            } else {
                emptyList()
            }
            WidgetConfig(
                appWidgetId = appWidgetId,
                title = obj.optString("title", "文件夹"),
                apps = apps,
                iconSizeDp = obj.optInt("iconSizeDp", 52).coerceIn(28, 84),
                horizontalSpacingDp = obj.optInt("horizontalSpacingDp", 6).coerceIn(0, 32),
                verticalSpacingDp = obj.optInt("verticalSpacingDp", 6).coerceIn(0, 32),
                paddingDp = obj.optInt("paddingDp", 0).coerceIn(0, 24),
                backgroundColor = obj.optInt("backgroundColor", Color.BLACK),
                backgroundAlphaPercent = obj.optInt("backgroundAlphaPercent", 35).coerceIn(0, 100),
                cornerRadiusDp = obj.optInt("cornerRadiusDp", 20).coerceIn(0, 36),
                overflowMode = OverflowMode.fromValue(obj.optString("overflowMode", OverflowMode.FOLDER.value))
            )
        }.getOrElse {
            WidgetConfig(appWidgetId = appWidgetId)
        }
    }

    private fun keyFor(appWidgetId: Int): String = "widget_$appWidgetId"

    companion object {
        private const val PREFS_NAME = "xlauncher_folder_widgets"
        private const val KEY_DEFAULT_STYLE = "default_style"
    }
}
