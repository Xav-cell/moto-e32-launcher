package com.hawaiipl.launcher

data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val suggestedCategory: String? = null
)
