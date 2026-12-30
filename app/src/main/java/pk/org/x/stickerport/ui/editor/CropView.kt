package pk.org.x.stickerport.ui.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Shows a picture with a crop box: drag inside the box to move it, drag a corner to resize it.
 * The box is kept in the picture's own pixels; [onCropChanged] reports it when a drag ends.
 */
class CropView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    var onCropChanged: ((RectF) -> Unit)? = null

    private var bitmap: Bitmap? = null
    private val crop = RectF()
    private val toView = Matrix()
    private val toBitmap = Matrix()
    private val density = resources.displayMetrics.density
    private val handleTouch = HANDLE_TOUCH_DP * density
    private val minSide = MIN_SIDE_PX

    private val picturePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dimPaint = Paint().apply { color = Color.argb(DIM_ALPHA, 0, 0, 0) }
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    private enum class Drag { NONE, MOVE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }
    private var drag = Drag.NONE
    private var lastX = 0f
    private var lastY = 0f

    /** Shows [picture] with the box around all of it. */
    fun setPicture(picture: Bitmap) {
        bitmap = picture
        crop.set(0f, 0f, picture.width.toFloat(), picture.height.toFloat())
        layoutPicture()
        invalidate()
    }

    /** Puts the box back where it was, e.g. after the screen rotated. */
    fun setCrop(rect: RectF) {
        val picture = bitmap ?: return
        crop.set(rect)
        crop.intersect(0f, 0f, picture.width.toFloat(), picture.height.toFloat())
        invalidate()
    }

    /** The crop box in the picture's pixels. */
    fun cropRect(): RectF = RectF(crop)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = layoutPicture()

    private fun layoutPicture() {
        val picture = bitmap ?: return
        if (width == 0 || height == 0) return
        val scale = min(width / picture.width.toFloat(), height / picture.height.toFloat())
        val dx = (width - picture.width * scale) / 2
        val dy = (height - picture.height * scale) / 2
        toView.setScale(scale, scale)
        toView.postTranslate(dx, dy)
        toView.invert(toBitmap)
    }

    override fun onDraw(canvas: Canvas) {
        val picture = bitmap ?: return
        canvas.drawBitmap(picture, toView, picturePaint)
        val box = RectF(crop).also { toView.mapRect(it) }
        val shown = RectF(0f, 0f, picture.width.toFloat(), picture.height.toFloat()).also { toView.mapRect(it) }
        canvas.drawRect(shown.left, shown.top, shown.right, box.top, dimPaint)
        canvas.drawRect(shown.left, box.bottom, shown.right, shown.bottom, dimPaint)
        canvas.drawRect(shown.left, box.top, box.left, box.bottom, dimPaint)
        canvas.drawRect(box.right, box.top, shown.right, box.bottom, dimPaint)
        canvas.drawRect(box, framePaint)
        val r = HANDLE_RADIUS_DP * density
        listOf(box.left to box.top, box.right to box.top, box.left to box.bottom, box.right to box.bottom)
            .forEach { (x, y) -> canvas.drawCircle(x, y, r, handlePaint) }
    }

    @SuppressLint("ClickableViewAccessibility") // dragging has no click equivalent; Save works without cropping
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (bitmap == null) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                drag = hit(event.x, event.y)
                lastX = event.x
                lastY = event.y
                parent?.requestDisallowInterceptTouchEvent(drag != Drag.NONE)
                return drag != Drag.NONE
            }
            MotionEvent.ACTION_MOVE -> if (drag != Drag.NONE) {
                val from = floatArrayOf(lastX, lastY, event.x, event.y).also { toBitmap.mapPoints(it) }
                moveBy(from[2] - from[0], from[3] - from[1])
                lastX = event.x
                lastY = event.y
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (drag != Drag.NONE) {
                drag = Drag.NONE
                onCropChanged?.invoke(cropRect())
            }
        }
        return true
    }

    private fun hit(x: Float, y: Float): Drag {
        val box = RectF(crop).also { toView.mapRect(it) }
        fun near(px: Float, py: Float) = abs(x - px) < handleTouch && abs(y - py) < handleTouch
        return when {
            near(box.left, box.top) -> Drag.TOP_LEFT
            near(box.right, box.top) -> Drag.TOP_RIGHT
            near(box.left, box.bottom) -> Drag.BOTTOM_LEFT
            near(box.right, box.bottom) -> Drag.BOTTOM_RIGHT
            box.contains(x, y) -> Drag.MOVE
            else -> Drag.NONE
        }
    }

    private fun moveBy(dx: Float, dy: Float) {
        val picture = bitmap ?: return
        val w = picture.width.toFloat()
        val h = picture.height.toFloat()
        when (drag) {
            Drag.MOVE -> {
                val nx = (crop.left + dx).coerceIn(0f, w - crop.width())
                val ny = (crop.top + dy).coerceIn(0f, h - crop.height())
                crop.offsetTo(nx, ny)
            }
            Drag.TOP_LEFT -> {
                crop.left = (crop.left + dx).coerceIn(0f, crop.right - minSide)
                crop.top = (crop.top + dy).coerceIn(0f, crop.bottom - minSide)
            }
            Drag.TOP_RIGHT -> {
                crop.right = (crop.right + dx).coerceIn(crop.left + minSide, w)
                crop.top = (crop.top + dy).coerceIn(0f, crop.bottom - minSide)
            }
            Drag.BOTTOM_LEFT -> {
                crop.left = (crop.left + dx).coerceIn(0f, crop.right - minSide)
                crop.bottom = (crop.bottom + dy).coerceIn(crop.top + minSide, h)
            }
            Drag.BOTTOM_RIGHT -> {
                crop.right = (crop.right + dx).coerceIn(crop.left + minSide, w)
                crop.bottom = (crop.bottom + dy).coerceIn(crop.top + minSide, h)
            }
            Drag.NONE -> Unit
        }
        crop.set(max(0f, crop.left), max(0f, crop.top), min(w, crop.right), min(h, crop.bottom))
    }

    private companion object {
        const val HANDLE_TOUCH_DP = 28f
        const val HANDLE_RADIUS_DP = 7f
        const val MIN_SIDE_PX = 48f
        const val DIM_ALPHA = 140
    }
}
