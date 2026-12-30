package com.xlauncher.folderwidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.xlauncher.folderwidget.R
import com.xlauncher.folderwidget.data.AppRepository
import com.xlauncher.folderwidget.data.WidgetConfigStore
import com.xlauncher.folderwidget.model.AppEntry
import com.xlauncher.folderwidget.model.OverflowMode
import com.xlauncher.folderwidget.model.WidgetConfig
import com.xlauncher.folderwidget.ui.FolderPopupActivity
import com.xlauncher.folderwidget.ui.WidgetConfigActivity
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object FolderWidgetRenderer {

    private sealed class StaticSlot {
        data class App(val entry: AppEntry) : StaticSlot()
        data class More(val startIndex: Int) : StaticSlot()
    }

    fun resolveWidgetSizeDp(options: Bundle): Pair<Int, Int> {
        @Suppress("DEPRECATION")
        val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
        val first = sizes?.firstOrNull()
        val widthDp = if (first != null && first.width > 0f) {
            first.width.roundToInt()
        } else {
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 280)
        }.coerceAtLeast(40)

        val heightDp = if (first != null && first.height > 0f) {
            first.height.roundToInt()
        } else {
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 64)
        }.coerceAtLeast(40)

        return widthDp to heightDp
    }

    fun updateWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val config = WidgetConfigStore(context).load(appWidgetId)
        val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
        val (widthDp, heightDp) = resolveWidgetSizeDp(options)

        val views = buildRemoteViews(context, config, widthDp, heightDp)
        appWidgetManager.updateAppWidget(appWidgetId, views)
        if (config.overflowMode == OverflowMode.SCROLL && config.apps.isNotEmpty()) {
            appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widget_list_view)
        }
    }

    private fun buildRemoteViews(
        context: Context,
        config: WidgetConfig,
        widthDp: Int,
        heightDp: Int
    ): RemoteViews {
        val root = RemoteViews(context.packageName, R.layout.widget_folder_root)
        val density = context.resources.displayMetrics.density

        // 1. 背景透明度与圆角（限制最长边 <= 256px，避免大尺寸小部件超出 Binder 事务限制）
        if (config.backgroundAlphaPercent <= 0) {
            root.setViewVisibility(R.id.widget_background, View.GONE)
        } else {
            root.setViewVisibility(R.id.widget_background, View.VISIBLE)
            val rawW = (widthDp * density).coerceAtLeast(32f)
            val rawH = (heightDp * density).coerceAtLeast(32f)
            val scale = min(1f, 256f / max(rawW, rawH))
            val bgBitmap = createRoundedBackgroundBitmap(
                widthPx = (rawW * scale).roundToInt().coerceAtLeast(32),
                heightPx = (rawH * scale).roundToInt().coerceAtLeast(32),
                color = config.backgroundColor,
                alphaPercent = config.backgroundAlphaPercent,
                radiusPx = config.cornerRadiusDp * density * scale
            )
            root.setImageViewBitmap(R.id.widget_background, bgBitmap)
        }

        val padPx = (config.paddingDp * density).roundToInt()
        root.setViewPadding(R.id.widget_static_container, padPx, padPx, padPx, padPx)
        root.setViewPadding(R.id.widget_list_view, padPx, padPx, padPx, padPx)
        root.removeAllViews(R.id.widget_static_container)

        if (config.apps.isEmpty()) {
            root.setViewVisibility(R.id.widget_empty_hint, View.VISIBLE)
            root.setViewVisibility(R.id.widget_static_container, View.GONE)
            root.setViewVisibility(R.id.widget_list_view, View.GONE)
            val configIntent = Intent(context, WidgetConfigActivity::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, config.appWidgetId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                config.appWidgetId,
                configIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            root.setOnClickPendingIntent(R.id.widget_empty_hint, pendingIntent)
            return root
        }

        root.setViewVisibility(R.id.widget_empty_hint, View.GONE)

        if (config.overflowMode == OverflowMode.FOLDER) {
            // 折叠模式：静态 RemoteViews 直出，系统桌面持久缓存，解锁回主页零延迟瞬显
            root.setViewVisibility(R.id.widget_static_container, View.VISIBLE)
            root.setViewVisibility(R.id.widget_list_view, View.GONE)
            populateStaticFolder(context, root, config, widthDp, heightDp, density)
        } else {
            // 垂直滚动模式：RemoteViewsService 承载
            root.setViewVisibility(R.id.widget_static_container, View.GONE)
            root.setViewVisibility(R.id.widget_list_view, View.VISIBLE)

            val serviceIntent = Intent(context, FolderWidgetService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, config.appWidgetId)
                data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
            }
            root.setRemoteAdapter(R.id.widget_list_view, serviceIntent)

            val launchTemplateIntent = Intent(context, LaunchProxyActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val templatePendingIntent = PendingIntent.getActivity(
                context,
                config.appWidgetId,
                launchTemplateIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            root.setPendingIntentTemplate(R.id.widget_list_view, templatePendingIntent)
        }

        return root
    }

    private fun populateStaticFolder(
        context: Context,
        root: RemoteViews,
        config: WidgetConfig,
        widthDp: Int,
        heightDp: Int,
        density: Float
    ) {
        val availableWidthDp = max(24, widthDp - config.paddingDp * 2)
        val availableHeightDp = max(24, heightDp - config.paddingDp * 2)

        val stepWidth = config.iconSizeDp + config.horizontalSpacingDp
        val columns = if (stepWidth <= 0) {
            1
        } else {
            max(1, floor((availableWidthDp + config.horizontalSpacingDp).toDouble() / stepWidth).toInt())
        }

        val effectiveIconSizeDp = if (columns == 1) {
            min(config.iconSizeDp, availableWidthDp)
        } else {
            val perColMax = max(24, (availableWidthDp - (columns - 1) * config.horizontalSpacingDp) / columns)
            min(config.iconSizeDp, perColMax)
        }

        val stepHeight = effectiveIconSizeDp + config.verticalSpacingDp
        val maxRows = if (stepHeight <= 0) {
            1
        } else {
            max(1, floor((availableHeightDp + config.verticalSpacingDp).toDouble() / stepHeight).toInt())
        }

        val capacity = max(1, columns * maxRows)
        val slots: List<StaticSlot> = if (config.apps.size > capacity) {
            val visibleCount = (capacity - 1).coerceAtLeast(0)
            buildList {
                config.apps.take(visibleCount).forEach { add(StaticSlot.App(it)) }
                add(StaticSlot.More(startIndex = visibleCount))
            }
        } else {
            config.apps.map { StaticSlot.App(it) }
        }

        val targetMaxPx = (config.iconSizeDp * density).roundToInt().coerceIn(48, 320)
        val iconSizePx = if (columns == 1) targetMaxPx else (effectiveIconSizeDp * density).roundToInt().coerceIn(48, 256)

        slots.chunked(columns).forEachIndexed { rowIndex, rowItems ->
            val rowView = RemoteViews(context.packageName, R.layout.widget_folder_row)
            if (rowIndex > 0) {
                val topPadPx = (config.verticalSpacingDp * density).roundToInt()
                rowView.setViewPadding(R.id.widget_row, 0, topPadPx, 0, 0)
            }

            rowItems.forEachIndexed { colIndex, slot ->
                val iconView = if (columns == 1) {
                    RemoteViews(context.packageName, R.layout.widget_folder_icon_single).apply {
                        setInt(R.id.widget_icon_image, "setMaxWidth", targetMaxPx)
                        setInt(R.id.widget_icon_image, "setMaxHeight", targetMaxPx)
                    }
                } else {
                    RemoteViews(context.packageName, R.layout.widget_folder_icon).apply {
                        setViewLayoutWidth(R.id.widget_icon_image, effectiveIconSizeDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
                        setViewLayoutHeight(R.id.widget_icon_image, effectiveIconSizeDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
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

                val requestCode = (config.appWidgetId * 1000) + (rowIndex * 100) + colIndex
                when (slot) {
                    is StaticSlot.App -> {
                        val bitmap = AppRepository.loadAppIconBitmap(context, slot.entry, iconSizePx)
                        if (bitmap != null) {
                            iconView.setImageViewBitmap(R.id.widget_icon_image, bitmap)
                        } else {
                            iconView.setImageViewResource(R.id.widget_icon_image, R.mipmap.ic_launcher)
                        }
                        val pi = PendingIntent.getActivity(
                            context,
                            requestCode,
                            AppRepository.buildLaunchIntent(slot.entry),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        iconView.setOnClickPendingIntent(R.id.widget_icon_image, pi)
                    }

                    is StaticSlot.More -> {
                        iconView.setImageViewBitmap(R.id.widget_icon_image, createMoreIconBitmap(iconSizePx))
                        val popupIntent = Intent(context, FolderPopupActivity::class.java).apply {
                            putExtra(FolderPopupActivity.EXTRA_WIDGET_ID, config.appWidgetId)
                            putExtra(FolderPopupActivity.EXTRA_START_INDEX, slot.startIndex)
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                        val pi = PendingIntent.getActivity(
                            context,
                            requestCode,
                            popupIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        iconView.setOnClickPendingIntent(R.id.widget_icon_image, pi)
                    }
                }

                rowView.addView(R.id.widget_row, iconView)
            }

            root.addView(R.id.widget_static_container, rowView)
        }
    }

    fun createMoreIconBitmap(sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(170, 30, 34, 42)
            style = Paint.Style.FILL
        }
        val inset = sizePx * 0.04f
        val radius = sizePx * 0.28f
        canvas.drawRoundRect(
            RectF(inset, inset, sizePx - inset, sizePx - inset),
            radius,
            radius,
            bgPaint
        )

        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val cy = sizePx / 2f
        val dotRadius = sizePx * 0.075f
        val gap = sizePx * 0.22f
        canvas.drawCircle(sizePx / 2f - gap, cy, dotRadius, dotPaint)
        canvas.drawCircle(sizePx / 2f, cy, dotRadius, dotPaint)
        canvas.drawCircle(sizePx / 2f + gap, cy, dotRadius, dotPaint)

        return bitmap
    }

    private fun createRoundedBackgroundBitmap(
        widthPx: Int,
        heightPx: Int,
        color: Int,
        alphaPercent: Int,
        radiusPx: Float
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val alpha = ((alphaPercent.coerceIn(0, 100) / 100f) * 255f).roundToInt()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
            style = Paint.Style.FILL
        }
        val rect = RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat())
        canvas.drawRoundRect(rect, radiusPx, radiusPx, paint)
        return bitmap
    }
}
