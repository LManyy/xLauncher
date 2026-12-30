package com.xlauncher.folderwidget.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.xlauncher.folderwidget.R
import com.xlauncher.folderwidget.data.WidgetConfigStore
import com.xlauncher.folderwidget.model.WidgetConfig
import com.xlauncher.folderwidget.widget.FolderWidgetProvider

class MainActivity : AppCompatActivity() {

    private lateinit var rvWidgets: RecyclerView
    private lateinit var tvEmpty: TextView
    private lateinit var store: WidgetConfigStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        store = WidgetConfigStore(this)
        rvWidgets = findViewById(R.id.rv_widgets)
        tvEmpty = findViewById(R.id.tv_empty_widgets)
        rvWidgets.layoutManager = LinearLayoutManager(this)
    }

    override fun onResume() {
        super.onResume()
        refreshWidgetList()
    }

    private fun refreshWidgetList() {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(ComponentName(this, FolderWidgetProvider::class.java))
        val configs = ids.map { store.load(it) }

        if (configs.isEmpty()) {
            tvEmpty.visibility = View.VISIBLE
            rvWidgets.visibility = View.GONE
        } else {
            tvEmpty.visibility = View.GONE
            rvWidgets.visibility = View.VISIBLE
            rvWidgets.adapter = WidgetSummaryAdapter(configs) { config ->
                val intent = Intent(this, WidgetConfigActivity::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, config.appWidgetId)
                }
                startActivity(intent)
            }
        }
    }

    private class WidgetSummaryAdapter(
        private val items: List<WidgetConfig>,
        private val onClick: (WidgetConfig) -> Unit
    ) : RecyclerView.Adapter<WidgetSummaryAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvTitle: TextView = view.findViewById(R.id.tv_widget_title)
            val tvMeta: TextView = view.findViewById(R.id.tv_widget_meta)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_widget_summary, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val config = items[position]
            holder.tvTitle.text = "自由文件夹 #${config.appWidgetId}"
            holder.tvMeta.text =
                "已选 ${config.apps.size} 个应用 · 图标 ${config.iconSizeDp}dp · 间距 ${config.horizontalSpacingDp}/${config.verticalSpacingDp}dp · 不透明度 ${config.backgroundAlphaPercent}%"
            holder.itemView.setOnClickListener { onClick(config) }
        }

        override fun getItemCount(): Int = items.size
    }
}
