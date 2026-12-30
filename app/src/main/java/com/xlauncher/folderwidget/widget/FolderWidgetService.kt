package com.xlauncher.folderwidget.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.xlauncher.folderwidget.R
import com.xlauncher.folderwidget.data.AppRepository
import com.xlauncher.folderwidget.data.WidgetConfigStore
import com.xlauncher.folderwidget.model.AppEntry
import com.xlauncher.folderwidget.model.OverflowMode
import com.xlauncher.folderwidget.model.WidgetConfig
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class FolderWidgetService : RemoteViewsService() {

    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        return FolderRowFactory(applicationContext, appWidgetId)
    }

    private sealed class SlotItem {
        data class App(val entry: AppEntry) : SlotItem()
        data class More(val startIndex: Int) : SlotItem()
    }

    private class FolderRowFactory(
        private val context: Context,
        private val appWidgetId: Int
    ) : RemoteViewsFactory {

        private var config: WidgetConfig = WidgetConfig(appWidgetId)
        private var rows: List<List<SlotItem>> = emptyList()
        private var columnsCount: Int = 1
        private var effectiveIconSizeDp: Int = 52

        override fun onCreate() {
            reloadData()
        }

        override fun onDataSetChanged() {
            reloadData()
        }

        private fun reloadData() {
            config = WidgetConfigStore(context).load(appWidgetId)
            val manager = AppWidgetManager.getInstance(context)
            val options = manager.getAppWidgetOptions(appWidgetId)
            val (widthDp, heightDp) = FolderWidgetRenderer.resolveWidgetSizeDp(options)

            val availableWidthDp = max(24, widthDp - config.paddingDp * 2)
            val availableHeightDp = max(24, heightDp - config.paddingDp * 2)

            val stepWidth = config.iconSizeDp + config.horizontalSpacingDp
            val columns = if (stepWidth <= 0) {
                1
            } else {
                max(
                    1,
                    floor((availableWidthDp + config.horizontalSpacingDp).toDouble() / stepWidth).toInt()
                )
            }
            columnsCount = columns
            effectiveIconSizeDp = if (columns == 1) {
                // 单列模式交由 ImageView 真实宽度自适应撑满，此处仅用于行数估算
                min(config.iconSizeDp, availableWidthDp)
            } else {
                val perColMax = max(24, (availableWidthDp - (columns - 1) * config.horizontalSpacingDp) / columns)
                min(config.iconSizeDp, perColMax)
            }

            if (config.apps.isEmpty()) {
                rows = emptyList()
                return
            }

            val slots: List<SlotItem> = if (config.overflowMode == OverflowMode.FOLDER) {
                val stepHeight = effectiveIconSizeDp + config.verticalSpacingDp
                val maxRows = if (stepHeight <= 0) {
                    1
                } else {
                    max(
                        1,
                        floor((availableHeightDp + config.verticalSpacingDp).toDouble() / stepHeight).toInt()
                    )
                }
                val capacity = max(1, columns * maxRows)
                if (config.apps.size > capacity) {
                    val visibleCount = (capacity - 1).coerceAtLeast(0)
                    buildList {
                        config.apps.take(visibleCount).forEach { add(SlotItem.App(it)) }
                        add(SlotItem.More(startIndex = visibleCount))
                    }
                } else {
                    config.apps.map { SlotItem.App(it) }
                }
            } else {
                config.apps.map { SlotItem.App(it) }
            }

            rows = slots.chunked(columns)
        }

        override fun onDestroy() {
            rows = emptyList()
        }

        override fun getCount(): Int = rows.size

        override fun getViewAt(position: Int): RemoteViews {
            val rowView = RemoteViews(context.packageName, R.layout.widget_folder_row)
            rowView.removeAllViews(R.id.widget_row)

            val rowItems = rows.getOrNull(position) ?: return rowView
            val density = context.resources.displayMetrics.density
            val targetMaxPx = (config.iconSizeDp * density).roundToInt().coerceIn(48, 320)
            val iconSizePx = if (columnsCount == 1) {
                targetMaxPx
            } else {
                (effectiveIconSizeDp * density).roundToInt().coerceIn(48, 256)
            }

            if (position > 0) {
                val topPadPx = (config.verticalSpacingDp * density).roundToInt()
                rowView.setViewPadding(R.id.widget_row, 0, topPadPx, 0, 0)
            } else {
                rowView.setViewPadding(R.id.widget_row, 0, 0, 0, 0)
            }

            rowItems.forEachIndexed { colIndex, slot ->
                val iconView = if (columnsCount == 1) {
                    RemoteViews(context.packageName, R.layout.widget_folder_icon_single).apply {
                        setInt(R.id.widget_icon_image, "setMaxWidth", targetMaxPx)
                        setInt(R.id.widget_icon_image, "setMaxHeight", targetMaxPx)
                    }
                } else {
                    RemoteViews(context.packageName, R.layout.widget_folder_icon).apply {
                        setViewLayoutWidth(
                            R.id.widget_icon_image,
                            effectiveIconSizeDp.toFloat(),
                            TypedValue.COMPLEX_UNIT_DIP
                        )
                        setViewLayoutHeight(
                            R.id.widget_icon_image,
                            effectiveIconSizeDp.toFloat(),
                            TypedValue.COMPLEX_UNIT_DIP
                        )
                        if (colIndex > 0) {
                            setViewLayoutMargin(
                                R.id.widget_icon_image,
                                RemoteViews.MARGIN_START,
                                config.horizontalSpacingDp.toFloat(),
                                TypedValue.COMPLEX_UNIT_DIP
                            )
                        }
                    }
                }

                when (slot) {
                    is SlotItem.App -> {
                        val bitmap = AppRepository.loadAppIconBitmap(context, slot.entry, iconSizePx)
                        if (bitmap != null) {
                            iconView.setImageViewBitmap(R.id.widget_icon_image, bitmap)
                        } else {
                            iconView.setImageViewResource(R.id.widget_icon_image, R.mipmap.ic_launcher)
                        }

                        val fillInIntent = Intent().apply {
                            putExtra(LaunchProxyActivity.EXTRA_PACKAGE_NAME, slot.entry.packageName)
                            putExtra(LaunchProxyActivity.EXTRA_CLASS_NAME, slot.entry.className)
                        }
                        iconView.setOnClickFillInIntent(R.id.widget_icon_image, fillInIntent)
                    }

                    is SlotItem.More -> {
                        iconView.setImageViewBitmap(
                            R.id.widget_icon_image,
                            FolderWidgetRenderer.createMoreIconBitmap(iconSizePx)
                        )
                        val fillInIntent = Intent().apply {
                            putExtra(LaunchProxyActivity.EXTRA_ACTION, LaunchProxyActivity.ACTION_OPEN_FOLDER)
                            putExtra(LaunchProxyActivity.EXTRA_WIDGET_ID, appWidgetId)
                            putExtra(LaunchProxyActivity.EXTRA_START_INDEX, slot.startIndex)
                        }
                        iconView.setOnClickFillInIntent(R.id.widget_icon_image, fillInIntent)
                    }
                }

                rowView.addView(R.id.widget_row, iconView)
            }

            return rowView
        }

        override fun getLoadingView(): RemoteViews? = null

        override fun getViewTypeCount(): Int = 1

        override fun getItemId(position: Int): Long = position.toLong()

        override fun hasStableIds(): Boolean = false
    }
}
