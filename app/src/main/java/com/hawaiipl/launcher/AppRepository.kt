package com.hawaiipl.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.Executors

object AppRepository {
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            r.run()
        }, "hawaiipl-repo").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    @Volatile
    private var cachedApps: List<AppEntry>? = null

    @Volatile
    private var shortcutInfoMap: Map<String, ShortcutInfo> = emptyMap()

    @Volatile
    private var reloadPending: Boolean = false

    private var isLoading: Boolean = false
    private val pendingCallbacks = mutableListOf<(List<AppEntry>) -> Unit>()

    fun getShortcutInfo(shortcutKey: String): ShortcutInfo? = shortcutInfoMap[shortcutKey]

    fun loadApps(context: Context, forceReload: Boolean = false, callback: (List<AppEntry>) -> Unit) {
        val existing = cachedApps
        if (!forceReload && !reloadPending && existing != null) {
            callback(existing)
            return
        }

        val shouldStart: Boolean
        synchronized(lock) {
            pendingCallbacks.add(callback)
            if (isLoading && !forceReload) {
                shouldStart = false
            } else {
                isLoading = true
                reloadPending = false
                shouldStart = true
            }
        }
        if (!shouldStart) return

        val appContext = context.applicationContext
        val selfPkg = appContext.packageName

        executor.execute {
            var finalList: List<AppEntry> = cachedApps ?: emptyList()
            try {
                val launcherApps = appContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                val user = Process.myUserHandle()
                val entries = mutableListOf<AppEntry>()
                val newShortcutMap = HashMap<String, ShortcutInfo>()

                if (launcherApps != null) {
                    val activities = try {
                        launcherApps.getActivityList(null, user)
                    } catch (_: Exception) {
                        emptyList()
                    }
                    for (info in activities) {
                        val comp = info.componentName
                        if (comp.packageName == selfPkg) continue
                        val suggested = when (info.applicationInfo?.category) {
                            ApplicationInfo.CATEGORY_GAME -> LauncherPrefs.CAT_GAMES
                            ApplicationInfo.CATEGORY_SOCIAL -> LauncherPrefs.CAT_SOCIAL
                            ApplicationInfo.CATEGORY_PRODUCTIVITY -> LauncherPrefs.CAT_PRODUCTIVITY
                            else -> null
                        }
                        val label = info.label?.toString()?.trim().orEmpty().ifEmpty { comp.packageName }
                        entries.add(
                            AppEntry(
                                packageName = comp.packageName,
                                activityName = comp.className,
                                label = label,
                                suggestedCategory = suggested
                            )
                        )
                    }
                } else {
                    val pm = appContext.packageManager
                    val queryIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.queryIntentActivities(queryIntent, PackageManager.ResolveInfoFlags.of(0))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.queryIntentActivities(queryIntent, 0)
                    }
                    for (info in resolved) {
                        val ai = info.activityInfo ?: continue
                        if (ai.packageName == selfPkg) continue
                        val suggested = when (ai.applicationInfo?.category) {
                            ApplicationInfo.CATEGORY_GAME -> LauncherPrefs.CAT_GAMES
                            ApplicationInfo.CATEGORY_SOCIAL -> LauncherPrefs.CAT_SOCIAL
                            ApplicationInfo.CATEGORY_PRODUCTIVITY -> LauncherPrefs.CAT_PRODUCTIVITY
                            else -> null
                        }
                        entries.add(
                            AppEntry(
                                packageName = ai.packageName,
                                activityName = ai.name,
                                label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { ai.packageName },
                                suggestedCategory = suggested
                            )
                        )
                    }
                }

                if (launcherApps != null && launcherApps.hasShortcutHostPermission()) {
                    val query = LauncherApps.ShortcutQuery().apply {
                        setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
                    }
                    val pinnedShortcuts = try {
                        launcherApps.getShortcuts(query, user) ?: emptyList()
                    } catch (_: Exception) {
                        emptyList()
                    }
                    for (sc in pinnedShortcuts) {
                        val scPkg = sc.`package`
                        if (scPkg == selfPkg || !sc.isEnabled) continue
                        val key = AppEntry.shortcutKey(scPkg, sc.id)
                        newShortcutMap[key] = sc
                        val label = (sc.shortLabel ?: sc.longLabel)?.toString()?.trim().orEmpty()
                            .ifEmpty { sc.id }
                        entries.add(
                            AppEntry(
                                packageName = key,
                                activityName = "",
                                label = label,
                                suggestedCategory = null,
                                isPinnedShortcut = true,
                                shortcutPkg = scPkg,
                                shortcutId = sc.id
                            )
                        )
                    }
                }

                finalList = entries
                    .distinctBy { "${it.packageName}/${it.activityName}" }
                    .sortedBy { it.label.lowercase() }

                shortcutInfoMap = newShortcutMap
                cachedApps = finalList
            } catch (_: Throwable) {
            } finally {
                val callbacksToRun: List<(List<AppEntry>) -> Unit>
                synchronized(lock) {
                    callbacksToRun = pendingCallbacks.toList()
                    pendingCallbacks.clear()
                    isLoading = false
                }
                val delivered = finalList
                mainHandler.post {
                    for (cb in callbacksToRun) {
                        cb(delivered)
                    }
                }
            }
        }
    }

    fun unpinShortcut(context: Context, shortcutPkg: String, shortcutId: String): Boolean {
        val launcherApps = context.applicationContext
            .getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps ?: return false
        if (!launcherApps.hasShortcutHostPermission()) return false
        val user = Process.myUserHandle()
        return try {
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(shortcutPkg)
                setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            }
            val current = launcherApps.getShortcuts(query, user) ?: emptyList()
            val remaining = current.map { it.id }.filter { it != shortcutId }
            launcherApps.pinShortcuts(shortcutPkg, remaining, user)
            IconCache.evict(AppEntry.shortcutKey(shortcutPkg, shortcutId))
            invalidate()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun consumeReloadFlag(): Boolean {
        val wasPending = reloadPending
        reloadPending = false
        return wasPending
    }

    fun invalidate() {
        cachedApps = null
        reloadPending = true
    }
}
