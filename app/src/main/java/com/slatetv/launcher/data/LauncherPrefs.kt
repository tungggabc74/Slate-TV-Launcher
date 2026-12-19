package com.slatetv.launcher.data

import android.content.Context
import android.content.SharedPreferences
import com.slatetv.launcher.R
import java.util.Locale

enum class LauncherTheme(
    val id: String,
    val labelRes: Int,
    val isLight: Boolean
) {
    MIDNIGHT("midnight", R.string.theme_midnight, false),
    SLATE("slate", R.string.theme_slate, false),
    AURORA("aurora", R.string.theme_aurora, false),
    LIGHT("light", R.string.theme_light, true);

    companion object {
        fun fromId(id: String?): LauncherTheme =
            entries.firstOrNull { it.id == id } ?: MIDNIGHT
    }
}

enum class AppLanguage(
    val id: String,
    val nativeName: String,
    val localeTag: String
) {
    VIETNAMESE("vi", "Tiếng Việt", "vi-VN"),
    ENGLISH("en", "English", "en-US");

    val locale: Locale
        get() = Locale.forLanguageTag(localeTag)

    companion object {
        fun fromId(id: String?): AppLanguage =
            entries.firstOrNull { it.id == id } ?: VIETNAMESE
    }
}

enum class ClockSize(
    val id: String,
    val labelRes: Int,
    val textSizeSp: Float
) {
    COMPACT("compact", R.string.clock_size_compact, 34f),
    STANDARD("standard", R.string.clock_size_standard, 44f),
    LARGE("large", R.string.clock_size_large, 54f);

    companion object {
        fun fromId(id: String?): ClockSize =
            entries.firstOrNull { it.id == id } ?: STANDARD
    }
}

class LauncherPrefs internal constructor(
    private val prefs: SharedPreferences
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    var theme: LauncherTheme
        get() = LauncherTheme.fromId(getStringSafe(KEY_THEME, LauncherTheme.MIDNIGHT.id))
        set(value) = prefs.edit().putString(KEY_THEME, value.id).apply()

    var language: AppLanguage
        get() = AppLanguage.fromId(getStringSafe(KEY_LANGUAGE, AppLanguage.VIETNAMESE.id))
        set(value) = prefs.edit().putString(KEY_LANGUAGE, value.id).apply()

    var gridColumns: Int
        get() = getIntSafe(KEY_COLUMNS, 6).coerceIn(MIN_COLUMNS, MAX_COLUMNS)
        set(value) = prefs.edit().putInt(KEY_COLUMNS, value.coerceIn(MIN_COLUMNS, MAX_COLUMNS)).apply()

    var showSideloaded: Boolean
        get() = getBooleanSafe(KEY_SHOW_SIDELOADED, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_SIDELOADED, value).apply()

    var showLabelsAlways: Boolean
        get() = getBooleanSafe(KEY_SHOW_LABELS_ALWAYS, false)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_LABELS_ALWAYS, value).apply()

    var layoutLocked: Boolean
        get() = getBooleanSafe(KEY_LAYOUT_LOCKED, false)
        set(value) = prefs.edit().putBoolean(KEY_LAYOUT_LOCKED, value).apply()

    var clockUse24Hour: Boolean
        get() = getBooleanSafe(KEY_CLOCK_24H, true)
        set(value) = prefs.edit().putBoolean(KEY_CLOCK_24H, value).apply()

    var clockShowSeconds: Boolean
        get() = getBooleanSafe(KEY_CLOCK_SECONDS, false)
        set(value) = prefs.edit().putBoolean(KEY_CLOCK_SECONDS, value).apply()

    var clockSize: ClockSize
        get() = ClockSize.fromId(getStringSafe(KEY_CLOCK_SIZE, ClockSize.STANDARD.id))
        set(value) = prefs.edit().putString(KEY_CLOCK_SIZE, value.id).apply()

    var showLunarDate: Boolean
        get() = getBooleanSafe(KEY_SHOW_LUNAR, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_LUNAR, value).apply()

    var showEvents: Boolean
        get() = getBooleanSafe(KEY_SHOW_EVENTS, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_EVENTS, value).apply()

    var pinnedPackages: List<String>
        get() = decodeList(getStringSafe(KEY_PINNED, null))
        set(value) = prefs.edit().putString(KEY_PINNED, encodeList(value)).apply()

    var hasInitializedDock: Boolean
        get() = getBooleanSafe(KEY_DOCK_INIT, false)
        set(value) = prefs.edit().putBoolean(KEY_DOCK_INIT, value).apply()

    var gridOrder: List<String>
        get() = decodeList(getStringSafe(KEY_GRID_ORDER, null))
        set(value) = prefs.edit().putString(KEY_GRID_ORDER, encodeList(value)).apply()

    var hiddenPackages: Set<String>
        get() = try {
            prefs.getStringSet(KEY_HIDDEN, emptySet())
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toSet()
                ?: emptySet()
        } catch (_: ClassCastException) {
            emptySet()
        }
        set(value) = prefs.edit().putStringSet(
            KEY_HIDDEN,
            value.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        ).apply()

    private fun getStringSafe(key: String, default: String?): String? =
        try {
            prefs.getString(key, default)
        } catch (_: ClassCastException) {
            default
        }

    private fun getIntSafe(key: String, default: Int): Int =
        try {
            prefs.getInt(key, default)
        } catch (_: ClassCastException) {
            default
        }

    private fun getBooleanSafe(key: String, default: Boolean): Boolean =
        try {
            prefs.getBoolean(key, default)
        } catch (_: ClassCastException) {
            default
        }

    private fun encodeList(list: List<String>): String =
        list.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("|")

    private fun decodeList(raw: String?): List<String> =
        if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            raw.split("|").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        }

    companion object {
        const val MIN_COLUMNS = 5
        const val MAX_COLUMNS = 6
        private const val PREFS_NAME = "slate_tv_prefs"
        private const val KEY_THEME = "theme"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_COLUMNS = "grid_columns"
        private const val KEY_SHOW_SIDELOADED = "show_sideloaded"
        private const val KEY_SHOW_LABELS_ALWAYS = "show_labels_always"
        private const val KEY_LAYOUT_LOCKED = "layout_locked"
        private const val KEY_CLOCK_24H = "clock_24h"
        private const val KEY_CLOCK_SECONDS = "clock_seconds"
        private const val KEY_CLOCK_SIZE = "clock_size"
        private const val KEY_SHOW_LUNAR = "show_lunar"
        private const val KEY_SHOW_EVENTS = "show_events"
        private const val KEY_PINNED = "pinned_packages"
        private const val KEY_DOCK_INIT = "dock_initialized"
        private const val KEY_GRID_ORDER = "grid_order"
        private const val KEY_HIDDEN = "hidden_packages"
    }
}
