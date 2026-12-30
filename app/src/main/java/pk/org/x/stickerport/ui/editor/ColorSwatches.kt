package pk.org.x.stickerport.ui.editor

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import androidx.annotation.StringRes
import pk.org.x.stickerport.R

/** A row of round colour buttons; the chosen one gets a ring. */
class ColorSwatches(private val row: LinearLayout, private val onPick: (Int) -> Unit) {

    private val density = row.resources.displayMetrics.density
    private val swatches = StickerColors.all.mapIndexed { i, color -> color to makeSwatch(color, NAMES[i]) }

    init {
        swatches.forEach { (_, view) -> row.addView(view) }
    }

    fun select(color: Int) {
        swatches.forEach { (c, view) ->
            view.isSelected = c == color
            (view.background as GradientDrawable).setStroke(
                (if (c == color) RING_DP else EDGE_DP).times(density).toInt(),
                if (c == color) ringColor() else Color.argb(EDGE_ALPHA, 0, 0, 0)
            )
        }
    }

    fun setEnabled(enabled: Boolean) {
        swatches.forEach { (_, view) ->
            view.isEnabled = enabled
            view.alpha = if (enabled) 1f else DISABLED_ALPHA
        }
    }

    private fun makeSwatch(color: Int, @StringRes name: Int): View {
        val size = (SIZE_DP * density).toInt()
        return View(row.context).apply {
            layoutParams = LinearLayout.LayoutParams(size, size).apply { marginEnd = (GAP_DP * density).toInt() }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
            }
            contentDescription = context.getString(name)
            isClickable = true
            isFocusable = true
            setOnClickListener { onPick(color) }
        }
    }

    private fun ringColor(): Int {
        val attrs = row.context.obtainStyledAttributes(intArrayOf(androidx.appcompat.R.attr.colorPrimary))
        return attrs.getColor(0, Color.MAGENTA).also { attrs.recycle() }
    }

    private companion object {
        const val SIZE_DP = 34f
        const val GAP_DP = 8f
        const val RING_DP = 3f
        const val EDGE_DP = 1f
        const val EDGE_ALPHA = 40
        const val DISABLED_ALPHA = 0.4f
        val NAMES = listOf(
            R.string.color_white, R.string.color_black, R.string.color_yellow, R.string.color_red,
            R.string.color_pink, R.string.color_violet, R.string.color_blue, R.string.color_green
        )
    }
}

