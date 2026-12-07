package com.hawaiipl.launcher

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.LruCache
import android.widget.ImageView
import java.util.concurrent.Executors

object IconCache {
    private const val MAX_CACHE_BYTES = 4 * 1024 * 1024 // 4 MB cap for low-RAM hardware

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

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
                            renderFallbackCompass(appContext, sizePx)
                        }
                    }
                    packageName.startsWith(AppEntry.SHORTCUT_PREFIX) -> {
                        val parsed = AppEntry.parseShortcutKey(packageName)
                        val launcherApps = appContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                        val raw = if (parsed != null && launcherApps != null && launcherApps.hasShortcutHostPermission()) {
                            val query = LauncherApps.ShortcutQuery().apply {
                                setPackage(parsed.first)
                                setShortcutIds(listOf(parsed.second))
                                setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
                            }
                            val sc = launcherApps.getShortcuts(query, Process.myUserHandle())?.firstOrNull()
                            if (sc != null) {
                                launcherApps.getShortcutBadgedIconDrawable(sc, resources.displayMetrics.densityDpi)
                                    ?: launcherApps.getShortcutIconDrawable(sc, resources.displayMetrics.densityDpi)
                            } else {
                                null
                            }
                        } else {
                            null
                        }
                        if (raw != null) {
                            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                            val canvas = Canvas(bitmap)
                            raw.setBounds(0, 0, sizePx, sizePx)
                            raw.draw(canvas)
                            BitmapDrawable(resources, bitmap)
                        } else {
                            renderFallbackCompass(appContext, sizePx)
                        }
                    }
                    else -> {
                        val raw = pm.getActivityIcon(ComponentName(packageName, activityName))
                        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bitmap)
                        raw.setBounds(0, 0, sizePx, sizePx)
                        raw.draw(canvas)
                        BitmapDrawable(resources, bitmap)
                    }
                }
            } catch (_: Exception) {
                null
            }

            if (drawable != null) {
                cache.put(key, drawable)
                mainHandler.post {
                    if (target.tag == key) {
                        target.setImageDrawable(drawable)
                    }
                }
            }
        }
    }

    private fun renderFallbackCompass(appContext: Context, sizePx: Int): BitmapDrawable {
        val resources = appContext.resources
        val fallback = resources.getDrawable(android.R.drawable.ic_menu_compass, appContext.theme)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        fallback.setBounds(0, 0, sizePx, sizePx)
        fallback.draw(canvas)
        return BitmapDrawable(resources, bitmap)
    }

    fun evict(packageName: String) {
        val prefix = "$packageName/"
        for (key in cache.snapshot().keys) {
            if (key.startsWith(prefix)) {
                cache.remove(key)
            }
        }
    }

    fun trim() {
        cache.evictAll()
    }
}
