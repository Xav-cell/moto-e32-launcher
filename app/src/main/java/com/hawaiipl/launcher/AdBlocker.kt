package com.hawaiipl.launcher

import android.content.Context
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.Executors

object AdBlocker {

    private val EMPTY_BYTES = ByteArray(0)
    private val loaderExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var blockedHosts: HashSet<String>? = null

    fun preloadAsync(context: Context) {
        if (blockedHosts != null) return
        val appContext = context.applicationContext
        loaderExecutor.execute { ensureLoaded(appContext) }
    }

    fun isBlocked(context: Context, rawHost: String?): Boolean {
        val host = rawHost?.trim()?.lowercase(Locale.US) ?: return false
        if (host.isEmpty()) return false
        val set = ensureLoaded(context.applicationContext)
        if (set.isEmpty()) return false

        var current = host
        while (true) {
            if (set.contains(current)) return true
            val dot = current.indexOf('.')
            if (dot <= 0) return false
            current = current.substring(dot + 1)
            if (current.indexOf('.') <= 0) return false
        }
    }

    fun emptyResponse(): WebResourceResponse {
        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(EMPTY_BYTES))
    }

    @Synchronized
    private fun ensureLoaded(context: Context): HashSet<String> {
        blockedHosts?.let { return it }
        val loaded = HashSet<String>(90000)
        try {
            context.resources.openRawResource(R.raw.ad_block_hosts).bufferedReader().useLines { lines ->
                for (line in lines) {
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                        loaded.add(trimmed)
                    }
                }
            }
        } catch (_: Exception) {
        }
        blockedHosts = loaded
        return loaded
    }
}
