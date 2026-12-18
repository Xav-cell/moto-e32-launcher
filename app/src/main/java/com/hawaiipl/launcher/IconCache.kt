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
import java.util.concurrent.Executors

object IconCache {
    private const val MAX_CACHE_BYTES = 4 * 1024 * 1024 // 4 MB cap for low-RAM hardware

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newFixedThreadPool(3) { r ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            r.run()
        }, "hawaiipl-icon").apply { isDaemon = true }
    }

    private val cache = object : LruCache<String, BitmapDrawable>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: BitmapDrawable): Int {
            return value.bitmap?.allocationByteCount ?: 1024
        }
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
            // Skip work immediately if RecyclerView already recycled this ImageView
            if (target.tag != key) return@execute

            val alreadyCached = cache.get(key)
            if (alreadyCached != null) {
                mainHandler.post {
                    if (target.tag == key) {
                        target.setImageDrawable(alreadyCached)
                    }
                }
                return@execute
            }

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
                            renderFallback(appContext, android.R.drawable.sym_def_app_icon, sizePx)
                        }
                    }
                }
            } catch (_: Exception) {
                renderFallback(appContext, android.R.drawable.sym_def_app_icon, sizePx)
            }

            cache.put(key, drawable)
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
            if (key.startsWith(prefix)) {
                cache.remove(key)
            }
        }
    }

    fun trimHalf() {
        cache.trimToSize(MAX_CACHE_BYTES / 2)
    }

    fun trim() {
        cache.evictAll()
    }
}
