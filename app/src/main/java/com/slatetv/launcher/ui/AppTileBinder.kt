package com.slatetv.launcher.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import com.slatetv.launcher.R
import com.slatetv.launcher.data.AppEntry
import com.slatetv.launcher.data.TileArtwork
import com.slatetv.launcher.data.TileArtworkCache

object AppTileBinder {

    private val focusInterpolator = DecelerateInterpolator(1.8f)

    fun bind(
        root: View,
        app: AppEntry,
        artworkCache: TileArtworkCache,
        isLightTheme: Boolean,
        showLabelsAlways: Boolean,
        onLaunch: (AppEntry) -> Unit,
        onLongAction: (AppEntry) -> Unit,
        onFocused: ((AppEntry) -> Unit)? = null
    ) {
        val card = root.findViewById<View>(R.id.tileCard)
        val image = root.findViewById<ImageView>(R.id.tileImage)
        val sheen = root.findViewById<View>(R.id.tileSheen)
        val focusRing = root.findViewById<View>(R.id.tileFocusRing)
        val label = root.findViewById<TextView>(R.id.tileLabel)
        val density = root.resources.displayMetrics.density
        val placeholderBg = if (isLightTheme) 0xFFD4DBE6.toInt() else 0xFF262B38.toInt()

        root.tag = app.packageName
        label.text = app.label
        label.setTextColor(if (isLightTheme) 0xEB151821.toInt() else 0xF5FFFFFF.toInt())
        focusRing.setBackgroundResource(
            if (isLightTheme) R.drawable.fg_tile_focus_ring_light else R.drawable.fg_tile_focus_ring_dark
        )

        // Tag to prevent stale async image assignment on recycled views
        image.tag = app.packageName
        val cached = artworkCache.getCached(app.packageName)
        if (cached != null) {
            applyArtwork(card, image, cached, density)
        } else {
            image.setImageDrawable(null)
            image.setPadding(0, 0, 0, 0)
            card.setBackgroundColor(placeholderBg)
            artworkCache.load(app) { loaded ->
                if (image.tag == app.packageName) {
                    if (loaded != null) {
                        applyArtwork(card, image, loaded, density)
                    } else {
                        image.setImageDrawable(null)
                        card.setBackgroundColor(placeholderBg)
                    }
                }
            }
        }

        // Initial non-animated visual state
        applyFocusVisuals(
            root = root,
            card = card,
            sheen = sheen,
            focusRing = focusRing,
            label = label,
            focused = root.hasFocus(),
            showLabelsAlways = showLabelsAlways,
            density = density,
            animate = false
        )

        root.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                onFocused?.invoke(app)
            }
            applyFocusVisuals(
                root = v,
                card = card,
                sheen = sheen,
                focusRing = focusRing,
                label = label,
                focused = hasFocus,
                showLabelsAlways = showLabelsAlways,
                density = density,
                animate = true
            )
        }

        root.setOnClickListener { onLaunch(app) }
        root.setOnLongClickListener {
            onLongAction(app)
            true
        }
    }

    private fun applyArtwork(
        card: View,
        image: ImageView,
        artwork: TileArtwork,
        density: Float
    ) {
        if (artwork.isBanner) {
            image.setPadding(0, 0, 0, 0)
            image.scaleType = ImageView.ScaleType.CENTER_CROP
            card.setBackgroundColor(0xFF1A1E28.toInt())
        } else {
            val pad = (16 * density).toInt()
            image.setPadding(pad, pad, pad, pad)
            image.scaleType = ImageView.ScaleType.FIT_CENTER
            val topColor = adjustBrightness(artwork.tintColor, 1.22f)
            val bottomColor = adjustBrightness(artwork.tintColor, 0.78f)
            val gradient = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(topColor, bottomColor)
            )
            card.background = gradient
        }
        image.setImageBitmap(artwork.bitmap)
    }

    private fun applyFocusVisuals(
        root: View,
        card: View,
        sheen: View,
        focusRing: View,
        label: TextView,
        focused: Boolean,
        showLabelsAlways: Boolean,
        density: Float,
        animate: Boolean
    ) {
        val targetScale = if (focused) 1.10f else 1.0f
        val targetElevation = (if (focused) 16f else 2f) * density
        val targetZ = (if (focused) 12f else 0f) * density
        val targetSheen = if (focused) 0.90f else 0f
        val targetRing = if (focused) 1f else 0f
        val targetLabelAlpha = when {
            focused -> 1f
            showLabelsAlways -> 0.62f
            else -> 0f
        }
        val targetLabelShiftY = if (focused) 4f * density else 0f

        root.translationZ = targetZ

        if (!animate) {
            card.animate().cancel()
            sheen.animate().cancel()
            focusRing.animate().cancel()
            label.animate().cancel()

            card.scaleX = targetScale
            card.scaleY = targetScale
            card.elevation = targetElevation
            sheen.alpha = targetSheen
            focusRing.alpha = targetRing
            label.alpha = targetLabelAlpha
            label.translationY = targetLabelShiftY
            return
        }

        val duration = if (focused) 150L else 125L
        card.elevation = targetElevation
        card.animate()
            .scaleX(targetScale)
            .scaleY(targetScale)
            .setDuration(duration)
            .setInterpolator(focusInterpolator)
            .start()

        sheen.animate()
            .alpha(targetSheen)
            .setDuration(duration)
            .start()

        focusRing.animate()
            .alpha(targetRing)
            .setDuration(duration)
            .start()

        label.animate()
            .alpha(targetLabelAlpha)
            .translationY(targetLabelShiftY)
            .setDuration(duration)
            .setInterpolator(focusInterpolator)
            .start()
    }

    private fun adjustBrightness(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }
}
