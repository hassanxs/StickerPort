package pk.org.x.stickerport.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

/** The frames of an animated text sticker: one loop of [FRAME_COUNT] frames, [FRAME_MS] each. */
object StickerAnimator {
    const val FRAME_COUNT = 24
    const val FRAME_MS = 50
    private const val SIZE = StickerRenderer.SIZE
    private const val ROOM = 0.84f // the words shrink a little so they stay inside while they move
    private const val BOUNCE_PX = 44f
    private const val WIGGLE_DEGREES = 9f
    private const val POP_PART = 0.4f
    private const val BACK = 1.70158f

    /** Every frame of [look]'s motion, each finished by [finish] (decorations are drawn there). */
    fun frames(look: StickerLook, finish: (Bitmap) -> Bitmap = { it }): List<Bitmap> {
        val still = look.copy(motion = TextMotion.NONE)
        val bases = if (look.motion == TextMotion.COLOURS) {
            StickerColors.all.map { StickerRenderer.renderText(still.copy(textColor = it)) }
        } else {
            listOf(StickerRenderer.renderText(still))
        }
        return List(FRAME_COUNT) { i ->
            val t = i.toFloat() / FRAME_COUNT
            val base = if (look.motion == TextMotion.COLOURS) bases[(t * bases.size).toInt() % bases.size] else bases[0]
            finish(frame(base, look.motion, t))
        }
    }

    private fun frame(base: Bitmap, motion: TextMotion, t: Float): Bitmap {
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val half = SIZE / 2f
        val m = Matrix()
        when (motion) {
            TextMotion.BOUNCE -> {
                m.postScale(ROOM, ROOM, half, half)
                m.postTranslate(0f, BOUNCE_PX * (1 - 2 * abs(sin(2 * PI * t)).toFloat()) * 0.5f)
            }
            TextMotion.WIGGLE -> {
                m.postScale(ROOM, ROOM, half, half)
                m.postRotate(WIGGLE_DEGREES * sin(2 * PI * t).toFloat(), half, half)
            }
            TextMotion.POP -> {
                val s = if (t < POP_PART) easeOutBack(t / POP_PART) else 1f
                m.postScale(ROOM * s, ROOM * s, half, half)
            }
            TextMotion.COLOURS, TextMotion.NONE -> Unit
        }
        Canvas(out).drawBitmap(base, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    /** Grows past full size and settles back, like something popping in. */
    private fun easeOutBack(x: Float): Float {
        val c3 = BACK + 1
        return 1 + c3 * (x - 1).pow(3) + BACK * (x - 1).pow(2)
    }
}
