package com.xlauncher.folderwidget.widget

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.xlauncher.folderwidget.data.AppRepository
import com.xlauncher.folderwidget.model.AppEntry
import com.xlauncher.folderwidget.ui.FolderPopupActivity

class LaunchProxyActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val action = intent?.getStringExtra(EXTRA_ACTION).orEmpty()
        if (action == ACTION_OPEN_FOLDER) {
            val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, -1)
            val startIndex = intent.getIntExtra(EXTRA_START_INDEX, 0)
            if (widgetId != -1) {
                val popupIntent = Intent(this, FolderPopupActivity::class.java).apply {
                    putExtra(FolderPopupActivity.EXTRA_WIDGET_ID, widgetId)
                    putExtra(FolderPopupActivity.EXTRA_START_INDEX, startIndex)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                startActivity(popupIntent)
            }
        } else {
            val pkg = intent?.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
            val cls = intent?.getStringExtra(EXTRA_CLASS_NAME).orEmpty()
            if (pkg.isNotEmpty() && cls.isNotEmpty()) {
                runCatching {
                    startActivity(AppRepository.buildLaunchIntent(AppEntry(pkg, cls)))
                }
            }
        }
        finish()
    }

    companion object {
        const val EXTRA_ACTION = "extra_action"
        const val ACTION_OPEN_FOLDER = "action_open_folder"
        const val EXTRA_WIDGET_ID = "extra_widget_id"
        const val EXTRA_START_INDEX = "extra_start_index"
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_CLASS_NAME = "extra_class_name"
    }
}
