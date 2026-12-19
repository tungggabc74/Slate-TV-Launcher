package com.slatetv.launcher.data

import android.content.ComponentName

data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val isLeanback: Boolean,
    val isPinned: Boolean,
    val hasBanner: Boolean
) {
    val componentName: ComponentName
        get() = ComponentName(packageName, activityName)
}
