package com.xlauncher.folderwidget.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.icu.text.Transliterator
import android.os.Process
import android.util.LruCache
import com.xlauncher.folderwidget.model.AppEntry
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

data class InstalledApp(
    val entry: AppEntry,
    val label: String,
    val indexLetter: String
)

object AppRepository {

    @Volatile
    private var cachedApps: List<InstalledApp>? = null

    private val transliterator: Transliterator? by lazy {
        runCatching { Transliterator.getInstance("Han-Latin; Latin-ASCII") }.getOrNull()
    }

    private val bitmapCache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun getCachedApps(): List<InstalledApp>? = cachedApps

    fun indexLetterOf(label: String): String {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return "#"
        val first = trimmed[0]
        if (first in 'A'..'Z' || first in 'a'..'z') {
            return first.uppercaseChar().toString()
        }
        val latin = runCatching {
            transliterator?.transliterate(first.toString())
        }.getOrNull()?.trim().orEmpty()
        val ch = latin.firstOrNull()?.uppercaseChar()
        return if (ch != null && ch in 'A'..'Z') ch.toString() else "#"
    }

    /**
     * 仅加载应用元数据（包名、类名、名称、拼音首字母），不在此阶段解码图标，确保配置页秒开。
     */
    fun loadLaunchableApps(context: Context, forceRefresh: Boolean = false): List<InstalledApp> {
        if (!forceRefresh) {
            cachedApps?.let { return it }
        }
        val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return emptyList()
        val activities = launcherApps.getActivityList(null, Process.myUserHandle())
        val selfPkg = context.packageName
        val result = activities
            .filter { it.componentName.packageName != selfPkg }
            .map { info ->
                val label = info.label?.toString()?.trim().orEmpty()
                    .ifEmpty { info.componentName.packageName }
                InstalledApp(
                    entry = AppEntry(
                        packageName = info.componentName.packageName,
                        className = info.componentName.className
                    ),
                    label = label,
                    indexLetter = indexLetterOf(label)
                )
            }
            .sortedWith(compareBy({ sortBucket(it.indexLetter) }, { it.label.lowercase() }))

        cachedApps = result
        return result
    }

    fun getCachedIconBitmap(entry: AppEntry, sizePx: Int): Bitmap? {
        val targetSize = sizePx.coerceAtLeast(32)
        return bitmapCache.get(memoryKey(entry, targetSize))
    }

    fun loadAppIconBitmap(context: Context, entry: AppEntry, sizePx: Int): Bitmap? {
        val targetSize = sizePx.coerceAtLeast(32)
        val memKey = memoryKey(entry, targetSize)

        // 1. 命中内存缓存
        bitmapCache.get(memKey)?.let { return it }

        // 2. 命中本地磁盘缓存（包含应用 lastUpdateTime，应用升级后自动失效）
        val lastUpdate = getLastUpdateTime(context, entry.packageName)
        val cacheFile = diskCacheFile(context, "$memKey@$lastUpdate")
        if (cacheFile.exists()) {
            val diskBitmap = runCatching { BitmapFactory.decodeFile(cacheFile.absolutePath) }.getOrNull()
            if (diskBitmap != null) {
                bitmapCache.put(memKey, diskBitmap)
                return diskBitmap
            }
        }

        // 3. 从 PackageManager 解码并应用系统原生遮罩
        val pm = context.packageManager
        val drawable = runCatching {
            pm.getActivityIcon(ComponentName(entry.packageName, entry.className))
        }.getOrNull() ?: runCatching {
            pm.getApplicationIcon(entry.packageName)
        }.getOrNull() ?: return null

        val bitmap = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        if (drawable !is AdaptiveIconDrawable) {
            val maskPath = Path(AdaptiveIconDrawable(null, null).iconMask)
            val scale = targetSize / 100f
            val matrix = Matrix().apply { setScale(scale, scale) }
            maskPath.transform(matrix)
            canvas.clipPath(maskPath)
        }

        drawable.setBounds(0, 0, targetSize, targetSize)
        drawable.draw(canvas)

        bitmapCache.put(memKey, bitmap)
        runCatching {
            cacheFile.parentFile?.mkdirs()
            FileOutputStream(cacheFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }
        return bitmap
    }

    fun buildLaunchIntent(entry: AppEntry): Intent {
        return Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(entry.packageName, entry.className)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        }
    }

    private fun sortBucket(letter: String): Int {
        val ch = letter.firstOrNull() ?: return 27
        return if (ch in 'A'..'Z') ch - 'A' else 26
    }

    private fun memoryKey(entry: AppEntry, sizePx: Int): String = "${entry.key}@$sizePx"

    private fun getLastUpdateTime(context: Context, packageName: String): Long {
        return runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(packageName, 0).lastUpdateTime
        }.getOrDefault(0L)
    }

    private fun diskCacheFile(context: Context, rawKey: String): File {
        val dir = File(context.applicationContext.cacheDir, "icon_cache")
        val digest = MessageDigest.getInstance("SHA-256").digest(rawKey.toByteArray())
        val hex = digest.take(16).joinToString("") { "%02x".format(it) }
        return File(dir, "$hex.png")
    }
}
