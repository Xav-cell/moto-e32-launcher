package com.hawaiipl.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class WebShortcut(
    val id: String,
    val url: String,
    val label: String,
    val enableJs: Boolean
) {
    fun toAppEntry(): AppEntry = AppEntry(
        packageName = "$WEB_PREFIX$id",
        activityName = "",
        label = label,
        suggestedCategory = null,
        isWebShortcut = true,
        webUrl = url,
        enableJs = enableJs
    )

    companion object {
        const val WEB_PREFIX = "web:"
    }
}

object FaviconFetcher {
    private const val TIMEOUT_MS = 2500
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "hawaiipl-favicon").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())

    fun faviconFile(context: Context, shortcutId: String): File {
        val dir = File(context.applicationContext.filesDir, "favicons")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$shortcutId.png")
    }

    fun deleteFavicon(context: Context, shortcutId: String) {
        val f = faviconFile(context, shortcutId)
        if (f.exists()) f.delete()
    }

    fun fetchAsync(context: Context, shortcut: WebShortcut, onSaved: () -> Unit) {
        val appContext = context.applicationContext
        executor.execute {
            val host = try {
                Uri.parse(shortcut.url).host.orEmpty()
            } catch (_: Exception) {
                ""
            }
            if (host.isBlank()) return@execute

            val candidates = listOf(
                "https://$host/favicon.ico",
                "https://www.google.com/s2/favicons?domain=${Uri.encode(host)}&sz=128"
            )

            var decoded: Bitmap? = null
            for (candidate in candidates) {
                decoded = downloadBitmap(candidate)
                if (decoded != null) break
            }

            if (decoded != null) {
                try {
                    val scaled = Bitmap.createScaledBitmap(decoded, 128, 128, true)
                    val out = faviconFile(appContext, shortcut.id)
                    FileOutputStream(out).use { fos ->
                        scaled.compress(Bitmap.CompressFormat.PNG, 95, fos)
                    }
                    if (scaled !== decoded) decoded.recycle()
                    scaled.recycle()
                    IconCache.evict("${WebShortcut.WEB_PREFIX}${shortcut.id}")
                    mainHandler.post { onSaved() }
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun downloadBitmap(urlStr: String): Bitmap? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "HawaiiplLauncher/1.0")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.use { BitmapFactory.decodeStream(it) }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
