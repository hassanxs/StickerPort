package pk.org.x.stickerport.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** The frames of an animated text sticker: one loop of [FRAME_COUNT] frames, [FRAME_MS] each. */
object StickerAnimator {
    const val FRAME_COUNT = 24
    const val FRAME_MS = 50
    private const val SIZE = StickerRenderer.SIZE
    private const val ROOM = 0.84f // the words shrink a little so they stay inside while they move
    private const val OPAQUE = 255
    private val SHOWING_START = mapOf(TextMotion.TYPING to 0.75f, TextMotion.SLIDE to 0.5f, TextMotion.DROP to 0.6f, TextMotion.POP to 0.6f)

    /** Every frame of [look]'s motion, each finished by [finish] (the frame and decorations are drawn there). */
    fun frames(look: StickerLook, finish: (Bitmap) -> Bitmap = { it }): List<Bitmap> {
        val still = look.copy(motion = TextMotion.NONE)
        val bases = if (look.motion == TextMotion.COLOURS) {
            StickerColors.rainbow.map { StickerRenderer.renderText(still.copy(textColor = it)) }
        } else {
            listOf(StickerRenderer.renderText(still))
        }
        val lines = if (look.motion == TextMotion.TYPING) TextLines.of(bases[0]) else emptyList()
        val scene = Scene(look.frame.box, StickerFont.hasUrduLetters(look.caption), lines)
        return List(FRAME_COUNT) { i ->
            // motions that come in from nothing start the loop with the words showing, for the first frame
            val t = (i.toFloat() / FRAME_COUNT + (SHOWING_START[look.motion] ?: 0f)) % 1f
            val base = bases[(t * bases.size).toInt() % bases.size]
            finish(frame(base, look.motion, t, scene))
        }
    }

    /** What a motion needs to know about the words: where they sit, which way they read, their lines. */
    private class Scene(val box: RectF, val rightToLeft: Boolean, val lines: List<Rect>)

    private fun frame(base: Bitmap, motion: TextMotion, t: Float, scene: Scene): Bitmap {
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        when (motion) {
            TextMotion.TYPING -> Typing.draw(canvas, base, t, scene, paint)
            TextMotion.WAVE -> Wave.draw(canvas, base, t, scene.box, paint)
            else -> {
                paint.alpha = if (motion == TextMotion.NEON) Neon.alpha(t) else OPAQUE
                val m = Matrix()
                MOVES[motion]?.invoke(m, t, scene.box)
                canvas.drawBitmap(base, m, paint)
            }
        }
        return out
    }

    /** How each simple motion places the words at time t (0 to 1), turning around the frame's middle. */
    private val MOVES: Map<TextMotion, (Matrix, Float, RectF) -> Unit> = mapOf(
        TextMotion.BOUNCE to { m, t, b ->
            m.postScale(ROOM, ROOM, b.centerX(), b.centerY())
            m.postTranslate(0f, Moves.BOUNCE_PX * (1 - 2 * abs(sin(2 * PI * t)).toFloat()) * 0.5f)
        },
        TextMotion.WIGGLE to { m, t, b ->
            m.postScale(ROOM, ROOM, b.centerX(), b.centerY())
            m.postRotate(Moves.WIGGLE_DEGREES * sin(2 * PI * t).toFloat(), b.centerX(), b.centerY())
        },
        TextMotion.POP to { m, t, b ->
            val s = if (t < Moves.ENTER_PART) Moves.easeOutBack(t / Moves.ENTER_PART) else 1f
            m.postScale(ROOM * s, ROOM * s, b.centerX(), b.centerY())
        },
        TextMotion.SLIDE to { m, t, b ->
            m.postScale(ROOM, ROOM, b.centerX(), b.centerY())
            m.postTranslate(Moves.slideX(t), 0f)
        },
        TextMotion.DROP to { m, t, b ->
            m.postScale(ROOM, ROOM, b.centerX(), b.centerY())
            val y = if (t < Moves.ENTER_PART) -SIZE * (1 - Moves.bounceOut(t / Moves.ENTER_PART)) else 0f
            m.postTranslate(0f, y)
        },
        TextMotion.HEARTBEAT to { m, t, b ->
            val s = ROOM * (1 + Moves.BEAT * Moves.beat(t))
            m.postScale(s, s, b.centerX(), b.centerY())
        },
        TextMotion.SWING to { m, t, b ->
            m.postScale(ROOM, ROOM, b.centerX(), b.centerY())
            m.postRotate(Moves.SWING_DEGREES * sin(2 * PI * t).toFloat(), b.centerX(), b.top)
        },
        TextMotion.JELLY to { m, t, b ->
            val squash = Moves.JELLY * sin(4 * PI * t).toFloat()
            m.postScale(ROOM * (1 + squash), ROOM * (1 - squash), b.centerX(), b.bottom)
        },
        TextMotion.SHAKE to { m, t, b ->
            m.postScale(ROOM, ROOM, b.centerX(), b.centerY())
            m.postRotate(Moves.SHAKE_DEGREES * sin(2 * PI * Moves.SHAKES * t + 1).toFloat(), b.centerX(), b.centerY())
            m.postTranslate(Moves.SHAKE_PX * sin(2 * PI * Moves.SHAKES * t).toFloat(), 0f)
        },
        TextMotion.FLIP to { m, t, b ->
            val turn = abs(cos(2 * PI * t).toFloat()).coerceAtLeast(Moves.THINNEST)
            m.postScale(ROOM * turn, ROOM, b.centerX(), b.centerY())
        },
        TextMotion.NEON to { m, _, b -> m.postScale(ROOM, ROOM, b.centerX(), b.centerY()) }
    )

    private object Moves {
        const val BOUNCE_PX = 44f
        const val WIGGLE_DEGREES = 9f
        const val SWING_DEGREES = 12f
        const val SHAKE_DEGREES = 3f
        const val SHAKE_PX = 12f
        const val SHAKES = 6
        const val JELLY = 0.1f
        const val BEAT = 0.14f
        const val THINNEST = 0.04f
        const val ENTER_PART = 0.4f
        private const val SLIDE_IN = 0.3f
        private const val SLIDE_OUT = 0.85f
        private const val BACK = 1.70158f
        private const val BEAT_ONE = 0.15f
        private const val BEAT_TWO_START = 0.25f
        private const val BEAT_TWO_END = 0.4f
        private const val BOUNCE_N = 7.5625f
        private const val BOUNCE_D = 2.75f

        /** In from the right, a rest, then out to the left. */
        fun slideX(t: Float): Float = when {
            t < SLIDE_IN -> SIZE * (1 - easeOutBack(t / SLIDE_IN))
            t < SLIDE_OUT -> 0f
            else -> -SIZE * ((t - SLIDE_OUT) / (1 - SLIDE_OUT)).pow(2)
        }

        /** Two quick beats, then a rest. */
        fun beat(t: Float): Float = when {
            t < BEAT_ONE -> sin(PI * t / BEAT_ONE).toFloat()
            t in BEAT_TWO_START..BEAT_TWO_END -> sin(PI * (t - BEAT_TWO_START) / (BEAT_TWO_END - BEAT_TWO_START)).toFloat()
            else -> 0f
        }

        /** Grows past full size and settles back, like something popping in. */
        fun easeOutBack(x: Float): Float {
            val c3 = BACK + 1
            return 1 + c3 * (x - 1).pow(3) + BACK * (x - 1).pow(2)
        }

        /** Falls and bounces to a stop. */
        @Suppress("MagicNumber") // the standard bounce curve
        fun bounceOut(x: Float): Float = when {
            x < 1 / BOUNCE_D -> BOUNCE_N * x * x
            x < 2 / BOUNCE_D -> (x - 1.5f / BOUNCE_D).let { BOUNCE_N * it * it + 0.75f }
            x < 2.5f / BOUNCE_D -> (x - 2.25f / BOUNCE_D).let { BOUNCE_N * it * it + 0.9375f }
            else -> (x - 2.625f / BOUNCE_D).let { BOUNCE_N * it * it + 0.984375f }
        }
    }

    /** A neon sign: lit, with a flicker now and then. */
    private object Neon {
        private val DIM_FRAMES = setOf(3, 5, 14)
        private const val DIM = 70

        fun alpha(t: Float): Int = if ((t * FRAME_COUNT).toInt() in DIM_FRAMES) DIM else OPAQUE
    }

    /** The words appear a line at a time, letter by letter, from the side they are read from. */
    private object Typing {
        private const val WRITING_PART = 0.7f

        fun draw(canvas: Canvas, base: Bitmap, t: Float, scene: Scene, paint: Paint) {
            val lines = scene.lines
            val rightToLeft = scene.rightToLeft
            val total = lines.sumOf { it.width() }.toFloat()
            var left = total * (t / WRITING_PART).coerceAtMost(1f)
            for (line in lines) {
                if (left <= 0f) break
                val shown = left.coerceAtMost(line.width().toFloat())
                left -= shown
                canvas.save()
                if (rightToLeft) {
                    canvas.clipRect(line.right - shown, line.top.toFloat(), line.right.toFloat(), line.bottom.toFloat())
                } else {
                    canvas.clipRect(line.left.toFloat(), line.top.toFloat(), line.left + shown, line.bottom.toFloat())
                }
                canvas.drawBitmap(base, 0f, 0f, paint)
                canvas.restore()
            }
        }
    }

    /** A ripple runs through the words, a thin slice at a time. */
    private object Wave {
        private const val SLICE_PX = 2
        private const val HEIGHT_PX = 16f
        private const val WAVES = 1.5f

        fun draw(canvas: Canvas, base: Bitmap, t: Float, box: RectF, paint: Paint) {
            // slices move by whole pixels, so their edges meet without seams; smoothing comes after
            val waved = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
            val slices = Canvas(waved)
            val src = Rect()
            val dst = Rect()
            for (x in 0 until SIZE step SLICE_PX) {
                val dy = (HEIGHT_PX * sin(2 * PI * (WAVES * x / SIZE - t))).roundToInt()
                src.set(x, 0, x + SLICE_PX, SIZE)
                dst.set(x, dy, x + SLICE_PX, SIZE + dy)
                slices.drawBitmap(base, src, dst, null)
            }
            canvas.scale(ROOM, ROOM, box.centerX(), box.centerY())
            canvas.drawBitmap(waved, 0f, 0f, paint)
        }
    }
}

/** Finds the lines of words in a picture: bands of rows with something drawn, and how wide each is. */
internal object TextLines {
    private const val GAP_ROWS = 6
    private const val SEEN_ALPHA = 24
    private const val ALPHA_SHIFT = 24

    fun of(picture: Bitmap): List<Rect> {
        val w = picture.width
        val h = picture.height
        val pixels = IntArray(w * h).also { picture.getPixels(it, 0, w, 0, 0, w, h) }
        val lines = mutableListOf<Rect>()
        var current: Rect? = null
        var empty = 0
        for (y in 0 until h) {
            val row = inkOfRow(pixels, y, w)
            if (row == null) {
                empty++
                if (empty > GAP_ROWS) current = null
            } else {
                empty = 0
                val line = current ?: Rect(row.first, y, row.second, y + 1).also { lines += it }
                line.union(row.first, y, row.second, y + 1)
                current = line
            }
        }
        return lines
    }

    private fun inkOfRow(pixels: IntArray, y: Int, w: Int): Pair<Int, Int>? {
        var first = -1
        var last = -1
        for (x in 0 until w) {
            if (pixels[y * w + x] ushr ALPHA_SHIFT > SEEN_ALPHA) {
                if (first < 0) first = x
                last = x
            }
        }
        return if (first < 0) null else first to last + 1
    }
}
