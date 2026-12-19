package com.slatetv.launcher.data

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppRepositoryAndPrefsTest {

    private class FakeSharedPreferences : SharedPreferences {
        val data = HashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = HashMap(data)
        override fun getString(key: String?, defValue: String?): String? =
            if (data.containsKey(key)) data[key] as String? else defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            if (data.containsKey(key)) (data[key] as Set<String>?)?.toMutableSet() else defValues

        override fun getInt(key: String?, defValue: Int): Int =
            if (data.containsKey(key)) data[key] as Int else defValue

        override fun getLong(key: String?, defValue: Long): Long =
            if (data.containsKey(key)) data[key] as Long else defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            if (data.containsKey(key)) data[key] as Float else defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            if (data.containsKey(key)) data[key] as Boolean else defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val edits = HashMap<String, Any?>()
            private var clearAll = false

            override fun putString(key: String, value: String?): SharedPreferences.Editor = apply { edits[key] = value }
            override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor =
                apply { edits[key] = values?.toSet() }
            override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply { edits[key] = value }
            override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply { edits[key] = value }
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply { edits[key] = value }
            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply { edits[key] = value }
            override fun remove(key: String): SharedPreferences.Editor = apply { edits[key] = REMOVED }
            override fun clear(): SharedPreferences.Editor = apply { clearAll = true }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) data.clear()
                for ((k, v) in edits) {
                    if (v === REMOVED) data.remove(k) else data[k] = v
                }
            }
        }

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        companion object {
            private val REMOVED = Any()
        }
    }

    private fun app(pkg: String, label: String, leanback: Boolean = true): AppEntry =
        AppEntry(
            packageName = pkg,
            activityName = "$pkg.MainActivity",
            label = label,
            isLeanback = leanback,
            isPinned = false,
            hasBanner = leanback
        )

    @Test
    fun prefsHandleCorruptedTypesAndBoundsGracefully() {
        val raw = FakeSharedPreferences()
        // Simulate corrupted SharedPreferences value types
        raw.data["theme"] = 999
        raw.data["grid_columns"] = "not_an_int"
        raw.data["layout_locked"] = "not_a_bool"
        raw.data["hidden_packages"] = 42

        val prefs = LauncherPrefs(raw)
        assertEquals(LauncherTheme.MIDNIGHT, prefs.theme)
        assertEquals(6, prefs.gridColumns)
        assertFalse(prefs.layoutLocked)
        assertTrue(prefs.hiddenPackages.isEmpty())

        prefs.gridColumns = 99
        assertEquals(6, prefs.gridColumns)
        prefs.gridColumns = 2
        assertEquals(5, prefs.gridColumns)

        // Language & clock customization defaults and persistence
        assertEquals(AppLanguage.VIETNAMESE, prefs.language)
        assertTrue(prefs.clockUse24Hour)
        assertFalse(prefs.clockShowSeconds)
        assertEquals(ClockSize.STANDARD, prefs.clockSize)
        assertTrue(prefs.showLunarDate)
        assertTrue(prefs.showEvents)

        prefs.language = AppLanguage.ENGLISH
        prefs.clockUse24Hour = false
        prefs.clockShowSeconds = true
        prefs.clockSize = ClockSize.LARGE
        prefs.showLunarDate = false
        prefs.showEvents = false

        assertEquals(AppLanguage.ENGLISH, prefs.language)
        assertFalse(prefs.clockUse24Hour)
        assertTrue(prefs.clockShowSeconds)
        assertEquals(ClockSize.LARGE, prefs.clockSize)
        assertFalse(prefs.showLunarDate)
        assertFalse(prefs.showEvents)
    }

    @Test
    fun repositorySortsVietnameseAlphabeticallyAndAutoPinsFirstLaunch() {
        val prefs = LauncherPrefs(FakeSharedPreferences()).apply { gridColumns = 5 }
        val apps = listOf(
            app("pkg.zalo", "Zalo TV"),
            app("pkg.dongho", "Đồng hồ"),
            app("pkg.antv", "Ăn ngon"),
            app("pkg.baotv", "Báo Mới"),
            app("pkg.youtube", "YouTube"),
            app("pkg.vtv", "VTVgo")
        )
        val repo = AppRepository(prefs) { apps }

        val snap = repo.loadSnapshot()
        // In Vietnamese collation: Ăn ngon < Báo Mới < Đồng hồ < VTVgo < YouTube < Zalo TV
        assertEquals(
            listOf("pkg.antv", "pkg.baotv", "pkg.dongho", "pkg.vtv", "pkg.youtube"),
            snap.dockApps.map { it.packageName }
        )
        assertEquals(listOf("pkg.zalo"), snap.gridApps.map { it.packageName })
    }

    @Test
    fun reducingColumnsDemotesSixthPinWithoutGhostPinInconsistency() {
        val prefs = LauncherPrefs(FakeSharedPreferences()).apply { gridColumns = 6 }
        val apps = (1..8).map { i -> app("pkg.app$i", "App $i") }
        val repo = AppRepository(prefs) { apps }

        val initial = repo.loadSnapshot()
        assertEquals(6, initial.dockApps.size)
        assertEquals(listOf("pkg.app7", "pkg.app8"), initial.gridApps.map { it.packageName })

        // Switch from 6 columns down to 5 columns
        prefs.gridColumns = 5
        val reduced = repo.loadSnapshot()
        assertEquals(listOf("pkg.app1", "pkg.app2", "pkg.app3", "pkg.app4", "pkg.app5"), reduced.dockApps.map { it.packageName })
        // Demoted pkg.app6 must appear at front of grid AND no longer remain a ghost pin in prefs
        assertEquals(listOf("pkg.app6", "pkg.app7", "pkg.app8"), reduced.gridApps.map { it.packageName })
        assertEquals(5, prefs.pinnedPackages.size)

        // Attempting to pin pkg.app6 while 5/5 slots are full must return DOCK_FULL (not UNPINNED!)
        assertEquals(PinResult.DOCK_FULL, repo.togglePin("pkg.app6"))
    }

    @Test
    fun newAppsAppendToEndWithoutShiftingExistingLayout() {
        val prefs = LauncherPrefs(FakeSharedPreferences()).apply { gridColumns = 5 }
        val mutableApps = mutableListOf(
            app("pkg.1", "TizenTube"),
            app("pkg.2", "iMedia"),
            app("pkg.3", "YouTube"),
            app("pkg.4", "VTVgo"),
            app("pkg.5", "Aptoide"),
            app("pkg.6", "VLC"),
            app("pkg.7", "Play Store")
        )
        val repo = AppRepository(prefs) { mutableApps }
        val first = repo.loadSnapshot()
        val initialGrid = first.gridApps.map { it.packageName }
        assertEquals(2, initialGrid.size)

        // Swap grid items manually
        repo.moveApp(initialGrid[1], isPinned = false, delta = -1, currentOrder = initialGrid)
        val reordered = repo.loadSnapshot().gridApps.map { it.packageName }
        assertEquals(listOf(initialGrid[1], initialGrid[0]), reordered)

        // Newly installed app named "AAA App" (alphabetically first!) must append at END, not shift existing grid!
        mutableApps.add(app("pkg.aaa", "AAA App"))
        val afterInstall = repo.loadSnapshot()
        assertEquals(first.dockApps.map { it.packageName }, afterInstall.dockApps.map { it.packageName })
        assertEquals(reordered + "pkg.aaa", afterInstall.gridApps.map { it.packageName })
    }

    @Test
    fun hideAndUnhideCleanUpPinnedAndGridState() {
        val prefs = LauncherPrefs(FakeSharedPreferences()).apply { gridColumns = 5 }
        val apps = (1..6).map { i -> app("pkg.app$i", "App $i") }
        val repo = AppRepository(prefs) { apps }
        repo.loadSnapshot()

        repo.hideApp("pkg.app1")
        val afterHide = repo.loadSnapshot()
        assertFalse(afterHide.dockApps.any { it.packageName == "pkg.app1" })
        assertEquals(listOf("pkg.app1"), afterHide.hiddenApps.map { it.packageName })

        repo.unhideApp("pkg.app1")
        val afterUnhide = repo.loadSnapshot()
        assertTrue(afterUnhide.hiddenApps.isEmpty())
        // Restored app appears at the end of grid without disturbing remaining dock pins
        assertEquals("pkg.app1", afterUnhide.gridApps.last().packageName)
    }
}
