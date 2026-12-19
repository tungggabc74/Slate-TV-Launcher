package com.slatetv.launcher.ui

import android.content.Context
import android.graphics.Outline
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout

class AspectRatioFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val cornerRadiusPx: Float = 14f * context.resources.displayMetrics.density

    init {
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val w = view.width
                val h = view.height
                if (w > 0 && h > 0) {
                    outline.setRoundRect(0, 0, w, h, cornerRadiusPx)
                }
            }
        }
        clipToOutline = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val specMode = MeasureSpec.getMode(widthMeasureSpec)
        val rawWidth = if (specMode == MeasureSpec.UNSPECIFIED) {
            suggestedMinimumWidth.coerceAtLeast(16)
        } else {
            MeasureSpec.getSize(widthMeasureSpec)
        }
        val width = rawWidth.coerceAtLeast(1)
        val height = (width * 9f / 16f).toInt().coerceAtLeast(1)
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        )
    }
}
