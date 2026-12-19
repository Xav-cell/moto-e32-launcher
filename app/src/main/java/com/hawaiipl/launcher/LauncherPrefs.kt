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
    private var cachedWebShortcuts: MutableList<WebShortcut>? = null
    private var cachedKeepRunning: MutableList<String>? = null
    private var cachedPaused: Set<String>? = null

    fun invalidateCache() {
        cachedCategoryMap = null
        cachedCustomCategories = null
        cachedWebShortcuts = null
        cachedKeepRunning = null
        cachedPaused = null
    }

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

    fun removePinned(packageName: String) {
        val list = getPinnedPackages().toMutableList()
        if (list.remove(packageName)) {
            prefs.edit().putString(KEY_PINNED, list.joinToString(",")).apply()
        }
    }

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

    fun getHiddenPackages(): Set<String> {
        val raw = prefs.getString(KEY_HIDDEN, "") ?: ""
        if (raw.isBlank()) return emptySet()
        return raw.split(",").filter { it.isNotBlank() }.toSet()
    }

    fun isHidden(packageName: String): Boolean = getHiddenPackages().contains(packageName)

    fun setHidden(packageName: String, hidden: Boolean) {
        val set = getHiddenPackages().toMutableSet()
        if (hidden) set.add(packageName) else set.remove(packageName)
        prefs.edit().putString(KEY_HIDDEN, set.sorted().joinToString(",")).apply()
    }

    fun toggleHidden(packageName: String): Boolean {
        val nowHidden = !isHidden(packageName)
        setHidden(packageName, nowHidden)
        return nowHidden
    }

    fun getPausedPackages(): Set<String> {
        cachedPaused?.let { return it }
        val raw = prefs.getString(KEY_PAUSED, "") ?: ""
        val set = if (raw.isBlank()) emptySet() else raw.split(",").filter { it.isNotBlank() }.toSet()
        cachedPaused = set
        return set
    }

    fun isPaused(packageName: String): Boolean = packageName in getPausedPackages()

    fun setPaused(packageName: String, paused: Boolean) {
        val set = getPausedPackages().toMutableSet()
        if (paused) set.add(packageName) else set.remove(packageName)
        cachedPaused = set.toSet()
        prefs.edit().putString(KEY_PAUSED, set.sorted().joinToString(",")).apply()
    }

    fun togglePaused(packageName: String): Boolean {
        val nowPaused = !isPaused(packageName)
        setPaused(packageName, nowPaused)
        return nowPaused
    }

    fun getKeepRunningPackages(): List<String> {
        cachedKeepRunning?.let { return it.toList() }
        if (!prefs.contains(KEY_KEEP_RUNNING)) {
            val seeded = DEFAULT_KEEP_RUNNING.toMutableList()
            saveKeepRunningPackages(seeded)
            return seeded.toList()
        }
        val list = mutableListOf<String>()
        val raw = prefs.getString(KEY_KEEP_RUNNING, "[]") ?: "[]"
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val pkg = arr.optString(i, "").trim()
                if (pkg.isNotEmpty() && pkg !in list) list.add(pkg)
            }
        } catch (_: Exception) {
        }
        cachedKeepRunning = list
        return list.toList()
    }

    fun addKeepRunningPackage(packageName: String) {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return
        val list = getKeepRunningPackages().toMutableList()
        if (pkg !in list) {
            list.add(pkg)
            saveKeepRunningPackages(list)
        }
    }

    fun removeKeepRunningPackage(packageName: String) {
        val list = getKeepRunningPackages().toMutableList()
        if (list.remove(packageName)) {
            saveKeepRunningPackages(list)
        }
    }

    private fun saveKeepRunningPackages(list: MutableList<String>) {
        cachedKeepRunning = list
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        prefs.edit().putString(KEY_KEEP_RUNNING, arr.toString()).apply()
    }

    fun getLaunchCount(packageName: String): Int =
        prefs.getInt(KEY_COUNT_PREFIX + packageName, 0)

    fun incrementLaunchCount(packageName: String) {
        val current = getLaunchCount(packageName)
        prefs.edit().putInt(KEY_COUNT_PREFIX + packageName, current + 1).apply()
    }

    fun getAllCategories(): List<String> = DEFAULT_CATEGORIES + getCustomCategories()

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

    fun getWebShortcuts(): List<WebShortcut> {
        cachedWebShortcuts?.let { return it.toList() }
        val list = mutableListOf<WebShortcut>()
        val raw = prefs.getString(KEY_WEB_SHORTCUTS, "[]") ?: "[]"
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").trim()
                val url = o.optString("url", "").trim()
                val label = o.optString("label", "").trim()
                val enableJs = o.optBoolean("enableJs", false)
                if (id.isNotEmpty() && url.isNotEmpty() && label.isNotEmpty()) {
                    list.add(WebShortcut(id, url, label, enableJs))
                }
            }
        } catch (_: Exception) {
        }
        cachedWebShortcuts = list
        return list.toList()
    }

    fun addWebShortcut(shortcut: WebShortcut) {
        val list = getWebShortcuts().toMutableList()
        list.add(shortcut)
        saveWebShortcuts(list)
    }

    fun deleteWebShortcut(id: String) {
        val list = getWebShortcuts().toMutableList()
        if (list.removeAll { it.id == id }) {
            saveWebShortcuts(list)
        }
        val syntheticPkg = "${WebShortcut.WEB_PREFIX}$id"
        removePinned(syntheticPkg)
        setHidden(syntheticPkg, false)
    }

    private fun saveWebShortcuts(list: MutableList<WebShortcut>) {
        cachedWebShortcuts = list
        val arr = JSONArray()
        for (s in list) {
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("url", s.url)
                put("label", s.label)
                put("enableJs", s.enableJs)
            })
        }
        prefs.edit().putString(KEY_WEB_SHORTCUTS, arr.toString()).apply()
    }

    fun exportToJson(): String {
        val root = JSONObject()
        root.put("schemaVersion", BACKUP_SCHEMA_VERSION)
        root.put("iconSizeDp", iconSizeDp)
        root.put("gridColumns", gridColumns)
        root.put("sortOrder", sortOrder)
        root.put("pinnedPackages", JSONArray(getPinnedPackages()))
        root.put("hiddenPackages", JSONArray(getHiddenPackages().sorted()))
        root.put("pausedPackages", JSONArray(getPausedPackages().sorted()))
        root.put("customCategories", JSONArray(getCustomCategories()))
        root.put("appCategories", JSONObject(getCategoryMap().toString()))
        root.put("keepRunningPackages", JSONArray(getKeepRunningPackages()))
        val webArr = JSONArray()
        for (s in getWebShortcuts()) {
            webArr.put(JSONObject().apply {
                put("id", s.id)
                put("url", s.url)
                put("label", s.label)
                put("enableJs", s.enableJs)
            })
        }
        root.put("webShortcuts", webArr)
        return root.toString(2)
    }

    fun importFromJson(raw: String): String? {
        val root = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return "Invalid JSON file"
        }

        val version = root.optInt("schemaVersion", -1)
        if (version != BACKUP_SCHEMA_VERSION) {
            return "Unsupported backup version (expected $BACKUP_SCHEMA_VERSION)"
        }

        val newIconSize = root.optInt("iconSizeDp", -1)
        if (newIconSize !in setOf(40, 48, 56)) return "Invalid iconSizeDp in backup"

        val newColumns = root.optInt("gridColumns", -1)
        if (newColumns !in setOf(1, 3, 4, 5)) return "Invalid gridColumns in backup"

        val newSort = root.optString("sortOrder", "")
        if (newSort !in setOf(SORT_ALPHA, SORT_MOST_USED)) return "Invalid sortOrder in backup"

        val pinnedArr = root.optJSONArray("pinnedPackages") ?: return "Missing pinnedPackages"
        val hiddenArr = root.optJSONArray("hiddenPackages") ?: return "Missing hiddenPackages"
        val customCatArr = root.optJSONArray("customCategories") ?: return "Missing customCategories"
        val appCatObj = root.optJSONObject("appCategories") ?: return "Missing appCategories"

        val pinnedList = mutableListOf<String>()
        for (i in 0 until pinnedArr.length()) {
            val v = pinnedArr.optString(i, "").trim()
            if (v.isNotEmpty() && v !in pinnedList && pinnedList.size < MAX_DOCK_ITEMS) {
                pinnedList.add(v)
            }
        }

        val hiddenSet = mutableSetOf<String>()
        for (i in 0 until hiddenArr.length()) {
            val v = hiddenArr.optString(i, "").trim()
            if (v.isNotEmpty()) hiddenSet.add(v)
        }

        val pausedSet = mutableSetOf<String>()
        val importedPaused = root.optJSONArray("pausedPackages")
        val hasPaused = importedPaused != null
        if (importedPaused != null) {
            for (i in 0 until importedPaused.length()) {
                val v = importedPaused.optString(i, "").trim()
                if (v.isNotEmpty()) pausedSet.add(v)
            }
        }

        val customCats = mutableListOf<String>()
        for (i in 0 until customCatArr.length()) {
            val v = customCatArr.optString(i, "").trim()
            val dupDefault = DEFAULT_CATEGORIES.any { it.equals(v, ignoreCase = true) }
            val dupCustom = customCats.any { it.equals(v, ignoreCase = true) }
            if (v.isNotEmpty() && !dupDefault && !dupCustom) customCats.add(v)
        }

        val cleanCatMap = JSONObject()
        val keys = appCatObj.keys()
        while (keys.hasNext()) {
            val k = keys.next().trim()
            val value = appCatObj.opt(k)
            if (k.isNotEmpty() && value is String) cleanCatMap.put(k, value.trim())
        }

        val keepRunningList = mutableListOf<String>()
        val importedKeepRunning = root.optJSONArray("keepRunningPackages")
        val hasKeepRunning = importedKeepRunning != null
        if (importedKeepRunning != null) {
            for (i in 0 until importedKeepRunning.length()) {
                val v = importedKeepRunning.optString(i, "").trim()
                if (v.isNotEmpty() && v !in keepRunningList) keepRunningList.add(v)
            }
        }

        val webShortcutsArr = JSONArray()
        val importedWeb = root.optJSONArray("webShortcuts")
        if (importedWeb != null) {
            for (i in 0 until importedWeb.length()) {
                val o = importedWeb.optJSONObject(i) ?: continue
                val id = o.optString("id", "").trim()
                val url = o.optString("url", "").trim()
                val label = o.optString("label", "").trim()
                val enableJs = o.optBoolean("enableJs", false)
                if (id.isNotEmpty() && url.isNotEmpty() && label.isNotEmpty()) {
                    webShortcutsArr.put(JSONObject().apply {
                        put("id", id)
                        put("url", url)
                        put("label", label)
                        put("enableJs", enableJs)
                    })
                }
            }
        }

        val editor = prefs.edit()
            .putInt(KEY_ICON_SIZE_DP, newIconSize)
            .putInt(KEY_GRID_COLUMNS, newColumns)
            .putString(KEY_SORT_ORDER, newSort)
            .putString(KEY_PINNED, pinnedList.joinToString(","))
            .putString(KEY_HIDDEN, hiddenSet.sorted().joinToString(","))
            .putString(KEY_CUSTOM_CATEGORIES, JSONArray(customCats).toString())
            .putString(KEY_APP_CATEGORIES, cleanCatMap.toString())
            .putString(KEY_WEB_SHORTCUTS, webShortcutsArr.toString())

        if (hasKeepRunning) editor.putString(KEY_KEEP_RUNNING, JSONArray(keepRunningList).toString())
        if (hasPaused) editor.putString(KEY_PAUSED, pausedSet.sorted().joinToString(","))
        editor.apply()

        invalidateCache()
        return null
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
        private const val KEY_HIDDEN = "hidden_packages"
        private const val KEY_PAUSED = "paused_packages"
        private const val KEY_KEEP_RUNNING = "keep_running_packages"
        private const val KEY_COUNT_PREFIX = "count_"
        private const val KEY_APP_CATEGORIES = "app_categories_json"
        private const val KEY_CUSTOM_CATEGORIES = "custom_categories_json"
        private const val KEY_WEB_SHORTCUTS = "web_shortcuts_json"
        const val BACKUP_SCHEMA_VERSION = 1
        const val SORT_ALPHA = "alpha"
        const val SORT_MOST_USED = "most_used"
        const val MAX_DOCK_ITEMS = 5
        const val CAT_GAMES = "Games"
        const val CAT_SOCIAL = "Social"
        const val CAT_PRODUCTIVITY = "Productivity"
        val DEFAULT_CATEGORIES = listOf(CAT_GAMES, CAT_SOCIAL, CAT_PRODUCTIVITY)
        val DEFAULT_KEEP_RUNNING = listOf("com.whatsapp", "org.telegram.messenger")
    }
}
