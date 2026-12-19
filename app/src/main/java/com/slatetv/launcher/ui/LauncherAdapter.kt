package com.slatetv.launcher.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Space
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.slatetv.launcher.R
import com.slatetv.launcher.data.AppEntry
import com.slatetv.launcher.data.TileArtworkCache

class LauncherAdapter(
    private val artworkCache: TileArtworkCache,
    private val onLaunch: (AppEntry) -> Unit,
    private val onLongAction: (AppEntry) -> Unit,
    private val onTileFocused: (AppEntry, Boolean) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private sealed interface AdapterItem {
        val stableId: Long

        data class DockRow(
            val apps: List<AppEntry>,
            val columns: Int,
            val isLightTheme: Boolean,
            val showLabelsAlways: Boolean
        ) : AdapterItem {
            override val stableId: Long = DOCK_STABLE_ID
        }

        data class GridTile(
            val app: AppEntry,
            val isLightTheme: Boolean,
            val showLabelsAlways: Boolean
        ) : AdapterItem {
            override val stableId: Long = fnv1a64(app.packageName)
        }
    }

    private var items: List<AdapterItem> = emptyList()

    init {
        setHasStableIds(true)
    }

    fun submit(
        dock: List<AppEntry>,
        grid: List<AppEntry>,
        columns: Int,
        isLightTheme: Boolean,
        showLabelsAlways: Boolean,
        forceRefreshArt: Boolean = false
    ): Boolean {
        val newItems = buildList(dock.size + grid.size + 1) {
            if (dock.isNotEmpty()) {
                add(AdapterItem.DockRow(dock, columns, isLightTheme, showLabelsAlways))
            }
            for (app in grid) {
                add(AdapterItem.GridTile(app, isLightTheme, showLabelsAlways))
            }
        }

        if (!forceRefreshArt && newItems == items) {
            return false
        }

        val oldItems = items
        items = newItems
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = oldItems.size
            override fun getNewListSize(): Int = newItems.size

            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                val old = oldItems[oldItemPosition]
                val new = newItems[newItemPosition]
                return when {
                    old is AdapterItem.DockRow && new is AdapterItem.DockRow -> true
                    old is AdapterItem.GridTile && new is AdapterItem.GridTile ->
                        old.app.packageName == new.app.packageName
                    else -> false
                }
            }

            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                if (forceRefreshArt) return false
                return oldItems[oldItemPosition] == newItems[newItemPosition]
            }
        })
        diff.dispatchUpdatesTo(this)
        return true
    }

    fun findAdapterPositionForPackage(packageName: String): Int {
        for (i in items.indices) {
            when (val item = items[i]) {
                is AdapterItem.DockRow -> {
                    if (item.apps.any { it.packageName == packageName }) return i
                }
                is AdapterItem.GridTile -> {
                    if (item.app.packageName == packageName) return i
                }
            }
        }
        return RecyclerView.NO_POSITION
    }

    override fun getItemCount(): Int = items.size

    override fun getItemId(position: Int): Long = items[position].stableId

    override fun getItemViewType(position: Int): Int {
        return when (items[position]) {
            is AdapterItem.DockRow -> TYPE_DOCK
            is AdapterItem.GridTile -> TYPE_APP
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_DOCK -> DockViewHolder(inflater.inflate(R.layout.item_dock_shelf, parent, false))
            else -> AppTileViewHolder(inflater.inflate(R.layout.item_app_tile, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is AdapterItem.DockRow -> (holder as DockViewHolder).bind(
                apps = item.apps,
                columns = item.columns,
                isLightTheme = item.isLightTheme,
                showLabelsAlways = item.showLabelsAlways
            )
            is AdapterItem.GridTile -> AppTileBinder.bind(
                root = holder.itemView,
                app = item.app,
                artworkCache = artworkCache,
                isLightTheme = item.isLightTheme,
                showLabelsAlways = item.showLabelsAlways,
                onLaunch = onLaunch,
                onLongAction = onLongAction,
                onFocused = { focusedApp -> onTileFocused(focusedApp, false) }
            )
        }
    }

    inner class DockViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val shelfContainer: LinearLayout = itemView.findViewById(R.id.dockShelfContainer)

        fun bind(
            apps: List<AppEntry>,
            columns: Int,
            isLightTheme: Boolean,
            showLabelsAlways: Boolean
        ) {
            shelfContainer.setBackgroundResource(
                if (isLightTheme) R.drawable.bg_dock_shelf_light else R.drawable.bg_dock_shelf_dark
            )
            shelfContainer.weightSum = columns.toFloat()

            val canReuseSlots = shelfContainer.childCount == columns &&
                (0 until columns).all { slot ->
                    val child = shelfContainer.getChildAt(slot)
                    if (slot < apps.size) child.id == R.id.tileRoot else child is Space
                }

            if (!canReuseSlots) {
                shelfContainer.removeAllViews()
                val inflater = LayoutInflater.from(shelfContainer.context)
                for (slot in 0 until columns) {
                    val lp = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    )
                    val child = if (slot < apps.size) {
                        inflater.inflate(R.layout.item_app_tile, shelfContainer, false)
                    } else {
                        Space(shelfContainer.context)
                    }
                    child.layoutParams = lp
                    shelfContainer.addView(child)
                }
            }

            for (slot in apps.indices) {
                if (slot >= columns) break
                val tile = shelfContainer.getChildAt(slot)
                AppTileBinder.bind(
                    root = tile,
                    app = apps[slot],
                    artworkCache = artworkCache,
                    isLightTheme = isLightTheme,
                    showLabelsAlways = showLabelsAlways,
                    onLaunch = onLaunch,
                    onLongAction = onLongAction,
                    onFocused = { focusedApp -> onTileFocused(focusedApp, true) }
                )
            }
        }
    }

    class AppTileViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView)

    companion object {
        const val TYPE_DOCK = 0
        const val TYPE_APP = 1
        private const val DOCK_STABLE_ID = -1L

        private fun fnv1a64(input: String): Long {
            var hash = -0x340d631b7bdddcdbL // 14695981039346656037 unsigned
            for (i in input.indices) {
                hash = hash xor input[i].code.toLong()
                hash *= 0x100000001b3L // 1099511628211
            }
            return if (hash == DOCK_STABLE_ID) 0L else hash
        }
    }
}
