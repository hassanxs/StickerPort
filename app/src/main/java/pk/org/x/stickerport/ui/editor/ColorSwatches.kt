package pk.org.x.stickerport.ui.editor

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import androidx.annotation.StringRes
import pk.org.x.stickerport.R

/**
 * A row of round colour buttons; the chosen one gets a ring. The last button opens the colour picker,
 * and shows the colour picked there.
 */
class ColorSwatches(private val row: LinearLayout, private val onPick: (Int) -> Unit) {

    private val density = row.resources.displayMetrics.density
    private val swatches = StickerColors.all.mapIndexed { i, color -> color to makeSwatch(color, NAMES[i]) }
    private var current = Color.WHITE
    private val custom = makeSwatch(Color.WHITE, R.string.color_picker_title).apply {
        setOnClickListener { ColorPicker.show(context, current, onPick) }
    }

    init {
        swatches.forEach { (_, view) -> row.addView(view) }
        row.addView(custom)
        select(NO_COLOR)
    }

    fun select(color: Int) {
        current = color
        swatches.forEach { (c, view) -> ring(view, c == color) }
        val picked = color != NO_COLOR && swatches.none { it.first == color }
        custom.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            if (picked) {
                setColor(color)
            } else {
                colors = RAINBOW
                gradientType = GradientDrawable.SWEEP_GRADIENT
            }
        }
        ring(custom, picked)
        custom.foreground = if (picked) null else custom.context.getDrawable(R.drawable.ic_add_on_swatch)
    }

    private fun ring(view: View, on: Boolean) {
        view.isSelected = on
        (view.background as GradientDrawable).setStroke(
            (if (on) RING_DP else EDGE_DP).times(density).toInt(),
            if (on) ringColor() else Color.argb(EDGE_ALPHA, 0, 0, 0)
        )
    }

    fun setEnabled(enabled: Boolean) {
        (swatches.map { it.second } + custom).forEach { view ->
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
        const val NO_COLOR = 0
        val RAINBOW = intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED)
        val NAMES = listOf(
            R.string.color_white, R.string.color_black, R.string.color_yellow, R.string.color_gold,
            R.string.color_orange, R.string.color_red, R.string.color_pink, R.string.color_violet,
            R.string.color_blue, R.string.color_teal, R.string.color_green, R.string.color_dark_green
        )
    }
}

