package pk.org.x.stickerport.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Draws edited stickers: the cropped (or cut out) picture, a die-cut outline and words. */
object StickerRenderer {
    const val SIZE = 512
    private const val OUTLINE_PX = 12f
    private const val OUTLINE_STEPS = 24
    private const val MARGIN_PX = 8f
    private const val CAPTION_MAX_PX = 76f
    private const val CAPTION_MIN_PX = 28f
    private const val EDGE_RATIO = 0.16f
    private const val ALPHA_VISIBLE = 16

    /** The part of [source] inside [crop] (in [source]'s pixels), as a new bitmap. */
    fun crop(source: Bitmap, crop: RectF): Bitmap {
        val r = Rect(crop.left.roundToInt(), crop.top.roundToInt(), crop.right.roundToInt(), crop.bottom.roundToInt())
        r.intersect(0, 0, source.width, source.height)
        return Bitmap.createBitmap(source, r.left, r.top, r.width().coerceAtLeast(1), r.height().coerceAtLeast(1))
    }

    /** [source] made see-through wherever [mask] (an ALPHA_8 bitmap of the same size) is. */
    fun applyMask(source: Bitmap, mask: Bitmap): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        // An ALPHA_8 bitmap is drawn as coverage, which DST_IN ignores; as ARGB its alpha does the masking.
        val alpha = mask.copy(Bitmap.Config.ARGB_8888, false)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        Canvas(out).drawBitmap(alpha, null, Rect(0, 0, out.width, out.height), paint)
        alpha.recycle()
        return out
    }

    /** [picture] without its see-through edges, so a cut-out subject fills the sticker. */
    fun trimTransparent(picture: Bitmap): Bitmap {
        val box = visibleBounds(picture) ?: return picture
        return Bitmap.createBitmap(picture, box.left, box.top, box.width(), box.height())
    }

    /** True when no pixel of [picture] can be seen. */
    fun isInvisible(picture: Bitmap): Boolean = visibleBounds(picture) == null

    internal fun visibleBounds(picture: Bitmap): Rect? {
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
        if (look.outline) drawOutline(canvas, picture, dest, look.outlineColor)
        canvas.drawBitmap(picture, null, dest, paint)
        if (look.caption.isNotBlank()) drawCaption(canvas, look, look.caption, look.captionOnTop)
        if (look.topCaption.isNotBlank()) drawCaption(canvas, look, look.topCaption, onTop = true)
        return out
    }

    /** An edited picture as a finished sticker: masked, cropped, trimmed; null when everything was erased. */
    fun renderEdited(source: Bitmap, crop: RectF, mask: Bitmap?, look: StickerLook): Bitmap? {
        val base = if (mask != null) applyMask(source, mask) else source
        val cropped = crop(base, crop)
        val picture = when {
            mask == null -> cropped
            isInvisible(cropped) -> return null
            else -> trimTransparent(cropped)
        }
        return render(picture, look)
    }

    /** A sticker of words alone, as big as they fit. */
    fun renderText(look: StickerLook): Bitmap {
        val box = look.frame.box
        val art = TextLayout.draw(look.caption.trim(), look, SIZE, box.width() / box.height())
        val full = render(trimTransparent(art), look.copy(caption = "", topCaption = ""))
        return if (look.frame.isFull) full else FramePainter.fitInto(full, look.frame.box)
    }

    /** A border that follows the picture's shape: its silhouette stamped in a ring around it. */
    private fun drawOutline(canvas: Canvas, picture: Bitmap, dest: RectF, color: Int) {
        val mask = picture.extractAlpha()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        repeat(OUTLINE_STEPS) { i ->
            val angle = 2 * Math.PI * i / OUTLINE_STEPS
            val shifted = RectF(dest).apply { offset((OUTLINE_PX * cos(angle)).toFloat(), (OUTLINE_PX * sin(angle)).toFloat()) }
            canvas.drawBitmap(mask, null, shifted, paint)
        }
        canvas.drawBitmap(mask, null, dest, paint)
        mask.recycle()
    }

    /** One line of words with an edge, shrunk until it fits the width. */
    private fun drawCaption(canvas: Canvas, look: StickerLook, caption: String, onTop: Boolean) {
        val text = caption.trim()
        val fill = TextLayout.fillPaint(look).apply { textSize = CAPTION_MAX_PX }
        val maxWidth = SIZE - 2 * (MARGIN_PX + OUTLINE_PX)
        while (fill.textSize > CAPTION_MIN_PX && fill.measureText(text) > maxWidth) fill.textSize -= 2f
        val shown = if (fill.measureText(text) > maxWidth) {
            text.take(fill.breakText(text, true, maxWidth - fill.measureText("…"), null)) + "…"
        } else {
            text
        }
        val edge = TextLayout.edgePaint(fill, look)
        val metrics = fill.fontMetrics
        val y = if (onTop) {
            MARGIN_PX + edge.strokeWidth - metrics.ascent
        } else {
            SIZE - MARGIN_PX - edge.strokeWidth - metrics.descent
        }
        canvas.drawText(shown, SIZE / 2f, y, edge)
        canvas.drawText(shown, SIZE / 2f, y, fill)
    }

    /** Lays out and draws words that fill a square. */
    internal object TextLayout {
        const val MAX_LINES = 5
        private const val MAX_PX = 220f
        private const val MIN_PX = 36f
        private const val STEP_PX = 4f
        private const val LINE_GAP = 0.08f

        fun fillPaint(look: StickerLook) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = look.textColor
            typeface = look.font.typeface
            textAlign = Paint.Align.CENTER
        }

        fun edgePaint(fill: Paint, look: StickerLook) = Paint(fill).apply {
            color = StickerColors.edgeFor(look.textColor)
            style = Paint.Style.STROKE
            strokeWidth = fill.textSize * EDGE_RATIO
            strokeJoin = Paint.Join.ROUND
        }

        /** [text] as big as fits a square of [size], laid out for a space [wide] times as wide as it is tall. */
        fun draw(text: String, look: StickerLook, size: Int, wide: Float = 1f): Bitmap {
            val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            if (text.isEmpty()) return out
            val fill = fillPaint(look)
            val room = size - 2 * (MARGIN_PX + OUTLINE_PX)
            val roomHigh = room / wide.coerceAtLeast(1f)
            var lines = emptyList<String>()
            fill.textSize = MAX_PX
            val byInk = look.font.isUrdu
            while (fill.textSize >= MIN_PX) {
                lines = wrap(text, fill, room)
                if (fits(lines, fill, room, roomHigh, byInk)) break
                fill.textSize -= STEP_PX
            }
            if (byInk) return drawByInk(out, lines.take(MAX_LINES), fill, look)
            val edge = edgePaint(fill, look)
            val metrics = fill.fontMetrics
            val lineHeight = (metrics.descent - metrics.ascent) * (1 + LINE_GAP)
            var y = (size - blockHeight(fill, lines.size)) / 2 - metrics.ascent
            val canvas = Canvas(out)
            lines.take(MAX_LINES).forEach { line ->
                canvas.drawText(line, size / 2f, y, edge)
                canvas.drawText(line, size / 2f, y, fill)
                y += lineHeight
            }
            return out
        }

        private fun fits(lines: List<String>, fill: Paint, room: Float, roomHigh: Float, byInk: Boolean): Boolean {
            val height = if (byInk) inkHeight(lines, fill) else blockHeight(fill, lines.size)
            val edge = if (byInk) fill.textSize * EDGE_RATIO else 0f
            return lines.size <= MAX_LINES && height <= roomHigh &&
                lines.all { (if (byInk) inkOf(it, fill).width() + edge else fill.measureText(it)) <= room }
        }

        /**
         * Urdu fonts keep a lot of empty room above and below their letters for Nastaliq's stacked
         * shapes, so their lines are sized and spaced by the letters actually drawn.
         */
        private fun drawByInk(out: Bitmap, lines: List<String>, fill: Paint, look: StickerLook): Bitmap {
            val edge = edgePaint(fill, look)
            val canvas = Canvas(out)
            var top = (out.height - inkHeight(lines, fill)) / 2 + edge.strokeWidth / 2
            // centred on the letters, not their advance: Nastaliq strokes reach past it
            fill.textAlign = Paint.Align.LEFT
            edge.textAlign = Paint.Align.LEFT
            lines.forEach { line ->
                val ink = inkOf(line, fill)
                val baseline = top - ink.top
                val x = out.width / 2f - ink.exactCenterX()
                canvas.drawText(line, x, baseline, edge)
                canvas.drawText(line, x, baseline, fill)
                top += ink.height() + edge.strokeWidth + fill.textSize * LINE_GAP
            }
            return out
        }

        private fun inkHeight(lines: List<String>, fill: Paint): Float {
            if (lines.isEmpty()) return 0f
            val edge = fill.textSize * EDGE_RATIO
            return lines.sumOf { inkOf(it, fill).height().toDouble() }.toFloat() +
                lines.size * edge + (lines.size - 1) * fill.textSize * LINE_GAP
        }

        /** The letters' bounds as drawn from x = 0, whatever the paint's alignment. */
        private fun inkOf(line: String, fill: Paint) = Rect().also {
            Paint(fill).apply { textAlign = Paint.Align.LEFT }.getTextBounds(line, 0, line.length, it)
        }

        private fun blockHeight(fill: Paint, lineCount: Int): Float {
            val m = fill.fontMetrics
            return (m.descent - m.ascent) * (lineCount + (lineCount - 1) * LINE_GAP)
        }

        /** Words on as few lines as fit [width]; a word too long for a line keeps a line of its own. */
        fun wrap(text: String, paint: Paint, width: Float): List<String> {
            val lines = mutableListOf<String>()
            text.lines().forEach { paragraph ->
                var line = ""
                paragraph.split(' ').filter { it.isNotEmpty() }.forEach { word ->
                    val joined = if (line.isEmpty()) word else "$line $word"
                    if (line.isNotEmpty() && paint.measureText(joined) > width) {
                        lines += line
                        line = word
                    } else {
                        line = joined
                    }
                }
                if (line.isNotEmpty()) lines += line
            }
            return lines
        }
    }
}
