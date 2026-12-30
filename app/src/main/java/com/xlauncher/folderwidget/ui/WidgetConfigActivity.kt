package com.xlauncher.folderwidget.ui

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText
import com.xlauncher.folderwidget.R
import com.xlauncher.folderwidget.data.AppRepository
import com.xlauncher.folderwidget.data.InstalledApp
import com.xlauncher.folderwidget.data.WidgetConfigStore
import com.xlauncher.folderwidget.model.AppEntry
import com.xlauncher.folderwidget.model.OverflowMode
import com.xlauncher.folderwidget.model.WidgetConfig
import com.xlauncher.folderwidget.widget.FolderWidgetRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections
import kotlin.math.roundToInt

class WidgetConfigActivity : AppCompatActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var store: WidgetConfigStore
    private lateinit var config: WidgetConfig

    private val selectedApps = mutableListOf<AppEntry>()
    private var allApps: List<InstalledApp> = emptyList()
    private var filteredApps: List<InstalledApp> = emptyList()
    private var appLookup: Map<String, InstalledApp> = emptyMap()
    private var filterQuery: String = ""

    private lateinit var rvAddedApps: RecyclerView
    private lateinit var tvAddedBarTitle: TextView
    private lateinit var tvAddedEmpty: TextView
    private lateinit var tvIconSize: TextView
    private lateinit var tvHSpacing: TextView
    private lateinit var tvVSpacing: TextView
    private lateinit var tvPadding: TextView
    private lateinit var tvAlpha: TextView
    private lateinit var tvRadius: TextView
    private lateinit var tvWidgetSizeInfo: TextView
    private lateinit var tvSelectedCount: TextView
    private lateinit var rvApps: RecyclerView
    private lateinit var alphabetIndexBar: AlphabetIndexBar

    private val appPickerAdapter = AppPickerAdapter()
    private val addedAppsAdapter = AddedAppsAdapter()
    private val uiJob = Job()
    private val uiScope = CoroutineScope(Dispatchers.Main + uiJob)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        setContentView(R.layout.activity_widget_config)
        store = WidgetConfigStore(this)
        config = store.load(appWidgetId)
        selectedApps.clear()
        selectedApps.addAll(config.apps)

        bindViews()
        setupAddedAppsDragSort()
        setupControls()
        loadAppsAsync()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiJob.cancel()
    }

    private fun bindViews() {
        rvAddedApps = findViewById(R.id.rv_added_apps)
        tvAddedBarTitle = findViewById(R.id.tv_added_bar_title)
        tvAddedEmpty = findViewById(R.id.tv_added_empty)
        tvIconSize = findViewById(R.id.tv_icon_size_value)
        tvHSpacing = findViewById(R.id.tv_h_spacing_value)
        tvVSpacing = findViewById(R.id.tv_v_spacing_value)
        tvPadding = findViewById(R.id.tv_padding_value)
        tvAlpha = findViewById(R.id.tv_alpha_value)
        tvRadius = findViewById(R.id.tv_radius_value)
        tvWidgetSizeInfo = findViewById(R.id.tv_widget_size_info)
        tvSelectedCount = findViewById(R.id.tv_selected_count)
        rvApps = findViewById(R.id.rv_apps)
        alphabetIndexBar = findViewById(R.id.alphabet_index_bar)

        rvAddedApps.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvAddedApps.adapter = addedAppsAdapter

        rvApps.layoutManager = LinearLayoutManager(this)
        rvApps.adapter = appPickerAdapter
    }

    private fun setupAddedAppsDragSort() {
        val callback = object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
            0
        ) {
            override fun isLongPressDragEnabled(): Boolean = true

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = viewHolder.adapterPosition
                val to = target.adapterPosition
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false
                if (from < to) {
                    for (i in from until to) {
                        Collections.swap(selectedApps, i, i + 1)
                    }
                } else {
                    for (i in from downTo to + 1) {
                        Collections.swap(selectedApps, i, i - 1)
                    }
                }
                addedAppsAdapter.notifyItemMoved(from, to)
                return true
            }

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
                    viewHolder?.itemView?.animate()?.scaleX(1.15f)?.scaleY(1.15f)?.setDuration(120)?.start()
                }
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                viewHolder.itemView.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                appPickerAdapter.notifyDataSetChanged()
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit
        }
        ItemTouchHelper(callback).attachToRecyclerView(rvAddedApps)
    }

    private fun setupControls() {
        val sliderIconSize: Slider = findViewById(R.id.slider_icon_size)
        val sliderHSpacing: Slider = findViewById(R.id.slider_h_spacing)
        val sliderVSpacing: Slider = findViewById(R.id.slider_v_spacing)
        val sliderPadding: Slider = findViewById(R.id.slider_padding)
        val sliderAlpha: Slider = findViewById(R.id.slider_alpha)
        val sliderRadius: Slider = findViewById(R.id.slider_radius)
        val etSearch: TextInputEditText = findViewById(R.id.et_search)
        val btnSave: MaterialButton = findViewById(R.id.btn_save)

        sliderIconSize.value = config.iconSizeDp.toFloat()
        sliderHSpacing.value = config.horizontalSpacingDp.toFloat()
        sliderVSpacing.value = config.verticalSpacingDp.toFloat()
        sliderPadding.value = config.paddingDp.toFloat()
        sliderAlpha.value = config.backgroundAlphaPercent.toFloat()
        sliderRadius.value = config.cornerRadiusDp.toFloat()

        val widgetOptions = AppWidgetManager.getInstance(this).getAppWidgetOptions(appWidgetId)
        val (widgetWidthDp, widgetHeightDp) = FolderWidgetRenderer.resolveWidgetSizeDp(widgetOptions)

        fun refreshLabels() {
            tvIconSize.text = "${config.iconSizeDp} dp"
            tvHSpacing.text = "${config.horizontalSpacingDp} dp"
            tvVSpacing.text = "${config.verticalSpacingDp} dp"
            tvPadding.text = "${config.paddingDp} dp"
            tvAlpha.text = "${config.backgroundAlphaPercent}%"
            tvRadius.text = "${config.cornerRadiusDp} dp"
            tvSelectedCount.text = "选择应用（已选 ${selectedApps.size} 个）"
            tvWidgetSizeInfo.text =
                "当前容器: ${widgetWidthDp}×${widgetHeightDp} dp · 图标上限: ${config.iconSizeDp} dp（自动适配容器真实宽度，不切边）"
        }

        sliderIconSize.addOnChangeListener { _, value, _ ->
            config = config.copy(iconSizeDp = value.roundToInt())
            refreshLabels()
        }
        sliderHSpacing.addOnChangeListener { _, value, _ ->
            config = config.copy(horizontalSpacingDp = value.roundToInt())
            refreshLabels()
        }
        sliderVSpacing.addOnChangeListener { _, value, _ ->
            config = config.copy(verticalSpacingDp = value.roundToInt())
            refreshLabels()
        }
        sliderPadding.addOnChangeListener { _, value, _ ->
            config = config.copy(paddingDp = value.roundToInt())
            refreshLabels()
        }
        sliderAlpha.addOnChangeListener { _, value, _ ->
            config = config.copy(backgroundAlphaPercent = value.roundToInt())
            refreshLabels()
        }
        sliderRadius.addOnChangeListener { _, value, _ ->
            config = config.copy(cornerRadiusDp = value.roundToInt())
            refreshLabels()
        }

        findViewById<MaterialButton>(R.id.btn_color_black).setOnClickListener {
            config = config.copy(backgroundColor = Color.BLACK)
        }
        findViewById<MaterialButton>(R.id.btn_color_white).setOnClickListener {
            config = config.copy(backgroundColor = Color.WHITE)
        }
        findViewById<MaterialButton>(R.id.btn_color_blue).setOnClickListener {
            config = config.copy(backgroundColor = Color.rgb(20, 38, 66))
        }

        val btnModeFolder: MaterialButton = findViewById(R.id.btn_mode_folder)
        val btnModeScroll: MaterialButton = findViewById(R.id.btn_mode_scroll)
        fun refreshModeButtons() {
            btnModeFolder.alpha = if (config.overflowMode == OverflowMode.FOLDER) 1.0f else 0.5f
            btnModeScroll.alpha = if (config.overflowMode == OverflowMode.SCROLL) 1.0f else 0.5f
        }
        btnModeFolder.setOnClickListener {
            config = config.copy(overflowMode = OverflowMode.FOLDER)
            refreshModeButtons()
        }
        btnModeScroll.setOnClickListener {
            config = config.copy(overflowMode = OverflowMode.SCROLL)
            refreshModeButtons()
        }
        refreshModeButtons()

        alphabetIndexBar.onLetterSelected = { letter ->
            scrollToLetter(letter)
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                filterQuery = s?.toString()?.trim().orEmpty()
                applyFilter()
            }
        })

        btnSave.setOnClickListener {
            val finalConfig = config.copy(apps = selectedApps.toList())
            store.save(finalConfig)
            val appWidgetManager = AppWidgetManager.getInstance(this)
            FolderWidgetRenderer.updateWidget(this, appWidgetManager, appWidgetId)

            val resultValue = Intent().apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
            setResult(RESULT_OK, resultValue)
            finish()
        }

        refreshLabels()
        refreshAddedBar()
    }

    private fun loadAppsAsync() {
        // 若进程内已有缓存，同步秒开展示
        val cached = AppRepository.getCachedApps()
        if (cached != null) {
            onAppsLoaded(cached)
        }
        uiScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                AppRepository.loadLaunchableApps(
                    this@WidgetConfigActivity,
                    forceRefresh = cached != null
                )
            }
            onAppsLoaded(loaded)
        }
    }

    private fun onAppsLoaded(loaded: List<InstalledApp>) {
        allApps = loaded
        appLookup = loaded.associateBy { it.entry.key }
        selectedApps.retainAll { appLookup.containsKey(it.key) }
        tvSelectedCount.text = "选择应用（已选 ${selectedApps.size} 个）"
        applyFilter()
        refreshAddedBar()
    }

    private fun bindIconAsync(imageView: ImageView, entry: AppEntry, sizeDp: Int) {
        val sizePx = (sizeDp * resources.displayMetrics.density).roundToInt().coerceAtLeast(48)
        val key = entry.key
        imageView.tag = key
        val cached = AppRepository.getCachedIconBitmap(entry, sizePx)
        if (cached != null) {
            imageView.setImageBitmap(cached)
            return
        }
        imageView.setImageDrawable(null)
        uiScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                AppRepository.loadAppIconBitmap(this@WidgetConfigActivity, entry, sizePx)
            }
            if (imageView.tag == key) {
                if (bitmap != null) {
                    imageView.setImageBitmap(bitmap)
                } else {
                    imageView.setImageResource(R.mipmap.ic_launcher)
                }
            }
        }
    }

    private fun scrollToLetter(letter: String) {
        if (filteredApps.isEmpty()) return
        val targetIndex = filteredApps.indexOfFirst { it.indexLetter == letter }
        if (targetIndex >= 0) {
            (rvApps.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(targetIndex, 0)
        }
    }

    private fun applyFilter() {
        val q = filterQuery.lowercase()
        filteredApps = if (q.isEmpty()) {
            allApps
        } else {
            allApps.filter {
                it.label.lowercase().contains(q) || it.entry.packageName.lowercase().contains(q)
            }
        }
        appPickerAdapter.submitList(filteredApps)
    }

    private fun refreshAddedBar() {
        tvAddedBarTitle.text = if (selectedApps.isEmpty()) {
            "已添加图标（0 个）"
        } else {
            "已添加图标（${selectedApps.size} 个 · 长按拖动排序 · 点击移除）"
        }
        tvAddedEmpty.visibility = if (selectedApps.isEmpty()) View.VISIBLE else View.GONE
        rvAddedApps.visibility = if (selectedApps.isEmpty()) View.GONE else View.VISIBLE
        addedAppsAdapter.notifyDataSetChanged()
    }

    private inner class AddedAppsAdapter : RecyclerView.Adapter<AddedAppsAdapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val ivIcon: ImageView = view.findViewById(R.id.iv_added_icon)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_added_app, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val entry = selectedApps[position]
            bindIconAsync(holder.ivIcon, entry, 42)
            holder.itemView.setOnClickListener {
                val pos = holder.adapterPosition
                if (pos != RecyclerView.NO_POSITION && pos < selectedApps.size) {
                    selectedApps.removeAt(pos)
                    tvSelectedCount.text = "选择应用（已选 ${selectedApps.size} 个）"
                    appPickerAdapter.notifyDataSetChanged()
                    refreshAddedBar()
                }
            }
        }

        override fun getItemCount(): Int = selectedApps.size
    }

    private inner class AppPickerAdapter : RecyclerView.Adapter<AppPickerAdapter.ViewHolder>() {

        private var items: List<InstalledApp> = emptyList()

        fun submitList(newItems: List<InstalledApp>) {
            items = newItems
            notifyDataSetChanged()
        }

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val ivIcon: ImageView = view.findViewById(R.id.iv_app_icon)
            val tvName: TextView = view.findViewById(R.id.tv_app_name)
            val tvOrder: TextView = view.findViewById(R.id.tv_order_badge)
            val cbSelected: CheckBox = view.findViewById(R.id.cb_selected)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_app_picker, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val app = items[position]
            val selectedIndex = selectedApps.indexOfFirst { it.key == app.entry.key }
            val isSelected = selectedIndex >= 0

            bindIconAsync(holder.ivIcon, app.entry, 28)
            holder.tvName.text = app.label
            holder.cbSelected.isChecked = isSelected
            holder.tvOrder.text = if (isSelected) "#${selectedIndex + 1}" else ""

            holder.itemView.setOnClickListener {
                if (isSelected) {
                    selectedApps.removeAll { it.key == app.entry.key }
                } else {
                    selectedApps.add(app.entry)
                }
                tvSelectedCount.text = "选择应用（已选 ${selectedApps.size} 个）"
                notifyDataSetChanged()
                refreshAddedBar()
            }
        }

        override fun getItemCount(): Int = items.size
    }
}
