package com.slatetv.launcher.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.slatetv.launcher.R

data class ModalOption(
    val label: String,
    val value: String? = null,
    val isSelected: Boolean = false,
    val hasSubmenu: Boolean = false,
    val isDestructive: Boolean = false,
    val dismissOnClick: Boolean = false,
    val onClick: () -> Unit
)

class DrawerHandle internal constructor(
    val dialog: Dialog,
    private val card: LinearLayout,
    private val baseRightMarginPx: Int,
    private val baseWidthPx: Int,
    private val baseHeightPx: Int,
    private val renderFn: (
        title: String,
        subtitle: String?,
        footer: String?,
        isLightTheme: Boolean,
        focusIndex: Int,
        options: List<ModalOption>
    ) -> Unit
) {
    fun update(
        title: String,
        subtitle: String? = null,
        footer: String? = null,
        isLightTheme: Boolean,
        focusIndex: Int = 0,
        options: List<ModalOption>
    ) {
        if (!dialog.isShowing) return
        renderFn(title, subtitle, footer, isLightTheme, focusIndex, options)
    }

    /** Visually recedes a parent drawer slightly left & dimmed while a child selection window sits above it. */
    fun setReceded(receded: Boolean) {
        if (!dialog.isShowing) return
        val density = card.resources.displayMetrics.density
        val shiftPx = if (receded) (38f * density).toInt() else 0
        dialog.window?.let { win ->
            val lp = win.attributes
            lp.width = baseWidthPx
            lp.height = baseHeightPx
            lp.x = baseRightMarginPx + shiftPx
            lp.gravity = Gravity.END or Gravity.CENTER_VERTICAL
            win.attributes = lp
        }
        card.animate()
            .alpha(if (receded) 0.58f else 1.0f)
            .setDuration(140L)
            .start()
    }
}

object TvModalDialog {

    fun show(
        context: Context,
        title: String,
        subtitle: String? = null,
        footer: String? = null,
        isLightTheme: Boolean,
        initialFocusIndex: Int = 0,
        isSubPanel: Boolean = false,
        options: List<ModalOption>,
        onDismiss: (() -> Unit)? = null
    ): DrawerHandle? {
        if (context is Activity && (context.isFinishing || context.isDestroyed)) {
            return null
        }

        val dialog = Dialog(context, R.style.Theme_SlateTV_Drawer)
        dialog.setContentView(R.layout.dialog_modal)

        val card = dialog.findViewById<LinearLayout>(R.id.modalCard)
        val titleView = dialog.findViewById<TextView>(R.id.modalTitle)
        val subtitleView = dialog.findViewById<TextView>(R.id.modalSubtitle)
        val container = dialog.findViewById<LinearLayout>(R.id.modalOptionsContainer)
        val footerView = dialog.findViewById<TextView>(R.id.modalFooter)
        val inflater = LayoutInflater.from(context)

        fun render(
            t: String,
            sub: String?,
            ftr: String?,
            light: Boolean,
            focusIdx: Int,
            opts: List<ModalOption>
        ) {
            card.setBackgroundResource(
                if (light) R.drawable.bg_modal_light else R.drawable.bg_modal_dark
            )
            titleView.text = t
            titleView.setTextColor(if (light) 0xF0151821.toInt() else 0xF5FFFFFF.toInt())

            if (sub.isNullOrBlank()) {
                subtitleView.visibility = View.GONE
            } else {
                subtitleView.visibility = View.VISIBLE
                subtitleView.text = sub
                subtitleView.setTextColor(if (light) 0x8C151821.toInt() else 0x8CFFFFFF.toInt())
            }

            if (ftr.isNullOrBlank()) {
                footerView.visibility = View.GONE
            } else {
                footerView.visibility = View.VISIBLE
                footerView.text = ftr
                footerView.setTextColor(if (light) 0x73151821.toInt() else 0x73FFFFFF.toInt())
            }

            container.removeAllViews()
            val rows = ArrayList<View>(opts.size)
            for (option in opts) {
                val row = inflater.inflate(R.layout.item_modal_row, container, false)
                val labelView = row.findViewById<TextView>(R.id.modalRowLabel)
                val valueView = row.findViewById<TextView>(R.id.modalRowValue)

                row.setBackgroundResource(
                    if (light) R.drawable.bg_modal_row_light else R.drawable.bg_modal_row_dark
                )
                labelView.text = option.label

                val rightText = buildString {
                    if (!option.value.isNullOrBlank()) {
                        append(option.value)
                    }
                    if (option.isSelected) {
                        if (isNotEmpty()) append("  ")
                        append("✓")
                    } else if (option.hasSubmenu) {
                        if (isNotEmpty()) append("  ")
                        append("›")
                    }
                }
                if (rightText.isNotEmpty()) {
                    valueView.visibility = View.VISIBLE
                    valueView.text = rightText
                } else {
                    valueView.visibility = View.GONE
                }

                fun updateRowTextColors(focused: Boolean) {
                    val primaryColor = when {
                        focused && !light -> if (option.isDestructive) 0xFFD92D20.toInt() else 0xFF14171F.toInt()
                        focused && light -> if (option.isDestructive) 0xFFFF6961.toInt() else 0xFFFFFFFF.toInt()
                        !focused && !light -> if (option.isDestructive) 0xFFFF6961.toInt() else 0xEBFFFFFF.toInt()
                        else -> if (option.isDestructive) 0xFFD92D20.toInt() else 0xEB151821.toInt()
                    }
                    val secondaryColor = when {
                        option.isSelected && focused && !light -> 0xFF0A66D6.toInt()
                        option.isSelected && focused && light -> 0xFF64B5F6.toInt()
                        option.isSelected && !light -> 0xFF5B9BFF.toInt()
                        option.isSelected && light -> 0xFF0A66D6.toInt()
                        focused && !light -> 0xA614171F.toInt()
                        focused && light -> 0xB3FFFFFF.toInt()
                        !focused && !light -> 0x8CFFFFFF.toInt()
                        else -> 0x8C151821.toInt()
                    }
                    labelView.setTextColor(primaryColor)
                    valueView.setTextColor(secondaryColor)
                }

                updateRowTextColors(false)
                row.setOnFocusChangeListener { v, hasFocus ->
                    updateRowTextColors(hasFocus)
                    v.animate()
                        .scaleX(if (hasFocus) 1.02f else 1.0f)
                        .scaleY(if (hasFocus) 1.02f else 1.0f)
                        .setDuration(110L)
                        .start()
                }

                row.setOnClickListener {
                    if (option.dismissOnClick) {
                        dialog.dismiss()
                    }
                    option.onClick()
                }

                rows.add(row)
                container.addView(row)
            }

            if (rows.isNotEmpty()) {
                val idx = focusIdx.coerceIn(0, rows.lastIndex)
                rows[idx].requestFocus()
            }
        }

        val dm = context.resources.displayMetrics
        val density = dm.density
        val marginPx = (18f * density).toInt()
        val desiredWidthPx = ((if (isSubPanel) 356f else 380f) * density).toInt()
        val widthPx = minOf(desiredWidthPx, (dm.widthPixels * 0.45f).toInt().coerceAtLeast(1))
        val heightPx = (dm.heightPixels - marginPx * 2).coerceAtLeast((240f * density).toInt())

        dialog.window?.let { win ->
            val lp = win.attributes
            lp.width = widthPx
            lp.height = heightPx
            lp.x = marginPx
            lp.gravity = Gravity.END or Gravity.CENTER_VERTICAL
            if (isSubPanel) {
                lp.dimAmount = 0.14f
            }
            win.attributes = lp
        }

        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        if (onDismiss != null) {
            dialog.setOnDismissListener { onDismiss() }
        }

        dialog.show()
        render(title, subtitle, footer, isLightTheme, initialFocusIndex, options)

        return DrawerHandle(
            dialog = dialog,
            card = card,
            baseRightMarginPx = marginPx,
            baseWidthPx = widthPx,
            baseHeightPx = heightPx,
            renderFn = ::render
        )
    }
}
