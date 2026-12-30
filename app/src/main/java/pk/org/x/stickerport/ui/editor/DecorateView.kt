package pk.org.x.stickerport.ui.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.hypot

/** How far apart the first two fingers are. */
private fun distance(e: MotionEvent) = hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0))

/** The angle of the line between the first two fingers, in degrees. */
private fun angle(e: MotionEvent) = Math.toDegrees(atan2(e.getY(1) - e.getY(0), e.getX(1) - e.getX(0)).toDouble()).toFloat()

/** A dashed box around the selected item; [p] is its placement (x, y, size, angle). */
private fun drawBox(canvas: Canvas, p: FloatArray, paint: Paint) {
    val half = p[2] * BOX_RATIO
    canvas.save()
    canvas.rotate(p[3], p[0], p[1])
    canvas.drawRect(p[0] - half, p[1] - half, p[0] + half, p[1] + half, paint)
    canvas.restore()
}

private const val BOX_RATIO = 0.62f

/**
 * The Draw tab's surface: the sticker with its pen lines and emojis. With [penMode] one finger draws;
 * otherwise a finger drags an emoji, and two fingers resize and turn it. Changes are reported through
 * [onChanged] when a gesture ends.
 */
class DecorateView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    var onChanged: ((List<Decoration>) -> Unit)? = null
    var onSelectionChanged: ((Boolean) -> Unit)? = null

    var penMode = true
        set(value) {
            field = value
            select(-1)
        }
    var penColor = Color.WHITE
    /** Pen width in sticker pixels. */
    var penWidth = DEFAULT_PEN

    private var base: Bitmap? = null
    private var items: MutableList<Decoration> = mutableListOf()
    private var selected = -1

    private val toView = Matrix()
    private val toSticker = Matrix()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeWidth = BOX_STROKE
        pathEffect = DashPathEffect(floatArrayOf(DASH, DASH), 0f)
        setShadowLayer(2f, 0f, 0f, Color.BLACK)
    }

    private var stroke: MutableList<PointF>? = null
    private var dragFrom: PointF? = null
    private var pinchDistance = 0f
    private var pinchAngle = 0f
    private var changed = false

    fun setBase(bitmap: Bitmap?) {
        base = bitmap
        layoutSticker()
        invalidate()
    }

    /** Shows [list]; ignored while a gesture is under way, so the view's own work is not replaced. */
    fun setItems(list: List<Decoration>) {
        if (stroke != null || dragFrom != null) return
        if (list == items) return
        items = list.toMutableList()
        if (selected >= items.size) select(-1)
        invalidate()
    }

    /** Places an emoji or bubble and selects it, ready to move. */
    fun add(item: Decoration) {
        items.add(item)
        select(items.lastIndex)
        publish()
    }

    /** The selected emoji or bubble, if any. */
    val selectedItem: Decoration? get() = items.getOrNull(selected)

    /** Puts [item] in place of the selected one, such as a bubble with new words. */
    fun replaceSelected(item: Decoration) {
        if (selected !in items.indices) return
        items[selected] = item
        publish()
    }

    fun deleteSelected() {
        if (selected !in items.indices) return
        items.removeAt(selected)
        select(-1)
        publish()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutSticker()
    }

    private fun layoutSticker() {
        if (width == 0 || height == 0) return
        val size = StickerRenderer.SIZE.toFloat()
        toView.setRectToRect(RectF(0f, 0f, size, size), RectF(0f, 0f, width.toFloat(), height.toFloat()), Matrix.ScaleToFit.CENTER)
        toView.invert(toSticker)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.concat(toView)
        base?.let { canvas.drawBitmap(it, 0f, 0f, bitmapPaint) }
        DecorationPainter.draw(canvas, items)
        stroke?.let { DecorationPainter.drawStroke(canvas, Decoration.Stroke(it, penColor, penWidth)) }
        items.getOrNull(selected)?.placement()?.let { drawBox(canvas, it, boxPaint) }
        canvas.restore()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val p = stickerPoint(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> down(p)
            MotionEvent.ACTION_POINTER_DOWN -> startPinch(event)
            MotionEvent.ACTION_MOVE -> move(event, p)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> up()
        }
        return true
    }

    private fun down(p: PointF) {
        changed = false
        if (penMode) {
            stroke = mutableListOf(p)
        } else {
            select(hitEmoji(p))
            dragFrom = if (selected >= 0) p else null
        }
        invalidate()
    }

    private fun move(event: MotionEvent, p: PointF) {
        when {
            stroke != null -> stroke?.add(p)
            event.pointerCount >= 2 && selected >= 0 -> pinch(event)
            dragFrom != null -> drag(p)
        }
        invalidate()
    }

    private fun drag(p: PointF) {
        val from = dragFrom ?: return
        val item = items.getOrNull(selected) ?: return
        val at = item.placement() ?: return
        items[selected] = item.placed(at[0] + p.x - from.x, at[1] + p.y - from.y, at[2], at[3])
        dragFrom = p
        changed = true
    }

    private fun startPinch(event: MotionEvent) {
        if (penMode || selected < 0 || event.pointerCount < 2) return
        pinchDistance = distance(event)
        pinchAngle = angle(event)
    }

    private fun pinch(event: MotionEvent) {
        val item = items.getOrNull(selected) ?: return
        val at = item.placement() ?: return
        val d = distance(event)
        val a = angle(event)
        if (pinchDistance > 0f) {
            val size = (at[2] * d / pinchDistance).coerceIn(MIN_EMOJI, MAX_EMOJI)
            items[selected] = item.placed(at[0], at[1], size, at[3] + a - pinchAngle)
            changed = true
        }
        pinchDistance = d
        pinchAngle = a
    }

    private fun up() {
        stroke?.let { points ->
            items.add(Decoration.Stroke(points.toList(), penColor, penWidth))
            changed = true
        }
        stroke = null
        dragFrom = null
        pinchDistance = 0f
        if (changed) publish()
        invalidate()
    }

    private fun publish() {
        invalidate()
        onChanged?.invoke(items.toList())
    }

    private fun select(index: Int) {
        val was = selected >= 0
        selected = index
        if (was != (index >= 0)) onSelectionChanged?.invoke(index >= 0)
        invalidate()
    }

    /** The top emoji or bubble under [p], or -1. */
    private fun hitEmoji(p: PointF): Int = items.indices.lastOrNull { i ->
        val at = items[i].placement() ?: return@lastOrNull false
        hypot(p.x - at[0], p.y - at[1]) <= at[2] * HIT_RATIO
    } ?: -1

    private fun stickerPoint(x: Float, y: Float): PointF {
        val pts = floatArrayOf(x, y).also { toSticker.mapPoints(it) }
        return PointF(pts[0], pts[1])
    }

    companion object {
        const val CENTER = StickerRenderer.SIZE / 2f
        const val EMOJI_SIZE = 140f
        const val BUBBLE_SIZE = 260f
        private const val DEFAULT_PEN = 14f
        private const val MIN_EMOJI = 40f
        private const val MAX_EMOJI = 480f
        private const val HIT_RATIO = 0.7f
        private const val BOX_STROKE = 3f
        private const val DASH = 10f
    }
}
