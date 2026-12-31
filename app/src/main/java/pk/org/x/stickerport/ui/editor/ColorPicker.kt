package pk.org.x.stickerport.ui.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import pk.org.x.stickerport.R
import java.util.Locale

/** A box for any colour: a shade square, a hue bar and a #RRGGBB field. */
object ColorPicker {
    private const val HEX_DIGITS = 6
    private const val PREVIEW_DP = 40f
    private const val PAD_DP = 20f
    private const val GAP_DP = 12f
    private const val FULL_ALPHA = 0xFF000000.toInt()
    private const val RGB_MASK = 0xFFFFFF

    fun show(context: Context, start: Int, onPick: (Int) -> Unit) {
        val hsv = FloatArray(3).also { Color.colorToHSV(start, it) }
        val parts = Parts(context, hsv)
        parts.wire()
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.color_picker_title)
            .setView(parts.layout())
            .setPositiveButton(R.string.color_picker_use) { _, _ -> onPick(Color.HSVToColor(hsv)) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** The picker's views, kept showing the same colour as one another. */
    private class Parts(private val context: Context, private val hsv: FloatArray) {
        private val density = context.resources.displayMetrics.density
        private val gap = (GAP_DP * density).toInt()
        val preview = View(context).apply {
            background = GradientDrawable().apply { cornerRadius = PREVIEW_DP * density / 4 }
        }
        val square = HsvView(context, hsv)
        val hexLayout = TextInputLayout(context, null, com.google.android.material.R.attr.textInputOutlinedDenseStyle).apply {
            hint = context.getString(R.string.color_picker_hex)
            prefixText = "#"
        }
        val hex = TextInputEditText(hexLayout.context).apply {
            setSingleLine()
            filters = arrayOf(InputFilter.LengthFilter(HEX_DIGITS), InputFilter.AllCaps())
        }
        private var typing = false

        fun wire() {
            hexLayout.addView(hex)
            square.onChange = { show(fromHex = false) }
            hex.doAfterTextChanged { text ->
                val value = text?.toString().orEmpty()
                val typed = if (!typing && value.length == HEX_DIGITS) value.toIntOrNull(HEX_RADIX) else null
                if (typed != null) {
                    Color.colorToHSV(typed or FULL_ALPHA, hsv)
                    square.invalidate()
                    show(fromHex = true)
                }
            }
            show(fromHex = false)
        }

        private fun show(fromHex: Boolean) {
            val color = Color.HSVToColor(hsv)
            (preview.background as GradientDrawable).setColor(color)
            if (fromHex) return
            typing = true
            hex.setText(String.format(Locale.ROOT, "%06X", color and RGB_MASK))
            typing = false
        }

        fun layout(): View {
            val pad = (PAD_DP * density).toInt()
            val size = (PREVIEW_DP * density).toInt()
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(preview, LinearLayout.LayoutParams(size, size).apply { marginEnd = gap })
                addView(hexLayout, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            return LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pad, gap, pad, 0)
                addView(square, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = gap
                })
            }
        }
    }

    private const val HEX_RADIX = 16
}

/** Saturation and brightness in a square, hue in a bar under it; [hsv] changes as it is dragged. */
@SuppressLint("ViewConstructor")
private class HsvView(context: Context, private val hsv: FloatArray) : View(context) {
    var onChange: () -> Unit = {}

    private val density = resources.displayMetrics.density
    private val barHeight = BAR_DP * density
    private val gap = GAP_DP * density
    private val radius = CORNER_DP * density
    private val square = RectF()
    private val bar = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = RING_DP * density
        color = Color.WHITE
        setShadowLayer(2 * density, 0f, 0f, Color.BLACK)
    }
    private var draggingBar = false

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val squareSize = (width * SQUARE_PART).toInt()
        setMeasuredDimension(width, (squareSize + gap + barHeight).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        square.set(0f, 0f, w.toFloat(), h - gap - barHeight)
        bar.set(0f, h - barHeight, w.toFloat(), h.toFloat())
    }

    override fun onDraw(canvas: Canvas) {
        val pure = Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))
        val across = LinearGradient(square.left, 0f, square.right, 0f, Color.WHITE, pure, Shader.TileMode.CLAMP)
        val down = LinearGradient(0f, square.top, 0f, square.bottom, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
        paint.shader = ComposeShader(across, down, PorterDuff.Mode.SRC_OVER)
        canvas.drawRoundRect(square, radius, radius, paint)
        paint.shader = LinearGradient(
            bar.left, 0f, bar.right, 0f,
            IntArray(HUE_STOPS + 1) { Color.HSVToColor(floatArrayOf(it * FULL_TURN / HUE_STOPS, 1f, 1f)) }, null, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(bar, barHeight / 2, barHeight / 2, paint)
        paint.shader = null
        val knob = barHeight / 2
        canvas.drawCircle(square.left + hsv[1] * square.width(), square.top + (1 - hsv[2]) * square.height(), knob, ring)
        canvas.drawCircle(bar.left + hsv[0] / FULL_TURN * bar.width(), bar.centerY(), knob, ring)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            draggingBar = event.y > square.bottom + gap / 2
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        val x = ((event.x - square.left) / square.width()).coerceIn(0f, 1f)
        if (draggingBar) {
            hsv[0] = (x * FULL_TURN).coerceAtMost(FULL_TURN - 1)
        } else {
            hsv[1] = x
            hsv[2] = 1 - ((event.y - square.top) / square.height()).coerceIn(0f, 1f)
        }
        invalidate()
        onChange()
        return true
    }

    private companion object {
        const val BAR_DP = 22f
        const val GAP_DP = 14f
        const val CORNER_DP = 10f
        const val RING_DP = 3f
        const val SQUARE_PART = 0.62f
        const val HUE_STOPS = 6
        const val FULL_TURN = 360f
    }
}
