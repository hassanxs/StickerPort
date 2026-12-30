package pk.org.x.stickerport.ui.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View

/**
 * Touch-up for a picture's see-through parts. One finger paints on [mask] (ALPHA_8, the picture's
 * size): [erasing] makes parts see-through, otherwise brings them back. Two fingers zoom and move.
 * The removed parts stay faintly visible so they can be painted back.
 */
class BrushView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    /** Called before a stroke changes the mask (to keep an undo copy) and after it ends. */
    var onStrokeStart: (() -> Unit)? = null
    var onStrokeEnd: (() -> Unit)? = null

    var erasing = true
    /** Brush width on screen, in pixels. */
    var brushPx = DEFAULT_BRUSH_DP * resources.displayMetrics.density

    private var picture: Bitmap? = null
    private var mask: Bitmap? = null
    private var maskCanvas: Canvas? = null

    private val fit = Matrix()
    private val zoom = Matrix()
    private val toView = Matrix()
    private val toBitmap = Matrix()

    private val picturePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val ghostPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = GHOST_ALPHA }
    private val maskPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val checkerPaint = Paint().apply { shader = checkerShader(CHECKER_DP * resources.displayMetrics.density) }
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeWidth = resources.displayMetrics.density * 2
        setShadowLayer(2f, 0f, 0f, Color.BLACK)
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private var painting = false
    private var multiTouch = false
    private var lastX = 0f
    private var lastY = 0f
    private var cursorX = -1f
    private var cursorY = -1f
    private var lastFocusX = 0f
    private var lastFocusY = 0f

    private val scaler = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val current = currentScale()
            val factor = (current * detector.scaleFactor).coerceIn(1f, MAX_ZOOM) / current
            zoom.postScale(factor, factor, detector.focusX, detector.focusY)
            updateMatrices()
            return true
        }
    })

    /** Shows [picture] with [mask] applied; the view paints into [mask] directly. */
    fun setImages(picture: Bitmap, mask: Bitmap) {
        val sameSize = this.picture?.let { it.width == picture.width && it.height == picture.height } == true
        this.picture = picture
        this.mask = mask
        maskCanvas = Canvas(mask)
        if (!sameSize) zoom.reset()
        layoutPicture()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutPicture()
    }

    private fun layoutPicture() {
        val bmp = picture ?: return
        if (width == 0 || height == 0) return
        fit.setRectToRect(RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat()), RectF(0f, 0f, width.toFloat(), height.toFloat()), Matrix.ScaleToFit.CENTER)
        updateMatrices()
    }

    private fun updateMatrices() {
        toView.set(fit)
        toView.postConcat(zoom)
        toView.invert(toBitmap)
        invalidate()
    }

    private fun currentScale(): Float = FloatArray(9).also { zoom.getValues(it) }[Matrix.MSCALE_X]

    override fun onDraw(canvas: Canvas) {
        val bmp = picture ?: return
        val alpha = mask ?: return
        val bounds = RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat()).also { toView.mapRect(it) }
        canvas.drawRect(bounds, checkerPaint)
        canvas.drawBitmap(bmp, toView, ghostPaint)
        val layer = canvas.saveLayer(bounds, null)
        canvas.drawBitmap(bmp, toView, picturePaint)
        canvas.drawBitmap(alpha, toView, maskPaint)
        canvas.restoreToCount(layer)
        if (painting && cursorX >= 0) canvas.drawCircle(cursorX, cursorY, brushPx / 2, cursorPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (picture == null) return false
        scaler.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> startStroke(event.x, event.y)
            MotionEvent.ACTION_POINTER_DOWN -> startPan(event)
            MotionEvent.ACTION_MOVE -> if (multiTouch) pan(event) else continueStroke(event.x, event.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> endTouch()
        }
        return true
    }

    private fun startStroke(x: Float, y: Float) {
        multiTouch = false
        painting = true
        onStrokeStart?.invoke()
        lastX = x
        lastY = y
        paintLine(x, y, x, y)
    }

    private fun continueStroke(x: Float, y: Float) {
        if (!painting) return
        paintLine(lastX, lastY, x, y)
        lastX = x
        lastY = y
    }

    private fun startPan(event: MotionEvent) {
        multiTouch = true
        painting = false
        lastFocusX = focusX(event)
        lastFocusY = focusY(event)
        invalidate()
    }

    private fun pan(event: MotionEvent) {
        val fx = focusX(event)
        val fy = focusY(event)
        zoom.postTranslate(fx - lastFocusX, fy - lastFocusY)
        lastFocusX = fx
        lastFocusY = fy
        updateMatrices()
    }

    private fun endTouch() {
        painting = false
        multiTouch = false
        cursorX = -1f
        invalidate()
        onStrokeEnd?.invoke() // after a pan too: the first finger may have painted a dot before the second came
    }

    private fun paintLine(x0: Float, y0: Float, x1: Float, y1: Float) {
        val target = maskCanvas ?: return
        val points = floatArrayOf(x0, y0, x1, y1).also { toBitmap.mapPoints(it) }
        strokePaint.strokeWidth = brushPx / (currentScale() * FloatArray(9).also { fit.getValues(it) }[Matrix.MSCALE_X])
        strokePaint.xfermode = if (erasing) CLEAR else null
        strokePaint.color = Color.BLACK // only the alpha counts on an ALPHA_8 mask
        if (x0 == x1 && y0 == y1) {
            strokePaint.style = Paint.Style.FILL
            target.drawCircle(points[0], points[1], strokePaint.strokeWidth / 2, strokePaint)
            strokePaint.style = Paint.Style.STROKE
        } else {
            target.drawLine(points[0], points[1], points[2], points[3], strokePaint)
        }
        cursorX = x1
        cursorY = y1
        invalidate()
    }

    private fun focusX(event: MotionEvent) = (0 until event.pointerCount).map { event.getX(it) }.average().toFloat()

    private fun focusY(event: MotionEvent) = (0 until event.pointerCount).map { event.getY(it) }.average().toFloat()

    private companion object {
        const val DEFAULT_BRUSH_DP = 28f
        const val MAX_ZOOM = 6f
        const val GHOST_ALPHA = 60
        const val CHECKER_DP = 8f
        val CLEAR = PorterDuffXfermode(PorterDuff.Mode.CLEAR)

        /** Grey squares that show where the sticker is see-through. */
        fun checkerShader(cell: Float): Shader {
            val size = (cell * 2).toInt().coerceAtLeast(2)
            val tile = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(tile)
            c.drawColor(Color.rgb(0xF2, 0xF2, 0xF2))
            val dark = Paint().apply { color = Color.rgb(0xD6, 0xD6, 0xD6) }
            c.drawRect(0f, 0f, size / 2f, size / 2f, dark)
            c.drawRect(size / 2f, size / 2f, size.toFloat(), size.toFloat(), dark)
            return BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }
}
