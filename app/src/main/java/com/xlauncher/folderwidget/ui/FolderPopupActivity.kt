package com.xlauncher.folderwidget.ui

import android.content.ComponentName
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.xlauncher.folderwidget.R
import com.xlauncher.folderwidget.data.AppRepository
import com.xlauncher.folderwidget.data.WidgetConfigStore
import com.xlauncher.folderwidget.model.AppEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class FolderPopupActivity : AppCompatActivity() {

    private data class PopupItem(
        val entry: AppEntry,
        val label: String
    )

    private val uiJob = Job()
    private val uiScope = CoroutineScope(Dispatchers.Main + uiJob)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_folder_popup)

        val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, -1)
        val startIndex = intent.getIntExtra(EXTRA_START_INDEX, 0).coerceAtLeast(0)
        if (widgetId == -1) {
            finish()
            return
        }

        val config = WidgetConfigStore(this).load(widgetId)
        val overflowApps = if (startIndex < config.apps.size) {
            config.apps.subList(startIndex, config.apps.size)
        } else {
            emptyList()
        }

        if (overflowApps.isEmpty()) {
            finish()
            return
        }

        findViewById<FrameLayout>(R.id.popup_backdrop).setOnClickListener {
            finish()
        }
        findViewById<View>(R.id.popup_card).setOnClickListener {
            // 拦截卡片内部点击，避免触发外部关闭
        }

        val pm = packageManager
        val items = overflowApps.map { entry ->
            val cn = ComponentName(entry.packageName, entry.className)
            val label = runCatching {
                pm.getActivityInfo(cn, 0).loadLabel(pm).toString()
            }.getOrElse { entry.packageName }
            PopupItem(entry, label)
        }

        findViewById<TextView>(R.id.tv_popup_title).text = "更多应用（${items.size}）"

        val iconPx = (50 * resources.displayMetrics.density).roundToInt().coerceAtLeast(64)
        val rv = findViewById<RecyclerView>(R.id.rv_popup_apps)
        val spanCount = items.size.coerceIn(2, 4)
        rv.layoutManager = GridLayoutManager(this, spanCount)
        rv.adapter = PopupAdapter(items, iconPx) { entry ->
            runCatching {
                startActivity(AppRepository.buildLaunchIntent(entry))
            }
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        uiJob.cancel()
    }

    private inner class PopupAdapter(
        private val items: List<PopupItem>,
        private val iconPx: Int,
        private val onClick: (AppEntry) -> Unit
    ) : RecyclerView.Adapter<PopupAdapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val ivIcon: ImageView = view.findViewById(R.id.iv_popup_icon)
            val tvLabel: TextView = view.findViewById(R.id.tv_popup_label)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_popup_app, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            holder.tvLabel.text = item.label
            val key = item.entry.key
            holder.ivIcon.tag = key
            val cached = AppRepository.getCachedIconBitmap(item.entry, iconPx)
            if (cached != null) {
                holder.ivIcon.setImageBitmap(cached)
            } else {
                holder.ivIcon.setImageDrawable(null)
                uiScope.launch {
                    val bitmap = withContext(Dispatchers.IO) {
                        AppRepository.loadAppIconBitmap(this@FolderPopupActivity, item.entry, iconPx)
                    }
                    if (holder.ivIcon.tag == key) {
                        if (bitmap != null) {
                            holder.ivIcon.setImageBitmap(bitmap)
                        } else {
                            holder.ivIcon.setImageResource(R.mipmap.ic_launcher)
                        }
                    }
                }
            }
            holder.itemView.setOnClickListener { onClick(item.entry) }
        }

        override fun getItemCount(): Int = items.size
    }

    companion object {
        const val EXTRA_WIDGET_ID = "extra_popup_widget_id"
        const val EXTRA_START_INDEX = "extra_popup_start_index"
    }
}
