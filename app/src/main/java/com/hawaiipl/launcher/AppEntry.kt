package com.hawaiipl.launcher

data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val suggestedCategory: String? = null,
    val isWebShortcut: Boolean = false,
    val webUrl: String? = null,
    val enableJs: Boolean = false,
    val isPinnedShortcut: Boolean = false,
    val shortcutPkg: String? = null,
    val shortcutId: String? = null
) {
    companion object {
        const val SHORTCUT_PREFIX = "shortcut:"

        fun shortcutKey(shortcutPkg: String, shortcutId: String): String =
            "$SHORTCUT_PREFIX$shortcutPkg|$shortcutId"

        fun parseShortcutKey(key: String): Pair<String, String>? {
            if (!key.startsWith(SHORTCUT_PREFIX)) return null
            val rest = key.removePrefix(SHORTCUT_PREFIX)
            val sep = rest.indexOf('|')
            if (sep <= 0 || sep >= rest.length - 1) return null
            return rest.substring(0, sep) to rest.substring(sep + 1)
        }
    }
}
