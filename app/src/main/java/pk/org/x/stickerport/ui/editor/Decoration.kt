package pk.org.x.stickerport.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF

/** Something drawn or placed on top of a sticker, in the sticker's own 512 px space. */
sealed class Decoration {
    /** A pen line through [points]. */
    data class Stroke(val points: List<PointF>, val color: Int, val width: Float) : Decoration()

    /** An emoji centred at ([x], [y]), [size] px tall, turned by [angle] degrees. */
    data class Emoji(val text: String, val x: Float, val y: Float, val size: Float, val angle: Float) : Decoration()

    /** A speech, thought or shout bubble with [text] inside, [size] px wide, centred at ([x], [y]). */
    data class Bubble(
        val text: String,
        val style: BubbleStyle,
        val x: Float,
        val y: Float,
        val size: Float,
        val angle: Float
    ) : Decoration()
}

enum class BubbleStyle { SPEECH, THOUGHT, SHOUT }

/** Emojis and bubbles can be moved, resized and turned; pen lines cannot. */
val Decoration.isPlaceable: Boolean get() = this !is Decoration.Stroke

/** Where a placeable decoration is, and how big: (x, y, size, angle); null for pen lines. */
fun Decoration.placement(): FloatArray? = when (this) {
    is Decoration.Emoji -> floatArrayOf(x, y, size, angle)
    is Decoration.Bubble -> floatArrayOf(x, y, size, angle)
    is Decoration.Stroke -> null
}

/** The same decoration at a new place, size and angle. */
fun Decoration.placed(x: Float, y: Float, size: Float, angle: Float): Decoration = when (this) {
    is Decoration.Emoji -> copy(x = x, y = y, size = size, angle = angle)
    is Decoration.Bubble -> copy(x = x, y = y, size = size, angle = angle)
    is Decoration.Stroke -> this
}

/** Draws decorations on a canvas or a finished sticker. */
object DecorationPainter {

    /** A copy of [sticker] with [items] drawn on top, or [sticker] itself when there are none. */
    fun apply(sticker: Bitmap, items: List<Decoration>): Bitmap {
        if (items.isEmpty()) return sticker
        val out = sticker.copy(Bitmap.Config.ARGB_8888, true)
        draw(Canvas(out), items)
        return out
    }

    fun draw(canvas: Canvas, items: List<Decoration>) {
        items.forEach { item ->
            when (item) {
                is Decoration.Stroke -> drawStroke(canvas, item)
                is Decoration.Emoji -> drawEmoji(canvas, item)
                is Decoration.Bubble -> BubblePainter.draw(canvas, item)
            }
        }
    }

    fun drawStroke(canvas: Canvas, stroke: Decoration.Stroke) {
        val first = stroke.points.firstOrNull() ?: return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = stroke.color
            strokeWidth = stroke.width
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            style = if (stroke.points.size == 1) Paint.Style.FILL else Paint.Style.STROKE
        }
        if (stroke.points.size == 1) {
            canvas.drawCircle(first.x, first.y, stroke.width / 2, paint)
            return
        }
        val path = Path().apply {
            moveTo(first.x, first.y)
            stroke.points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        canvas.drawPath(path, paint)
    }

    fun drawEmoji(canvas: Canvas, emoji: Decoration.Emoji) {
        val paint = emojiPaint(emoji.size)
        val metrics = paint.fontMetrics
        canvas.save()
        canvas.rotate(emoji.angle, emoji.x, emoji.y)
        canvas.drawText(emoji.text, emoji.x, emoji.y - (metrics.ascent + metrics.descent) / 2, paint)
        canvas.restore()
    }

    fun emojiPaint(size: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        textAlign = Paint.Align.CENTER
    }
}
