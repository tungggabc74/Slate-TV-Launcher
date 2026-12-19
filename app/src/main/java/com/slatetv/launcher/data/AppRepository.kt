package com.slatetv.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import java.text.Collator
import java.util.Locale

enum class PinResult {
    PINNED,
    UNPINNED,
    DOCK_FULL
}

data class LauncherSnapshot(
    val dockApps: List<AppEntry>,
    val gridApps: List<AppEntry>,
    val hiddenApps: List<AppEntry>
)

class AppRepository internal constructor(
    private val prefs: LauncherPrefs,
    private val discoverer: (includeSideloaded: Boolean) -> List<AppEntry>
) {
    constructor(context: Context, prefs: LauncherPrefs) : this(
        prefs = prefs,
        discoverer = SystemAppDiscoverer(context.applicationContext)::discover
    )

    private val viCollator: Collator = Collator.getInstance(VIETNAMESE_LOCALE).apply {
        strength = Collator.PRIMARY
    }

    private val labelComparator = Comparator<AppEntry> { a, b ->
        val cmp = viCollator.compare(a.label, b.label)
        if (cmp != 0) cmp else a.packageName.compareTo(b.packageName)
    }

    fun loadSnapshot(): LauncherSnapshot {
        val discovered = discoverer(prefs.showSideloaded).sortedWith(labelComparator)
        val hiddenSet = prefs.hiddenPackages

        val visibleMap = linkedMapOf<String, AppEntry>()
        val hiddenList = mutableListOf<AppEntry>()

        for (app in discovered) {
            if (app.packageName in hiddenSet) {
                hiddenList.add(app)
            } else if (app.packageName !in visibleMap) {
                visibleMap[app.packageName] = app
            }
        }

        val maxDock = prefs.gridColumns

        // First launch: auto-pin up to `gridColumns` apps to the Top Dock like tvOS
        var pinned = prefs.pinnedPackages.filter { it in visibleMap }
        if (!prefs.hasInitializedDock && visibleMap.isNotEmpty()) {
            pinned = visibleMap.keys.take(maxDock)
            prefs.pinnedPackages = pinned
            prefs.hasInitializedDock = true
        }

        // Reconcile overflow pins (e.g. after switching from 6 columns to 5 columns)
        // by demoting excess pinned items cleanly to the front of gridOrder so no ghost pins remain.
        val effectivePinned: List<String>
        var currentGridOrder = prefs.gridOrder
        if (pinned.size > maxDock) {
            effectivePinned = pinned.take(maxDock)
            val demoted = pinned.drop(maxDock)
            currentGridOrder = (demoted + currentGridOrder.filterNot { it in demoted }).distinct()
            prefs.pinnedPackages = effectivePinned
        } else {
            effectivePinned = pinned
        }

        val pinnedSet = effectivePinned.toSet()
        val dockApps = effectivePinned.mapNotNull { pkg ->
            visibleMap[pkg]?.copy(isPinned = true)
        }

        val orderIndex = currentGridOrder.withIndex().associate { (i, pkg) -> pkg to i }
        val gridComparator = Comparator<AppEntry> { a, b ->
            val ia = orderIndex[a.packageName] ?: Int.MAX_VALUE
            val ib = orderIndex[b.packageName] ?: Int.MAX_VALUE
            if (ia != ib) ia.compareTo(ib) else labelComparator.compare(a, b)
        }

        val gridApps = visibleMap.values
            .filter { it.packageName !in pinnedSet }
            .sortedWith(gridComparator)
            .map { it.copy(isPinned = false) }

        // Keep gridOrder persisted so existing tiles never shift when new apps are installed
        val resolvedGridOrder = gridApps.map { it.packageName }
        if (resolvedGridOrder != prefs.gridOrder) {
            prefs.gridOrder = resolvedGridOrder
        }

        return LauncherSnapshot(
            dockApps = dockApps,
            gridApps = gridApps,
            hiddenApps = hiddenList.sortedWith(labelComparator)
        )
    }

    fun togglePin(packageName: String): PinResult {
        val visiblePackages = discoverer(prefs.showSideloaded)
            .asSequence()
            .map { it.packageName }
            .filter { it !in prefs.hiddenPackages }
            .toSet()

        if (packageName !in visiblePackages) {
            return PinResult.UNPINNED
        }

        val maxDock = prefs.gridColumns
        val current = prefs.pinnedPackages
            .filter { it in visiblePackages }
            .take(maxDock)
            .toMutableList()

        if (packageName in current) {
            current.remove(packageName)
            prefs.pinnedPackages = current
            // Place unpinned app cleanly at the end of the grid so nothing else shifts
            val grid = prefs.gridOrder.toMutableList()
            if (packageName !in grid) {
                grid.add(packageName)
                prefs.gridOrder = grid
            }
            return PinResult.UNPINNED
        }

        if (current.size >= maxDock) {
            return PinResult.DOCK_FULL
        }

        current.add(packageName)
        prefs.pinnedPackages = current
        prefs.gridOrder = prefs.gridOrder.filterNot { it == packageName }
        return PinResult.PINNED
    }

    fun moveApp(packageName: String, isPinned: Boolean, delta: Int, currentOrder: List<String>) {
        if (delta == 0 || currentOrder.isEmpty()) return
        val list = currentOrder.distinct().toMutableList()
        val index = list.indexOf(packageName)
        if (index < 0) return
        val target = (index + delta).coerceIn(0, list.lastIndex)
        if (target == index) return
        val item = list.removeAt(index)
        list.add(target, item)
        if (isPinned) {
            prefs.pinnedPackages = list.take(prefs.gridColumns)
        } else {
            prefs.gridOrder = list
        }
    }

    fun hideApp(packageName: String) {
        if (packageName.isBlank()) return
        prefs.hiddenPackages = prefs.hiddenPackages + packageName
        if (packageName in prefs.pinnedPackages) {
            prefs.pinnedPackages = prefs.pinnedPackages.filterNot { it == packageName }
        }
        if (packageName in prefs.gridOrder) {
            prefs.gridOrder = prefs.gridOrder.filterNot { it == packageName }
        }
    }

    fun unhideApp(packageName: String) {
        if (packageName.isBlank()) return
        prefs.hiddenPackages = prefs.hiddenPackages - packageName
    }

    private class SystemAppDiscoverer(appContext: Context) {
        private val pm: PackageManager = appContext.packageManager
        private val selfPackage: String = appContext.packageName

        fun discover(includeSideloaded: Boolean): List<AppEntry> {
            val byPackage = linkedMapOf<String, AppEntry>()

            // 1. Android TV Leanback apps first (preferred activity & banner)
            val tvIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
            for (entry in querySortedEntries(tvIntent, isLeanback = true)) {
                if (entry.packageName != selfPackage && entry.packageName !in byPackage) {
                    byPackage[entry.packageName] = entry
                }
            }

            // 2. Optional standard Android launcher apps (sideloaded apps)
            if (includeSideloaded) {
                val stdIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                for (entry in querySortedEntries(stdIntent, isLeanback = false)) {
                    if (entry.packageName != selfPackage && entry.packageName !in byPackage) {
                        byPackage[entry.packageName] = entry
                    }
                }
            }

            return byPackage.values.toList()
        }

        private fun querySortedEntries(intent: Intent, isLeanback: Boolean): List<AppEntry> {
            return queryActivitiesSafe(intent)
                .mapNotNull { ri -> toAppEntryOrNull(ri, isLeanback) }
                // Deterministic tie-breaker if a package exposes multiple launcher activities:
                // prefer the activity declaring a banner, then sort by activity class name.
                .sortedWith(
                    compareByDescending<AppEntry> { it.hasBanner }
                        .thenBy { it.activityName }
                )
        }

        private fun toAppEntryOrNull(ri: ResolveInfo, isLeanback: Boolean): AppEntry? {
            val ai = ri.activityInfo ?: return null
            val pkg = ai.packageName?.takeIf { it.isNotBlank() } ?: return null
            val actName = ai.name?.takeIf { it.isNotBlank() } ?: return null
            val appInfo = ai.applicationInfo
            val label = try {
                ri.loadLabel(pm)?.toString()?.trim()
            } catch (_: Exception) {
                null
            }.takeUnless { it.isNullOrEmpty() } ?: pkg
            val hasBanner = ai.banner != 0 || (appInfo != null && appInfo.banner != 0)
            return AppEntry(
                packageName = pkg,
                activityName = actName,
                label = label,
                isLeanback = isLeanback,
                isPinned = false,
                hasBanner = hasBanner
            )
        }

        @Suppress("DEPRECATION")
        private fun queryActivitiesSafe(intent: Intent): List<ResolveInfo> {
            return try {
                pm.queryIntentActivities(intent, 0)
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    companion object {
        private val VIETNAMESE_LOCALE: Locale = Locale.forLanguageTag("vi-VN")
    }
}
