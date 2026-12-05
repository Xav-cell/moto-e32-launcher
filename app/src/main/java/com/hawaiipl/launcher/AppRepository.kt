package com.hawaiipl.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

object AppRepository {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var cachedApps: List<AppEntry>? = null

    fun loadApps(context: Context, forceReload: Boolean = false, callback: (List<AppEntry>) -> Unit) {
        val existing = cachedApps
        if (!forceReload && existing != null) {
            callback(existing)
            return
        }

        val appContext = context.applicationContext
        val selfPkg = appContext.packageName
        executor.execute {
            val pm = appContext.packageManager
            val queryIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(queryIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(queryIntent, 0)
            }

            val apps = resolved
                .asSequence()
                .mapNotNull { info ->
                    val ai = info.activityInfo ?: return@mapNotNull null
                    if (ai.packageName == selfPkg) return@mapNotNull null
                    val suggested = when (ai.applicationInfo?.category) {
                        ApplicationInfo.CATEGORY_GAME -> LauncherPrefs.CAT_GAMES
                        ApplicationInfo.CATEGORY_SOCIAL -> LauncherPrefs.CAT_SOCIAL
                        ApplicationInfo.CATEGORY_PRODUCTIVITY -> LauncherPrefs.CAT_PRODUCTIVITY
                        else -> null
                    }
                    AppEntry(
                        packageName = ai.packageName,
                        activityName = ai.name,
                        label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { ai.packageName },
                        suggestedCategory = suggested
                    )
                }
                .distinctBy { "${it.packageName}/${it.activityName}" }
                .sortedBy { it.label.lowercase() }
                .toList()

            cachedApps = apps
            mainHandler.post { callback(apps) }
        }
    }

    fun invalidate() {
        cachedApps = null
    }
}
