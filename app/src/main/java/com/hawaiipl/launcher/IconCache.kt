package com.hawaiipl.launcher

import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.os.Handler
import android.os.Looper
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
        pm: PackageManager,
        resources: Resources,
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
        executor.execute {
            val drawable = try {
                val raw = pm.getActivityIcon(ComponentName(packageName, activityName))
                val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                raw.setBounds(0, 0, sizePx, sizePx)
                raw.draw(canvas)
                BitmapDrawable(resources, bitmap)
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

    fun trim() {
        cache.evictAll()
    }
}
