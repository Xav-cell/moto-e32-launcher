package com.hawaiipl.launcher

data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val suggestedCategory: String? = null,
    val isWebShortcut: Boolean = false,
    val webUrl: String? = null,
    val enableJs: Boolean = false
)
