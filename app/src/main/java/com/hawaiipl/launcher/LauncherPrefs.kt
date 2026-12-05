package com.hawaiipl.launcher

import android.content.Context
import android.content.SharedPreferences

class LauncherPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var iconSizeDp: Int
        get() = prefs.getInt(KEY_ICON_SIZE_DP, 48)
        set(value) = prefs.edit().putInt(KEY_ICON_SIZE_DP, value).apply()

    var gridColumns: Int
        get() = prefs.getInt(KEY_GRID_COLUMNS, 4)
        set(value) = prefs.edit().putInt(KEY_GRID_COLUMNS, value).apply()

    var sortOrder: String
        get() = prefs.getString(KEY_SORT_ORDER, SORT_ALPHA) ?: SORT_ALPHA
        set(value) = prefs.edit().putString(KEY_SORT_ORDER, value).apply()

    fun getPinnedPackages(): List<String> {
        val raw = prefs.getString(KEY_PINNED, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(",").filter { it.isNotBlank() }
    }

    fun isPinned(packageName: String): Boolean = getPinnedPackages().contains(packageName)

    fun togglePinned(packageName: String): Boolean {
        val list = getPinnedPackages().toMutableList()
        val added = if (list.contains(packageName)) {
            list.remove(packageName)
            false
        } else {
            if (list.size < MAX_DOCK_ITEMS) {
                list.add(packageName)
                true
            } else {
                false
            }
        }
        prefs.edit().putString(KEY_PINNED, list.joinToString(",")).apply()
        return added
    }

    fun getLaunchCount(packageName: String): Int =
        prefs.getInt(KEY_COUNT_PREFIX + packageName, 0)

    fun incrementLaunchCount(packageName: String) {
        val current = getLaunchCount(packageName)
        prefs.edit().putInt(KEY_COUNT_PREFIX + packageName, current + 1).apply()
    }

    companion object {
        private const val PREFS_NAME = "hawaiipl_launcher_prefs"
        private const val KEY_ICON_SIZE_DP = "icon_size_dp"
        private const val KEY_GRID_COLUMNS = "grid_columns"
        private const val KEY_SORT_ORDER = "sort_order"
        private const val KEY_PINNED = "pinned_packages"
        private const val KEY_COUNT_PREFIX = "count_"
        const val SORT_ALPHA = "alpha"
        const val SORT_MOST_USED = "most_used"
        const val MAX_DOCK_ITEMS = 5
    }
}
