package pk.org.x.stickerport.ui.editor

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Draws comic bubbles: white with a black edge, words wrapped inside. */
object BubblePainter {
    private const val PAD_RATIO = 0.14f
    private const val TEXT_RATIO = 0.16f
    private const val MIN_TEXT_PX = 14f
    private const val EDGE_PX = 5f
    private const val CORNER_RATIO = 0.3f
    private const val TAIL_RATIO = 0.22f
    private const val SPIKES = 14
    private const val SPIKE_DEPTH = 0.16f
    private const val LINE_GAP = 1.1f
    private const val TAIL_POSITION = 0.28f
    private const val TAIL_WIDTH = 0.55f
    private const val URDU_SCALE = 1.5f

    fun draw(canvas: Canvas, bubble: Decoration.Bubble) {
        val text = textPaint(bubble.size, bubble.text)
        val maxTextWidth = bubble.size * (1 - 2 * PAD_RATIO)
        val lines = StickerRenderer.TextLayout.wrap(bubble.text.ifBlank { " " }, text, maxTextWidth)
        val lineHeight = text.fontMetrics.let { it.descent - it.ascent } * LINE_GAP
        val bodyHeight = lines.size * lineHeight + 2 * bubble.size * PAD_RATIO
        val body = RectF(-bubble.size / 2, -bodyHeight / 2, bubble.size / 2, bodyHeight / 2)

        canvas.save()
        canvas.translate(bubble.x, bubble.y)
        canvas.rotate(bubble.angle)
        val shape = when (bubble.style) {
            BubbleStyle.SPEECH -> speech(body, bubble.size)
            BubbleStyle.THOUGHT -> thought(body, bubble.size)
            BubbleStyle.SHOUT -> shout(body)
        }
        canvas.drawPath(shape, fill())
        canvas.drawPath(shape, edge())
        if (bubble.style == BubbleStyle.THOUGHT) drawThoughtDots(canvas, body, bubble.size)
        var y = -lines.size * lineHeight / 2 - text.fontMetrics.ascent
        lines.forEach { line ->
            canvas.drawText(line, 0f, y, text)
            y += lineHeight
        }
        canvas.restore()
    }

    private fun speech(body: RectF, size: Float): Path {
        val corner = body.height().coerceAtMost(body.width()) * CORNER_RATIO
        val shape = Path().apply { addRoundRect(body, corner, corner, Path.Direction.CW) }
        val tail = size * TAIL_RATIO
        val baseX = body.left + body.width() * TAIL_POSITION
        val tailPath = Path().apply {
            moveTo(baseX - tail * TAIL_WIDTH, body.bottom - EDGE_PX)
            lineTo(baseX - tail * TAIL_WIDTH, body.bottom + tail)
            lineTo(baseX + tail * TAIL_WIDTH, body.bottom - EDGE_PX)
            close()
        }
        shape.op(tailPath, Path.Op.UNION)
        return shape
    }

    private fun thought(body: RectF, size: Float) = Path().apply {
        addOval(RectF(body).apply { inset(-size * 0.06f, -size * 0.06f) }, Path.Direction.CW)
    }

    private fun drawThoughtDots(canvas: Canvas, body: RectF, size: Float) {
        val r1 = size * 0.06f
        val r2 = size * 0.035f
        val x = body.left + body.width() * 0.2f
        listOf(Triple(x, body.bottom + size * 0.1f, r1), Triple(x - size * 0.09f, body.bottom + size * 0.2f, r2)).forEach { (cx, cy, r) ->
            canvas.drawCircle(cx, cy, r, fill())
            canvas.drawCircle(cx, cy, r, edge())
        }
    }

    /** A jagged burst around the words. */
    private fun shout(body: RectF) = Path().apply {
        val rx = body.width() / 2 * 1.12f
        val ry = body.height() / 2 * 1.25f
        val points = SPIKES * 2
        for (i in 0 until points) {
            val angle = 2 * PI * i / points
            val depth = if (i % 2 == 0) 1f else 1 - SPIKE_DEPTH * 2
            val px = (rx * depth * cos(angle)).toFloat()
            val py = (ry * depth * sin(angle)).toFloat()
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    }

    /** Urdu words get the Naskh font, a little larger: Nastaliq's tall shapes would spill out of the bubble. */
    private fun textPaint(size: Float, words: String) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        val urdu = StickerFont.hasUrduLetters(words)
        color = Color.BLACK
        typeface = if (urdu) StickerFont.NASKH.typeface else Typeface.create("sans-serif-black", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
        textSize = (size * TEXT_RATIO * (if (urdu) URDU_SCALE else 1f)).coerceAtLeast(MIN_TEXT_PX)
    }

    private fun fill() = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    private fun edge() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = EDGE_PX
        strokeJoin = Paint.Join.ROUND
    }
}
