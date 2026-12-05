package com.hawaiipl.launcher

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class LauncherPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private var cachedCategoryMap: JSONObject? = null
    private var cachedCustomCategories: MutableList<String>? = null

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

    fun getAllCategories(): List<String> {
        return DEFAULT_CATEGORIES + getCustomCategories()
    }

    fun getCustomCategories(): List<String> {
        cachedCustomCategories?.let { return it.toList() }
        val list = mutableListOf<String>()
        val raw = prefs.getString(KEY_CUSTOM_CATEGORIES, "[]") ?: "[]"
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val item = arr.optString(i, "").trim()
                if (item.isNotEmpty()) list.add(item)
            }
        } catch (_: Exception) {
        }
        cachedCustomCategories = list
        return list.toList()
    }

    fun addCustomCategory(name: String): String? {
        val cleaned = name.trim()
        if (cleaned.isEmpty()) return null
        val existing = getAllCategories().firstOrNull { it.equals(cleaned, ignoreCase = true) }
        if (existing != null) return existing
        val custom = getCustomCategories().toMutableList()
        custom.add(cleaned)
        cachedCustomCategories = custom
        val arr = JSONArray()
        custom.forEach { arr.put(it) }
        prefs.edit().putString(KEY_CUSTOM_CATEGORIES, arr.toString()).apply()
        return cleaned
    }

    fun getEffectiveCategory(app: AppEntry): String? {
        val map = getCategoryMap()
        if (map.has(app.packageName)) {
            val overrideValue = map.optString(app.packageName, "")
            return overrideValue.ifBlank { null }
        }
        return app.suggestedCategory
    }

    fun setCategoryOverride(packageName: String, category: String?) {
        val map = getCategoryMap()
        map.put(packageName, category?.trim().orEmpty())
        prefs.edit().putString(KEY_APP_CATEGORIES, map.toString()).apply()
    }

    private fun getCategoryMap(): JSONObject {
        cachedCategoryMap?.let { return it }
        val raw = prefs.getString(KEY_APP_CATEGORIES, "{}") ?: "{}"
        val obj = try {
            JSONObject(raw)
        } catch (_: Exception) {
            JSONObject()
        }
        cachedCategoryMap = obj
        return obj
    }

    companion object {
        private const val PREFS_NAME = "hawaiipl_launcher_prefs"
        private const val KEY_ICON_SIZE_DP = "icon_size_dp"
        private const val KEY_GRID_COLUMNS = "grid_columns"
        private const val KEY_SORT_ORDER = "sort_order"
        private const val KEY_PINNED = "pinned_packages"
        private const val KEY_COUNT_PREFIX = "count_"
        private const val KEY_APP_CATEGORIES = "app_categories_json"
        private const val KEY_CUSTOM_CATEGORIES = "custom_categories_json"
        const val SORT_ALPHA = "alpha"
        const val SORT_MOST_USED = "most_used"
        const val MAX_DOCK_ITEMS = 5
        const val CAT_GAMES = "Games"
        const val CAT_SOCIAL = "Social"
        const val CAT_PRODUCTIVITY = "Productivity"
        val DEFAULT_CATEGORIES = listOf(CAT_GAMES, CAT_SOCIAL, CAT_PRODUCTIVITY)
    }
}
