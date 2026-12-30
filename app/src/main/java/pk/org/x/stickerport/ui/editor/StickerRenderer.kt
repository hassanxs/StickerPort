package pk.org.x.stickerport.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** What the editor puts on a sticker besides the picture. */
data class StickerLook(val outline: Boolean = false, val caption: String = "", val captionOnTop: Boolean = false)

/** Draws edited stickers: the cropped (or cut out) picture, a white die-cut outline and a caption. */
object StickerRenderer {
    const val SIZE = 512
    private const val OUTLINE_PX = 12f
    private const val OUTLINE_STEPS = 24
    private const val MARGIN_PX = 8f
    private const val CAPTION_MAX_PX = 76f
    private const val CAPTION_MIN_PX = 28f
    private const val CAPTION_STROKE_RATIO = 0.16f
    private const val ALPHA_VISIBLE = 16

    /** The part of [source] inside [crop] (in [source]'s pixels), as a new bitmap. */
    fun crop(source: Bitmap, crop: RectF): Bitmap {
        val r = Rect(crop.left.roundToInt(), crop.top.roundToInt(), crop.right.roundToInt(), crop.bottom.roundToInt())
        r.intersect(0, 0, source.width, source.height)
        return Bitmap.createBitmap(source, r.left, r.top, r.width().coerceAtLeast(1), r.height().coerceAtLeast(1))
    }

    /** [picture] without its see-through edges, so a cut-out subject fills the sticker. */
    fun trimTransparent(picture: Bitmap): Bitmap {
        val box = visibleBounds(picture) ?: return picture
        return Bitmap.createBitmap(picture, box.left, box.top, box.width(), box.height())
    }

    /** True when no pixel of [picture] can be seen. */
    fun isInvisible(picture: Bitmap): Boolean = visibleBounds(picture) == null

    private fun visibleBounds(picture: Bitmap): Rect? {
        val w = picture.width
        val pixels = IntArray(w * picture.height).also { picture.getPixels(it, 0, w, 0, 0, w, picture.height) }
        var box: Rect? = null
        for (i in pixels.indices) {
            if (Color.alpha(pixels[i]) <= ALPHA_VISIBLE) continue
            val x = i % w
            val y = i / w
            box = box?.apply { union(x, y) } ?: Rect(x, y, x, y)
        }
        // Rect.union keeps right/bottom exclusive of the last pixel, so widen by one.
        return box?.apply { right += 1; bottom += 1 }
    }

    /** The finished 512 x 512 sticker. */
    fun render(picture: Bitmap, look: StickerLook): Bitmap {
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val pad = MARGIN_PX + if (look.outline) OUTLINE_PX else 0f
        val room = SIZE - 2 * pad
        val scale = minOf(room / picture.width, room / picture.height)
        val w = picture.width * scale
        val h = picture.height * scale
        val dest = RectF((SIZE - w) / 2, (SIZE - h) / 2, (SIZE + w) / 2, (SIZE + h) / 2)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        if (look.outline) drawOutline(canvas, picture, dest)
        canvas.drawBitmap(picture, null, dest, paint)
        if (look.caption.isNotBlank()) drawCaption(canvas, look.caption.trim(), look.captionOnTop)
        return out
    }

    /** A white border that follows the picture's shape: its silhouette stamped in a ring around it. */
    private fun drawOutline(canvas: Canvas, picture: Bitmap, dest: RectF) {
        val mask = picture.extractAlpha()
        val white = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        repeat(OUTLINE_STEPS) { i ->
            val angle = 2 * Math.PI * i / OUTLINE_STEPS
            val shifted = RectF(dest).apply { offset((OUTLINE_PX * cos(angle)).toFloat(), (OUTLINE_PX * sin(angle)).toFloat()) }
            canvas.drawBitmap(mask, null, shifted, white)
        }
        canvas.drawBitmap(mask, null, dest, white)
        mask.recycle()
    }

    /** Bold white text with a dark edge, shrunk until it fits the width. */
    private fun drawCaption(canvas: Canvas, text: String, onTop: Boolean) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            textSize = CAPTION_MAX_PX
        }
        val maxWidth = SIZE - 2 * (MARGIN_PX + OUTLINE_PX)
        while (fill.textSize > CAPTION_MIN_PX && fill.measureText(text) > maxWidth) fill.textSize -= 2f
        val shown = if (fill.measureText(text) > maxWidth) {
            text.take(fill.breakText(text, true, maxWidth - fill.measureText("…"), null)) + "…"
        } else {
            text
        }
        val edge = Paint(fill).apply {
            color = Color.argb(255, 0x23, 0x1A, 0x4A)
            style = Paint.Style.STROKE
            strokeWidth = fill.textSize * CAPTION_STROKE_RATIO
            strokeJoin = Paint.Join.ROUND
        }
        val metrics = fill.fontMetrics
        val y = if (onTop) MARGIN_PX + edge.strokeWidth - metrics.ascent else SIZE - MARGIN_PX - edge.strokeWidth - metrics.descent
        canvas.drawText(shown, SIZE / 2f, y, edge)
        canvas.drawText(shown, SIZE / 2f, y, fill)
    }
}
