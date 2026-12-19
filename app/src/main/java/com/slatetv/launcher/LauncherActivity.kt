package com.slatetv.launcher

import android.app.Activity
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.slatetv.launcher.calendar.VietnameseCalendar
import com.slatetv.launcher.data.AppEntry
import com.slatetv.launcher.data.AppLanguage
import com.slatetv.launcher.data.AppRepository
import com.slatetv.launcher.data.ClockSize
import com.slatetv.launcher.data.LauncherPrefs
import com.slatetv.launcher.data.LauncherSnapshot
import com.slatetv.launcher.data.LauncherTheme
import com.slatetv.launcher.data.PinResult
import com.slatetv.launcher.data.TileArtworkCache
import com.slatetv.launcher.ui.DrawerHandle
import com.slatetv.launcher.ui.LauncherAdapter
import com.slatetv.launcher.ui.ModalOption
import com.slatetv.launcher.ui.TvModalDialog
import java.util.Calendar

class LauncherActivity : Activity() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var repository: AppRepository
    private lateinit var artworkCache: TileArtworkCache
    private lateinit var adapter: LauncherAdapter
    private lateinit var gridLayoutManager: GridLayoutManager
    private lateinit var localizedContext: Context

    private lateinit var rootContainer: View
    private lateinit var topBar: View
    private lateinit var networkDot: View
    private lateinit var clockText: TextClock
    private lateinit var headerDivider: View
    private lateinit var gregorianText: TextView
    private lateinit var lunarText: TextView
    private lateinit var eventText: TextView
    private lateinit var hintText: TextView
    private lateinit var btnCustomize: TextView
    private lateinit var appRecycler: RecyclerView
    private lateinit var emptyText: TextView

    private var currentSnapshot: LauncherSnapshot = LauncherSnapshot(emptyList(), emptyList(), emptyList())
    private val topSnapInterpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    private var lastFocusedPackage: String? = null
    private var returningFromOtherApp: Boolean = false
    private val drawerStack = ArrayDeque<DrawerHandle>()
    private var lastRenderedDayKey: Int = -1
    private var timeTickRegistered: Boolean = false
    private var networkCallbackRegistered: Boolean = false
    private var backCallback: OnBackInvokedCallback? = null

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val pkg = intent?.data?.schemeSpecificPart
            if (!pkg.isNullOrBlank()) {
                artworkCache.evict(pkg)
            }
            reloadApps(forceRefreshArt = !pkg.isNullOrBlank())
        }
    }

    private val dateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateCalendarHeader(force = true)
        }
    }

    private val timeTickReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateCalendarHeader(force = false)
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            runOnUiThread { updateNetworkIndicator() }
        }

        override fun onLost(network: Network) {
            runOnUiThread { updateNetworkIndicator() }
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            runOnUiThread { updateNetworkIndicator() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_launcher)

        prefs = LauncherPrefs(this)
        updateLocalizedContext()
        repository = AppRepository(this, prefs)
        artworkCache = TileArtworkCache(this)

        bindViews()
        setupTopBar()
        setupRecycler()
        registerBackNavigation()
        applyThemeAndClock()
        updateCalendarHeader(force = true)
        registerPersistentReceivers()
        reloadApps(requestInitialFocus = true)
    }

    override fun onStart() {
        super.onStart()
        registerLiveNetworkCallback()
    }

    override fun onStop() {
        unregisterLiveNetworkCallback()
        super.onStop()
    }

    override fun onPause() {
        unregisterTimeTickReceiver()
        super.onPause()
        returningFromOtherApp = true
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        returningFromOtherApp = true
    }

    override fun onResume() {
        super.onResume()
        registerTimeTickReceiver()
        updateNetworkIndicator()
        updateCalendarHeader(force = false)
        val changed = reloadApps(requestInitialFocus = false)
        if (returningFromOtherApp || changed) {
            returningFromOtherApp = false
            restoreLastTileFocus()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::artworkCache.isInitialized) {
            artworkCache.trimMemory(level)
        }
    }

    override fun onDestroy() {
        dismissAllDrawers()
        unregisterTimeTickReceiver()
        unregisterLiveNetworkCallback()
        unregisterBackNavigation()
        try {
            unregisterReceiver(packageReceiver)
        } catch (_: Exception) {
        }
        try {
            unregisterReceiver(dateReceiver)
        } catch (_: Exception) {
        }
        if (::artworkCache.isInitialized) {
            artworkCache.shutdown()
        }
        super.onDestroy()
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            openRootSettingsDrawer()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        snapToTopAnchor()
    }

    private fun updateLocalizedContext() {
        val cfg = Configuration(resources.configuration)
        cfg.setLocale(prefs.language.locale)
        localizedContext = createConfigurationContext(cfg)
    }

    private fun str(resId: Int, vararg args: Any): String {
        return if (args.isEmpty()) {
            localizedContext.getString(resId)
        } else {
            localizedContext.getString(resId, *args)
        }
    }

    private fun registerBackNavigation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val cb = OnBackInvokedCallback { snapToTopAnchor() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                cb
            )
            backCallback = cb
        }
    }

    private fun unregisterBackNavigation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
            backCallback = null
        }
    }

    private fun bindViews() {
        rootContainer = findViewById(R.id.rootContainer)
        topBar = findViewById(R.id.topBar)
        networkDot = findViewById(R.id.networkDot)
        clockText = findViewById(R.id.clockText)
        headerDivider = findViewById(R.id.headerDivider)
        gregorianText = findViewById(R.id.gregorianText)
        lunarText = findViewById(R.id.lunarText)
        eventText = findViewById(R.id.eventText)
        hintText = findViewById(R.id.hintText)
        btnCustomize = findViewById(R.id.btnCustomize)
        appRecycler = findViewById(R.id.appRecycler)
        emptyText = findViewById(R.id.emptyText)
    }

    private fun setupTopBar() {
        styleHeaderPill(btnCustomize)
        btnCustomize.setOnClickListener { openRootSettingsDrawer() }
    }

    private fun styleHeaderPill(pill: TextView) {
        pill.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                snapToTopAnchor()
            }
            val isLight = prefs.theme.isLight
            (v as TextView).setTextColor(
                when {
                    hasFocus -> 0xFF14171F.toInt()
                    !isLight -> 0xE6FFFFFF.toInt()
                    else -> 0xE6151821.toInt()
                }
            )
            v.animate()
                .scaleX(if (hasFocus) 1.06f else 1.0f)
                .scaleY(if (hasFocus) 1.06f else 1.0f)
                .setDuration(120L)
                .start()
        }
    }

    private fun setupRecycler() {
        adapter = LauncherAdapter(
            artworkCache = artworkCache,
            onLaunch = ::launchApp,
            onLongAction = ::showAppActionsDrawer,
            onTileFocused = { app, isInDock ->
                lastFocusedPackage = app.packageName
                if (isInDock) {
                    snapToTopAnchor()
                }
            }
        )
        gridLayoutManager = GridLayoutManager(this, prefs.gridColumns).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int {
                    return if (position in 0 until adapter.itemCount &&
                        adapter.getItemViewType(position) == LauncherAdapter.TYPE_DOCK
                    ) {
                        prefs.gridColumns
                    } else {
                        1
                    }
                }
            }
        }
        appRecycler.layoutManager = gridLayoutManager
        appRecycler.adapter = adapter
        appRecycler.itemAnimator = null
        appRecycler.setHasFixedSize(false)
        appRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                syncTopBarScrollState()
            }
        })
    }

    private fun syncTopBarScrollState() {
        val offset = appRecycler.computeVerticalScrollOffset()
        val fadeDistance = (topBar.height.takeIf { it > 0 } ?: 96).toFloat() * 0.7f
        val alpha = (1f - offset / fadeDistance).coerceIn(0f, 1f)
        topBar.alpha = alpha
        val interactive = alpha > 0.15f
        btnCustomize.isClickable = interactive
        btnCustomize.isFocusable = interactive
    }

    private fun snapToTopAnchor() {
        appRecycler.post {
            val offset = appRecycler.computeVerticalScrollOffset()
            if (offset <= 0) {
                syncTopBarScrollState()
                return@post
            }
            appRecycler.stopScroll()
            val durationMs = (200 + offset / 4).coerceIn(200, 320)
            appRecycler.smoothScrollBy(0, -offset, topSnapInterpolator, durationMs)
        }
    }

    private fun applyThemeAndClock() {
        val theme = prefs.theme
        val bgRes = when (theme) {
            LauncherTheme.MIDNIGHT -> R.drawable.bg_tvos_midnight
            LauncherTheme.SLATE -> R.drawable.bg_tvos_slate
            LauncherTheme.AURORA -> R.drawable.bg_tvos_aurora
            LauncherTheme.LIGHT -> R.drawable.bg_tvos_light
        }
        rootContainer.setBackgroundResource(bgRes)

        val isLight = theme.isLight
        clockText.setTextColor(if (isLight) 0xF2151821.toInt() else 0xF5FFFFFF.toInt())
        headerDivider.setBackgroundColor(if (isLight) 0x2E151821 else 0x33FFFFFF)
        gregorianText.setTextColor(if (isLight) 0xEB151821.toInt() else 0xF0FFFFFF.toInt())
        lunarText.setTextColor(if (isLight) 0xB8151821.toInt() else 0xCCFFFFFF.toInt())
        hintText.setTextColor(if (isLight) 0x73151821.toInt() else 0x66FFFFFF.toInt())
        hintText.text = str(
            if (prefs.layoutLocked) R.string.hint_layout_locked else R.string.hint_long_press
        )
        btnCustomize.text = str(R.string.action_launcher_settings)
        emptyText.text = str(R.string.empty_apps)
        emptyText.setTextColor(if (isLight) 0x80151821.toInt() else 0x80FFFFFF.toInt())

        val pillBg = if (isLight) R.drawable.bg_pill_button_light else R.drawable.bg_pill_button_dark
        btnCustomize.setBackgroundResource(pillBg)
        btnCustomize.setTextColor(
            when {
                btnCustomize.hasFocus() -> 0xFF14171F.toInt()
                isLight -> 0xE6151821.toInt()
                else -> 0xE6FFFFFF.toInt()
            }
        )

        applyClockFormatAndSize()
        updateCalendarHeader(force = true)
    }

    private fun applyClockFormatAndSize() {
        val pattern = when {
            prefs.clockUse24Hour && prefs.clockShowSeconds -> "HH:mm:ss"
            prefs.clockUse24Hour -> "HH:mm"
            prefs.clockShowSeconds -> "h:mm:ss a"
            else -> "h:mm a"
        }
        clockText.format24Hour = pattern
        clockText.format12Hour = pattern
        clockText.setTextSize(TypedValue.COMPLEX_UNIT_SP, prefs.clockSize.textSizeSp)

        val density = resources.displayMetrics.density
        val dividerHeightDp = when (prefs.clockSize) {
            ClockSize.COMPACT -> 44f
            ClockSize.STANDARD -> 52f
            ClockSize.LARGE -> 60f
        }
        val lp = headerDivider.layoutParams
        lp.height = (dividerHeightDp * density).toInt()
        headerDivider.layoutParams = lp
    }

    private fun updateCalendarHeader(force: Boolean) {
        val now = Calendar.getInstance()
        val dayKey = now.get(Calendar.YEAR) * 1000 + now.get(Calendar.DAY_OF_YEAR)
        if (!force && dayKey == lastRenderedDayKey) {
            return
        }
        lastRenderedDayKey = dayKey

        val isEnglish = prefs.language == AppLanguage.ENGLISH
        val info = VietnameseCalendar.getDisplayInfo(now, isEnglish = isEnglish)
        val isLight = prefs.theme.isLight

        gregorianText.text = info.gregorianLine
        lunarText.text = info.lunarLine
        lunarText.visibility = if (prefs.showLunarDate) View.VISIBLE else View.GONE

        eventText.text = info.eventLine
        eventText.visibility = if (prefs.showEvents) View.VISIBLE else View.GONE
        eventText.setTextColor(
            when {
                info.hasTodayEvent && isLight -> 0xFFB85D00.toInt()
                info.hasTodayEvent && !isLight -> 0xFFFFD166.toInt()
                isLight -> 0x8C151821.toInt()
                else -> 0x99FFFFFF.toInt()
            }
        )
    }

    private fun reloadApps(
        requestInitialFocus: Boolean = false,
        forceRefreshArt: Boolean = false
    ): Boolean {
        val snapshot = repository.loadSnapshot()
        currentSnapshot = snapshot

        val cols = prefs.gridColumns
        if (gridLayoutManager.spanCount != cols) {
            gridLayoutManager.spanCount = cols
        }

        val changed = adapter.submit(
            dock = snapshot.dockApps,
            grid = snapshot.gridApps,
            columns = cols,
            isLightTheme = prefs.theme.isLight,
            showLabelsAlways = prefs.showLabelsAlways,
            forceRefreshArt = forceRefreshArt
        )

        val isEmpty = snapshot.dockApps.isEmpty() && snapshot.gridApps.isEmpty()
        emptyText.visibility = if (isEmpty) View.VISIBLE else View.GONE

        if (changed) {
            appRecycler.post { syncTopBarScrollState() }
        }
        if (requestInitialFocus && !isEmpty) {
            restoreLastTileFocus()
        }
        return changed
    }

    private fun restoreLastTileFocus() {
        appRecycler.post {
            val targetPkg = lastFocusedPackage
            if (targetPkg != null) {
                val attached = findTileViewByPackage(targetPkg)
                if (attached != null) {
                    attached.requestFocus()
                    return@post
                }
                val adapterPos = adapter.findAdapterPositionForPackage(targetPkg)
                if (adapterPos != RecyclerView.NO_POSITION) {
                    gridLayoutManager.scrollToPosition(adapterPos)
                    appRecycler.post {
                        syncTopBarScrollState()
                        findTileViewByPackage(targetPkg)?.requestFocus()
                    }
                    return@post
                }
            }
            val firstChild = appRecycler.getChildAt(0)
            val dockContainer = firstChild?.findViewById<ViewGroup>(R.id.dockShelfContainer)
            if (dockContainer != null && dockContainer.childCount > 0) {
                dockContainer.getChildAt(0)?.requestFocus()
            } else {
                firstChild?.requestFocus()
            }
        }
    }

    private fun findTileViewByPackage(packageName: String): View? {
        for (i in 0 until appRecycler.childCount) {
            val child = appRecycler.getChildAt(i) ?: continue
            if (child.tag == packageName) return child
            val dockContainer = child.findViewById<ViewGroup>(R.id.dockShelfContainer)
            if (dockContainer != null) {
                for (j in 0 until dockContainer.childCount) {
                    val slot = dockContainer.getChildAt(j)
                    if (slot?.tag == packageName) return slot
                }
            }
        }
        return null
    }

    private fun launchApp(app: AppEntry) {
        lastFocusedPackage = app.packageName
        try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(
                    if (app.isLeanback) Intent.CATEGORY_LEANBACK_LAUNCHER
                    else Intent.CATEGORY_LAUNCHER
                )
                component = app.componentName
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            }
            startActivity(intent)
        } catch (_: Exception) {
            val fallback = try {
                packageManager.getLeanbackLaunchIntentForPackage(app.packageName)
                    ?: packageManager.getLaunchIntentForPackage(app.packageName)
            } catch (_: Exception) {
                null
            }
            if (fallback != null) {
                try {
                    fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(fallback)
                } catch (_: Exception) {
                    Toast.makeText(this, str(R.string.toast_unable_open_app, app.label), Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(this, str(R.string.toast_unable_open_app, app.label), Toast.LENGTH_SHORT).show()
            }
        }
    }

    // --- Two-Window Stacked Android TV Settings Drawer Navigation ---

    private fun pushDrawer(
        title: String,
        subtitle: String? = null,
        footer: String? = null,
        initialFocusIndex: Int = 0,
        options: List<ModalOption>,
        onPopToParent: (() -> Unit)? = null
    ): DrawerHandle? {
        val parent = drawerStack.lastOrNull()
        val isSubPanel = parent != null
        parent?.setReceded(true)

        var created: DrawerHandle? = null
        created = TvModalDialog.show(
            context = this,
            title = title,
            subtitle = subtitle,
            footer = footer,
            isLightTheme = prefs.theme.isLight,
            initialFocusIndex = initialFocusIndex,
            isSubPanel = isSubPanel,
            options = options,
            onDismiss = {
                if (created != null) {
                    drawerStack.remove(created)
                }
                val newTop = drawerStack.lastOrNull()
                if (newTop != null && !isFinishing && !isDestroyed) {
                    newTop.setReceded(false)
                    onPopToParent?.invoke()
                }
            }
        )
        if (created != null) {
            drawerStack.addLast(created)
        } else {
            parent?.setReceded(false)
        }
        return created
    }

    private fun dismissAllDrawers() {
        val snapshot = drawerStack.toList().asReversed()
        drawerStack.clear()
        for (handle in snapshot) {
            try {
                if (handle.dialog.isShowing) {
                    handle.dialog.dismiss()
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun openRootSettingsDrawer() {
        dismissAllDrawers()
        var rootHandle: DrawerHandle? = null

        fun buildRootOptions(): List<ModalOption> {
            val hiddenCount = currentSnapshot.hiddenApps.size
            val clockSizeLabel = str(prefs.clockSize.labelRes)
            val clockSummary = str(
                if (prefs.clockUse24Hour) R.string.clock_summary_24h else R.string.clock_summary_12h,
                clockSizeLabel
            )

            val list = mutableListOf(
                ModalOption(
                    label = str(R.string.setting_manage_dock),
                    value = str(R.string.setting_manage_dock_value, currentSnapshot.dockApps.size, prefs.gridColumns),
                    hasSubmenu = true,
                    onClick = {
                        openManageDockSubPanel(onChanged = {
                            rootHandle?.update(
                                title = str(R.string.settings_title),
                                subtitle = str(R.string.settings_subtitle),
                                footer = formatMemorySummary(),
                                isLightTheme = prefs.theme.isLight,
                                focusIndex = 0,
                                options = buildRootOptions()
                            )
                        })
                    }
                ),
                ModalOption(
                    label = str(R.string.setting_lock_layout),
                    value = str(if (prefs.layoutLocked) R.string.state_locked else R.string.state_unlocked),
                    hasSubmenu = true,
                    onClick = {
                        openChoiceSubPanel(
                            title = str(R.string.setting_lock_layout),
                            selectedIndex = if (prefs.layoutLocked) 0 else 1,
                            choices = listOf(
                                str(R.string.state_locked) to {
                                    prefs.layoutLocked = true
                                    applyThemeAndClock()
                                },
                                str(R.string.state_unlocked) to {
                                    prefs.layoutLocked = false
                                    applyThemeAndClock()
                                }
                            ),
                            onRefreshParent = {
                                rootHandle?.update(
                                    title = str(R.string.settings_title),
                                    subtitle = str(R.string.settings_subtitle),
                                    footer = formatMemorySummary(),
                                    isLightTheme = prefs.theme.isLight,
                                    focusIndex = 1,
                                    options = buildRootOptions()
                                )
                            }
                        )
                    }
                ),
                ModalOption(
                    label = str(R.string.setting_appearance),
                    value = str(prefs.theme.labelRes),
                    hasSubmenu = true,
                    onClick = {
                        val themes = LauncherTheme.entries
                        openChoiceSubPanel(
                            title = str(R.string.setting_appearance),
                            selectedIndex = themes.indexOf(prefs.theme),
                            choices = themes.map { theme ->
                                str(theme.labelRes) to {
                                    prefs.theme = theme
                                    applyThemeAndClock()
                                    reloadApps()
                                }
                            },
                            onRefreshParent = {
                                rootHandle?.update(
                                    title = str(R.string.settings_title),
                                    subtitle = str(R.string.settings_subtitle),
                                    footer = formatMemorySummary(),
                                    isLightTheme = prefs.theme.isLight,
                                    focusIndex = 2,
                                    options = buildRootOptions()
                                )
                            }
                        )
                    }
                ),
                ModalOption(
                    label = str(R.string.setting_clock_calendar),
                    value = clockSummary,
                    hasSubmenu = true,
                    onClick = {
                        openClockSettingsSubPanel(onChanged = {
                            rootHandle?.update(
                                title = str(R.string.settings_title),
                                subtitle = str(R.string.settings_subtitle),
                                footer = formatMemorySummary(),
                                isLightTheme = prefs.theme.isLight,
                                focusIndex = 3,
                                options = buildRootOptions()
                            )
                        })
                    }
                ),
                ModalOption(
                    label = str(R.string.setting_grid_columns),
                    value = str(R.string.setting_grid_columns_value, prefs.gridColumns),
                    hasSubmenu = true,
                    onClick = {
                        openChoiceSubPanel(
                            title = str(R.string.setting_grid_columns),
                            selectedIndex = if (prefs.gridColumns == 5) 0 else 1,
                            choices = listOf(
                                str(R.string.setting_grid_columns_value, 5) to {
                                    prefs.gridColumns = 5
                                    reloadApps()
                                },
                                str(R.string.setting_grid_columns_value, 6) to {
                                    prefs.gridColumns = 6
                                    reloadApps()
                                }
                            ),
                            onRefreshParent = {
                                rootHandle?.update(
                                    title = str(R.string.settings_title),
                                    subtitle = str(R.string.settings_subtitle),
                                    footer = formatMemorySummary(),
                                    isLightTheme = prefs.theme.isLight,
                                    focusIndex = 4,
                                    options = buildRootOptions()
                                )
                            }
                        )
                    }
                ),
                ModalOption(
                    label = str(R.string.setting_app_labels),
                    value = str(if (prefs.showLabelsAlways) R.string.state_always else R.string.state_on_focus),
                    hasSubmenu = true,
                    onClick = {
                        openChoiceSubPanel(
                            title = str(R.string.setting_app_labels),
                            selectedIndex = if (prefs.showLabelsAlways) 1 else 0,
                            choices = listOf(
                                str(R.string.state_on_focus) to {
                                    prefs.showLabelsAlways = false
                                    reloadApps()
                                },
                                str(R.string.state_always) to {
                                    prefs.showLabelsAlways = true
                                    reloadApps()
                                }
                            ),
                            onRefreshParent = {
                                rootHandle?.update(
                                    title = str(R.string.settings_title),
                                    subtitle = str(R.string.settings_subtitle),
                                    footer = formatMemorySummary(),
                                    isLightTheme = prefs.theme.isLight,
                                    focusIndex = 5,
                                    options = buildRootOptions()
                                )
                            }
                        )
                    }
                ),
                ModalOption(
                    label = str(R.string.setting_sideloaded),
                    value = str(if (prefs.showSideloaded) R.string.state_visible else R.string.state_tv_only),
                    hasSubmenu = true,
                    onClick = {
                        openChoiceSubPanel(
                            title = str(R.string.setting_sideloaded),
                            selectedIndex = if (prefs.showSideloaded) 0 else 1,
                            choices = listOf(
                                str(R.string.state_visible) to {
                                    prefs.showSideloaded = true
                                    reloadApps()
                                },
                                str(R.string.state_tv_only) to {
                                    prefs.showSideloaded = false
                                    reloadApps()
                                }
                            ),
                            onRefreshParent = {
                                rootHandle?.update(
                                    title = str(R.string.settings_title),
                                    subtitle = str(R.string.settings_subtitle),
                                    footer = formatMemorySummary(),
                                    isLightTheme = prefs.theme.isLight,
                                    focusIndex = 6,
                                    options = buildRootOptions()
                                )
                            }
                        )
                    }
                ),
                ModalOption(
                    label = str(R.string.setting_language),
                    value = prefs.language.nativeName,
                    hasSubmenu = true,
                    onClick = {
                        openLanguageSubPanel(onLanguageChanged = {
                            rootHandle?.update(
                                title = str(R.string.settings_title),
                                subtitle = str(R.string.settings_subtitle),
                                footer = formatMemorySummary(),
                                isLightTheme = prefs.theme.isLight,
                                focusIndex = 7,
                                options = buildRootOptions()
                            )
                        })
                    }
                )
            )

            if (hiddenCount > 0) {
                list.add(
                    ModalOption(
                        label = str(R.string.setting_hidden_apps),
                        value = str(R.string.setting_hidden_apps_value, hiddenCount),
                        hasSubmenu = true,
                        onClick = {
                            openHiddenAppsSubPanel(onChanged = {
                                rootHandle?.update(
                                    title = str(R.string.settings_title),
                                    subtitle = str(R.string.settings_subtitle),
                                    footer = formatMemorySummary(),
                                    isLightTheme = prefs.theme.isLight,
                                    focusIndex = 8.coerceAtMost(buildRootOptions().lastIndex),
                                    options = buildRootOptions()
                                )
                            })
                        }
                    )
                )
            }

            list.add(
                ModalOption(
                    label = str(R.string.setting_system_settings),
                    dismissOnClick = true,
                    onClick = {
                        dismissAllDrawers()
                        openSystemSettings()
                    }
                )
            )

            return list
        }

        rootHandle = pushDrawer(
            title = str(R.string.settings_title),
            subtitle = str(R.string.settings_subtitle),
            footer = formatMemorySummary(),
            initialFocusIndex = 0,
            options = buildRootOptions()
        )
    }

    private fun openChoiceSubPanel(
        title: String,
        selectedIndex: Int,
        choices: List<Pair<String, () -> Unit>>,
        onRefreshParent: () -> Unit
    ) {
        var activeIdx = selectedIndex.coerceIn(0, (choices.size - 1).coerceAtLeast(0))
        var subHandle: DrawerHandle? = null

        fun buildOptions(): List<ModalOption> = choices.mapIndexed { idx, (label, applyAction) ->
            ModalOption(
                label = label,
                isSelected = idx == activeIdx,
                onClick = {
                    activeIdx = idx
                    applyAction()
                    onRefreshParent()
                    subHandle?.update(
                        title = title,
                        subtitle = str(R.string.subpanel_back_hint),
                        isLightTheme = prefs.theme.isLight,
                        focusIndex = idx,
                        options = buildOptions()
                    )
                }
            )
        }

        subHandle = pushDrawer(
            title = title,
            subtitle = str(R.string.subpanel_back_hint),
            initialFocusIndex = activeIdx,
            options = buildOptions(),
            onPopToParent = onRefreshParent
        )
    }

    private fun openLanguageSubPanel(onLanguageChanged: () -> Unit) {
        val languages = AppLanguage.entries
        var subHandle: DrawerHandle? = null

        fun buildOptions(): List<ModalOption> = languages.mapIndexed { idx, lang ->
            ModalOption(
                label = lang.nativeName,
                isSelected = prefs.language == lang,
                onClick = {
                    prefs.language = lang
                    updateLocalizedContext()
                    applyThemeAndClock()
                    onLanguageChanged()
                    subHandle?.update(
                        title = str(R.string.setting_language),
                        subtitle = str(R.string.subpanel_back_hint),
                        isLightTheme = prefs.theme.isLight,
                        focusIndex = idx,
                        options = buildOptions()
                    )
                }
            )
        }

        subHandle = pushDrawer(
            title = str(R.string.setting_language),
            subtitle = str(R.string.subpanel_back_hint),
            initialFocusIndex = languages.indexOf(prefs.language),
            options = buildOptions(),
            onPopToParent = onLanguageChanged
        )
    }

    private fun openClockSettingsSubPanel(onChanged: () -> Unit) {
        var subHandle: DrawerHandle? = null

        fun buildClockOptions(): List<ModalOption> = listOf(
            ModalOption(
                label = str(R.string.clock_format),
                value = str(if (prefs.clockUse24Hour) R.string.clock_format_24h else R.string.clock_format_12h),
                onClick = {
                    prefs.clockUse24Hour = !prefs.clockUse24Hour
                    applyClockFormatAndSize()
                    onChanged()
                    subHandle?.update(
                        title = str(R.string.setting_clock_calendar),
                        subtitle = str(R.string.subpanel_back_hint),
                        isLightTheme = prefs.theme.isLight,
                        focusIndex = 0,
                        options = buildClockOptions()
                    )
                }
            ),
            ModalOption(
                label = str(R.string.clock_size),
                value = str(prefs.clockSize.labelRes),
                onClick = {
                    val sizes = ClockSize.entries
                    prefs.clockSize = sizes[(sizes.indexOf(prefs.clockSize) + 1) % sizes.size]
                    applyClockFormatAndSize()
                    onChanged()
                    subHandle?.update(
                        title = str(R.string.setting_clock_calendar),
                        subtitle = str(R.string.subpanel_back_hint),
                        isLightTheme = prefs.theme.isLight,
                        focusIndex = 1,
                        options = buildClockOptions()
                    )
                }
            ),
            ModalOption(
                label = str(R.string.clock_show_seconds),
                value = str(if (prefs.clockShowSeconds) R.string.state_on else R.string.state_off),
                onClick = {
                    prefs.clockShowSeconds = !prefs.clockShowSeconds
                    applyClockFormatAndSize()
                    onChanged()
                    subHandle?.update(
                        title = str(R.string.setting_clock_calendar),
                        subtitle = str(R.string.subpanel_back_hint),
                        isLightTheme = prefs.theme.isLight,
                        focusIndex = 2,
                        options = buildClockOptions()
                    )
                }
            ),
            ModalOption(
                label = str(R.string.calendar_show_lunar),
                value = str(if (prefs.showLunarDate) R.string.state_show else R.string.state_hide),
                onClick = {
                    prefs.showLunarDate = !prefs.showLunarDate
                    updateCalendarHeader(force = true)
                    onChanged()
                    subHandle?.update(
                        title = str(R.string.setting_clock_calendar),
                        subtitle = str(R.string.subpanel_back_hint),
                        isLightTheme = prefs.theme.isLight,
                        focusIndex = 3,
                        options = buildClockOptions()
                    )
                }
            ),
            ModalOption(
                label = str(R.string.calendar_show_events),
                value = str(if (prefs.showEvents) R.string.state_show else R.string.state_hide),
                onClick = {
                    prefs.showEvents = !prefs.showEvents
                    updateCalendarHeader(force = true)
                    onChanged()
                    subHandle?.update(
                        title = str(R.string.setting_clock_calendar),
                        subtitle = str(R.string.subpanel_back_hint),
                        isLightTheme = prefs.theme.isLight,
                        focusIndex = 4,
                        options = buildClockOptions()
                    )
                }
            )
        )

        subHandle = pushDrawer(
            title = str(R.string.setting_clock_calendar),
            subtitle = str(R.string.subpanel_back_hint),
            initialFocusIndex = 0,
            options = buildClockOptions(),
            onPopToParent = onChanged
        )
    }

    private fun openManageDockSubPanel(onChanged: () -> Unit) {
        var subHandle: DrawerHandle? = null

        fun buildDockOptions(): List<ModalOption> {
            val dockApps = currentSnapshot.dockApps
            val gridApps = currentSnapshot.gridApps
            val allVisible = dockApps + gridApps
            return allVisible.mapIndexed { idx, app ->
                val dockPos = dockApps.indexOfFirst { it.packageName == app.packageName }
                val pinned = dockPos >= 0
                val badge = if (pinned) {
                    str(R.string.badge_pinned_slot, dockPos + 1)
                } else {
                    str(R.string.badge_pin)
                }
                ModalOption(
                    label = app.label,
                    value = badge,
                    isSelected = pinned,
                    onClick = {
                        val result = repository.togglePin(app.packageName)
                        if (result == PinResult.DOCK_FULL) {
                            Toast.makeText(
                                this,
                                str(R.string.toast_dock_full, prefs.gridColumns, prefs.gridColumns),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        reloadApps()
                        onChanged()
                        subHandle?.update(
                            title = str(R.string.setting_manage_dock),
                            subtitle = str(R.string.manage_dock_subtitle, currentSnapshot.dockApps.size, prefs.gridColumns),
                            isLightTheme = prefs.theme.isLight,
                            focusIndex = idx,
                            options = buildDockOptions()
                        )
                    }
                )
            }
        }

        val initialOptions = buildDockOptions()
        if (initialOptions.isEmpty()) return

        subHandle = pushDrawer(
            title = str(R.string.setting_manage_dock),
            subtitle = str(R.string.manage_dock_subtitle, currentSnapshot.dockApps.size, prefs.gridColumns),
            initialFocusIndex = 0,
            options = initialOptions,
            onPopToParent = onChanged
        )
    }

    private fun openHiddenAppsSubPanel(onChanged: () -> Unit) {
        var subHandle: DrawerHandle? = null

        fun buildHiddenOptions(): List<ModalOption> = currentSnapshot.hiddenApps.map { app ->
            ModalOption(
                label = app.label,
                value = str(R.string.action_unhide),
                onClick = {
                    repository.unhideApp(app.packageName)
                    reloadApps()
                    onChanged()
                    if (currentSnapshot.hiddenApps.isNotEmpty()) {
                        subHandle?.update(
                            title = str(R.string.setting_hidden_apps),
                            subtitle = str(R.string.hidden_apps_subtitle),
                            isLightTheme = prefs.theme.isLight,
                            focusIndex = 0,
                            options = buildHiddenOptions()
                        )
                    } else {
                        subHandle?.dialog?.dismiss()
                    }
                }
            )
        }

        val initial = buildHiddenOptions()
        if (initial.isEmpty()) return

        subHandle = pushDrawer(
            title = str(R.string.setting_hidden_apps),
            subtitle = str(R.string.hidden_apps_subtitle),
            initialFocusIndex = 0,
            options = initial,
            onPopToParent = onChanged
        )
    }

    private fun showAppActionsDrawer(app: AppEntry) {
        if (prefs.layoutLocked) {
            return
        }
        dismissAllDrawers()

        val list = if (app.isPinned) {
            currentSnapshot.dockApps.map { it.packageName }
        } else {
            currentSnapshot.gridApps.map { it.packageName }
        }
        val idx = list.indexOf(app.packageName)

        val options = mutableListOf<ModalOption>()
        options.add(
            ModalOption(
                label = str(if (app.isPinned) R.string.action_unpin_dock else R.string.action_pin_dock),
                dismissOnClick = true,
                onClick = {
                    val result = repository.togglePin(app.packageName)
                    if (result == PinResult.DOCK_FULL) {
                        Toast.makeText(
                            this,
                            str(R.string.toast_dock_full, prefs.gridColumns, prefs.gridColumns),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    reloadApps()
                    restoreLastTileFocus()
                }
            )
        )

        if (idx > 0) {
            options.add(
                ModalOption(
                    label = str(R.string.action_move_left),
                    dismissOnClick = true,
                    onClick = {
                        repository.moveApp(app.packageName, app.isPinned, -1, list)
                        reloadApps()
                        restoreLastTileFocus()
                    }
                )
            )
        }
        if (idx >= 0 && idx < list.lastIndex) {
            options.add(
                ModalOption(
                    label = str(R.string.action_move_right),
                    dismissOnClick = true,
                    onClick = {
                        repository.moveApp(app.packageName, app.isPinned, +1, list)
                        reloadApps()
                        restoreLastTileFocus()
                    }
                )
            )
        }

        options.add(
            ModalOption(
                label = str(R.string.action_hide_app),
                dismissOnClick = true,
                onClick = {
                    repository.hideApp(app.packageName)
                    if (lastFocusedPackage == app.packageName) {
                        lastFocusedPackage = null
                    }
                    reloadApps()
                    restoreLastTileFocus()
                }
            )
        )
        options.add(
            ModalOption(
                label = str(R.string.action_app_info),
                dismissOnClick = true,
                onClick = { openAppInfo(app.packageName) }
            )
        )
        options.add(
            ModalOption(
                label = str(R.string.action_uninstall),
                isDestructive = true,
                dismissOnClick = true,
                onClick = { uninstallApp(app.packageName) }
            )
        )

        pushDrawer(
            title = app.label,
            subtitle = app.packageName,
            options = options
        )
    }

    private fun openSystemSettings() {
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(this, str(R.string.toast_unable_open_settings), Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAppInfo(packageName: String) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, str(R.string.toast_unable_open_app_info), Toast.LENGTH_SHORT).show()
        }
    }

    private fun uninstallApp(packageName: String) {
        try {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, str(R.string.toast_unable_uninstall), Toast.LENGTH_SHORT).show()
        }
    }

    private fun registerPersistentReceivers() {
        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        registerReceiverCompat(packageReceiver, pkgFilter)

        val dateFilter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        registerReceiverCompat(dateReceiver, dateFilter)
    }

    private fun registerTimeTickReceiver() {
        if (timeTickRegistered) return
        registerReceiverCompat(timeTickReceiver, IntentFilter(Intent.ACTION_TIME_TICK))
        timeTickRegistered = true
    }

    private fun unregisterTimeTickReceiver() {
        if (!timeTickRegistered) return
        timeTickRegistered = false
        try {
            unregisterReceiver(timeTickReceiver)
        } catch (_: Exception) {
        }
    }

    private fun registerReceiverCompat(receiver: BroadcastReceiver, filter: IntentFilter) {
        ContextCompat.registerReceiver(
            this,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun registerLiveNetworkCallback() {
        if (networkCallbackRegistered) return
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                cm.registerDefaultNetworkCallback(networkCallback)
            } else {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(request, networkCallback)
            }
            networkCallbackRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun unregisterLiveNetworkCallback() {
        if (!networkCallbackRegistered) return
        networkCallbackRegistered = false
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun updateNetworkIndicator() {
        val online = try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val active = cm.activeNetwork
                val caps = active?.let { cm.getNetworkCapabilities(it) }
                caps != null && (
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                    )
            } else {
                val info = cm.activeNetworkInfo
                info != null && info.isConnected
            }
        } catch (_: Exception) {
            false
        }
        networkDot.setBackgroundResource(
            if (online) R.drawable.bg_status_dot_online else R.drawable.bg_status_dot_offline
        )
    }

    private fun formatMemorySummary(): String {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val availMb = info.availMem / (1024 * 1024)
        val totalMb = info.totalMem / (1024 * 1024)
        return str(R.string.memory_summary, availMb, totalMb)
    }
}
