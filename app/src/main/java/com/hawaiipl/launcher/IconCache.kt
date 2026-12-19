package com.hawaiipl.launcher

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

object IconCache {
    private const val MAX_CACHE_BYTES = 4 * 1024 * 1024 // 4 MB RAM cap
    private const val DISK_DIR_NAME = "icon_cache_v1"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newFixedThreadPool(3) { r ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            r.run()
        }, "hawaiipl-icon").apply { isDaemon = true }
    }

    @Volatile
    private var diskCacheDir: File? = null

    private val cache = object : LruCache<String, BitmapDrawable>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: BitmapDrawable): Int {
            return value.bitmap?.allocationByteCount ?: 1024
        }
    }

    private fun getDiskDir(appContext: Context): File {
        diskCacheDir?.let { return it }
        val dir = File(appContext.cacheDir, DISK_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        diskCacheDir = dir
        return dir
    }

    private fun safePrefix(packageName: String): String =
        packageName.replace(Regex("[^a-zA-Z0-9._-]"), "_")

    private fun diskFileFor(appContext: Context, packageName: String, activityName: String, sizePx: Int): File {
        val hash = "$activityName@$sizePx".hashCode().toUInt().toString(16)
        return File(getDiskDir(appContext), "${safePrefix(packageName)}__$hash.png")
    }

    fun loadIcon(
        context: Context,
        packageName: String,
        activityName: String,
        sizePx: Int,
        target: ImageView
    ) {
        val key = "$packageName/$activityName@$sizePx"
        target.tag = key

        val cached = cache.get(key)
        if (cached != null) {
            target.setImageDrawable(cached)
            return
        }

        target.setImageDrawable(null)
        val appContext = context.applicationContext
        val pm = appContext.packageManager
        val resources = appContext.resources

        executor.execute {
            if (target.tag != key) return@execute

            val alreadyCached = cache.get(key)
            if (alreadyCached != null) {
                mainHandler.post {
                    if (target.tag == key) target.setImageDrawable(alreadyCached)
                }
                return@execute
            }

            // Fast disk cache hit (~1 ms vs APK adaptive icon inflation)
            val diskFile = diskFileFor(appContext, packageName, activityName, sizePx)
            if (diskFile.exists()) {
                val diskBmp = try {
                    BitmapFactory.decodeFile(diskFile.absolutePath)
                } catch (_: Exception) {
                    null
                }
                if (diskBmp != null) {
                    val bd = BitmapDrawable(resources, diskBmp)
                    cache.put(key, bd)
                    mainHandler.post {
                        if (target.tag == key) target.setImageDrawable(bd)
                    }
                    return@execute
                }
            }

            var isFallback = false
            val drawable = try {
                when {
                    packageName.startsWith(WebShortcut.WEB_PREFIX) -> {
                        val id = packageName.removePrefix(WebShortcut.WEB_PREFIX)
                        val file = FaviconFetcher.faviconFile(appContext, id)
                        val rawBmp = if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
                        if (rawBmp != null) {
                            val scaled = Bitmap.createScaledBitmap(rawBmp, sizePx, sizePx, true)
                            if (scaled !== rawBmp) rawBmp.recycle()
                            BitmapDrawable(resources, scaled)
                        } else {
                            isFallback = true
                            renderFallback(appContext, android.R.drawable.ic_menu_compass, sizePx)
                        }
                    }
                    packageName.startsWith(AppEntry.SHORTCUT_PREFIX) -> {
                        val launcherApps = appContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                        val cachedSc = AppRepository.getShortcutInfo(packageName)
                        val sc = cachedSc ?: run {
                            val parsed = AppEntry.parseShortcutKey(packageName)
                            if (parsed != null && launcherApps != null && launcherApps.hasShortcutHostPermission()) {
                                val query = LauncherApps.ShortcutQuery().apply {
                                    setPackage(parsed.first)
                                    setShortcutIds(listOf(parsed.second))
                                    setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
                                }
                                launcherApps.getShortcuts(query, Process.myUserHandle())?.firstOrNull()
                            } else {
                                null
                            }
                        }
                        val raw = if (sc != null && launcherApps != null) {
                            launcherApps.getShortcutBadgedIconDrawable(sc, resources.displayMetrics.densityDpi)
                                ?: launcherApps.getShortcutIconDrawable(sc, resources.displayMetrics.densityDpi)
                        } else {
                            null
                        }
                        if (raw != null) {
                            renderDrawable(resources, raw, sizePx)
                        } else {
                            isFallback = true
                            renderFallback(appContext, android.R.drawable.ic_menu_compass, sizePx)
                        }
                    }
                    else -> {
                        val raw = try {
                            pm.getActivityIcon(ComponentName(packageName, activityName))
                        } catch (_: Exception) {
                            try {
                                pm.getApplicationIcon(packageName)
                            } catch (_: Exception) {
                                null
                            }
                        }
                        if (raw != null) {
                            renderDrawable(resources, raw, sizePx)
                        } else {
                            isFallback = true
                            renderFallback(appContext, android.R.drawable.sym_def_app_icon, sizePx)
                        }
                    }
                }
            } catch (_: Exception) {
                isFallback = true
                renderFallback(appContext, android.R.drawable.sym_def_app_icon, sizePx)
            }

            cache.put(key, drawable)
            if (!isFallback) {
                try {
                    FileOutputStream(diskFile).use { fos ->
                        drawable.bitmap.compress(Bitmap.CompressFormat.PNG, 90, fos)
                    }
                } catch (_: Exception) {
                }
            }
            mainHandler.post {
                if (target.tag == key) {
                    target.setImageDrawable(drawable)
                }
            }
        }
    }

    private fun renderDrawable(
        resources: android.content.res.Resources,
        raw: Drawable,
        sizePx: Int
    ): BitmapDrawable {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        raw.setBounds(0, 0, sizePx, sizePx)
        raw.draw(canvas)
        return BitmapDrawable(resources, bitmap)
    }

    private fun renderFallback(appContext: Context, resId: Int, sizePx: Int): BitmapDrawable {
        val resources = appContext.resources
        val fallback = resources.getDrawable(resId, appContext.theme)
        return renderDrawable(resources, fallback, sizePx)
    }

    fun evict(packageName: String) {
        val prefix = "$packageName/"
        for (key in cache.snapshot().keys) {
            if (key.startsWith(prefix)) cache.remove(key)
        }
        val dir = diskCacheDir ?: return
        val filePrefix = "${safePrefix(packageName)}__"
        try {
            dir.listFiles()?.forEach { f ->
                if (f.name.startsWith(filePrefix)) f.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun trimHalf() {
        cache.trimToSize(MAX_CACHE_BYTES / 2)
    }

    fun trim() {
        cache.evictAll()
    }
}
