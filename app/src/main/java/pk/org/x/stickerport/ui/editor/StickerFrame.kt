package pk.org.x.stickerport.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.annotation.StringRes
import pk.org.x.stickerport.R

/** An emoji that is part of a frame, in the sticker's 512 px space. */
data class Ornament(val emoji: String, val x: Float, val y: Float, val size: Float, val angle: Float = 0f)

/** What a frame draws behind the words. */
enum class FrameShape { NONE, CARD, ROUND }

/**
 * A frame around a sticker's words or picture, which fit inside [box]; the frame stays still while
 * the words move.
 */
enum class StickerFrame(
    @StringRes val label: Int,
    val box: RectF,
    val shape: FrameShape = FrameShape.NONE,
    val ornaments: List<Ornament> = emptyList()
) {
    NONE(R.string.frame_none, RectF(0f, 0f, 512f, 512f)),
    CARD(R.string.frame_card, RectF(44f, 44f, 468f, 468f), FrameShape.CARD),
    ROUND(R.string.frame_round, RectF(70f, 120f, 442f, 392f), FrameShape.ROUND),
    MOON(
        R.string.frame_moon, RectF(36f, 156f, 476f, 492f),
        ornaments = listOf(Ornament("🌙", 92f, 90f, 124f, -20f), Ornament("⭐", 420f, 66f, 56f), Ornament("✨", 454f, 146f, 46f))
    ),
    MOSQUE(
        R.string.frame_mosque, RectF(36f, 176f, 476f, 492f),
        ornaments = listOf(Ornament("🕌", 256f, 92f, 140f), Ornament("✨", 102f, 66f, 46f), Ornament("✨", 410f, 66f, 46f))
    ),
    STARS(
        R.string.frame_stars, RectF(48f, 104f, 464f, 408f),
        ornaments = listOf(
            Ornament("⭐", 58f, 56f, 58f, -15f), Ornament("✨", 454f, 58f, 58f),
            Ornament("✨", 58f, 456f, 58f), Ornament("⭐", 454f, 456f, 58f, 15f)
        )
    ),
    HEARTS(
        R.string.frame_hearts, RectF(40f, 112f, 472f, 400f),
        ornaments = listOf(
            Ornament("❤️", 64f, 64f, 70f, -20f), Ornament("💕", 446f, 66f, 66f, 15f),
            Ornament("💍", 70f, 448f, 64f, -10f), Ornament("❤️", 448f, 450f, 56f, 15f)
        )
    ),
    FLOWERS(
        R.string.frame_flowers, RectF(40f, 112f, 472f, 400f),
        ornaments = listOf(
            Ornament("🌸", 62f, 62f, 64f), Ornament("🌹", 448f, 64f, 70f, 20f),
            Ornament("🌹", 64f, 448f, 70f, -20f), Ornament("🌸", 450f, 450f, 64f)
        )
    ),
    FLAG(
        R.string.frame_flag, RectF(36f, 156f, 476f, 492f),
        ornaments = listOf(Ornament("🇵🇰", 100f, 84f, 100f, -12f), Ornament("🇵🇰", 412f, 84f, 100f, 12f))
    ),
    PARTY(
        R.string.frame_party, RectF(36f, 156f, 476f, 492f),
        ornaments = listOf(Ornament("🎉", 86f, 84f, 100f, -15f), Ornament("🎊", 426f, 84f, 100f, 15f))
    );

    /** The words get the whole sticker. */
    val isFull: Boolean get() = this == NONE
}

/** Draws a frame around the words or picture of a sticker. */
object FramePainter {
    private const val CORNER_PX = 84f
    private const val BORDER_PX = 10f
    private const val MAX_FIT_SCALE = 1.5f

    /** The visible part of [sticker] (or [part] of it) made as big as fits [box], centred there. */
    fun fitInto(sticker: Bitmap, box: RectF, part: Rect? = null): Bitmap {
        val bounds = part ?: StickerRenderer.visibleBounds(sticker) ?: return sticker
        val scale = minOf(box.width() / bounds.width(), box.height() / bounds.height(), MAX_FIT_SCALE)
        val w = bounds.width() * scale
        val h = bounds.height() * scale
        val dest = RectF(box.centerX() - w / 2, box.centerY() - h / 2, box.centerX() + w / 2, box.centerY() + h / 2)
        val out = Bitmap.createBitmap(sticker.width, sticker.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(sticker, bounds, dest, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    /** The smallest box holding what can be seen in any of [stickers]; null when nothing can. */
    fun unionBounds(stickers: List<Bitmap>): Rect? {
        var all: Rect? = null
        stickers.forEach { sticker ->
            StickerRenderer.visibleBounds(sticker)?.let { box -> all = all?.apply { union(box) } ?: Rect(box) }
        }
        return all
    }

    /** [words] (a whole 512 px sticker, maybe one frame of moving words) inside [look]'s frame. */
    fun compose(words: Bitmap, look: StickerLook): Bitmap {
        val frame = look.frame
        if (frame.isFull) return words
        val size = StickerRenderer.SIZE.toFloat()
        val out = Bitmap.createBitmap(words.width, words.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = look.frameColor }
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = StickerColors.edgeFor(look.frameColor)
            style = Paint.Style.STROKE
            strokeWidth = BORDER_PX
        }
        val inset = BORDER_PX
        when (frame.shape) {
            FrameShape.CARD -> RectF(inset, inset, size - inset, size - inset).let {
                canvas.drawRoundRect(it, CORNER_PX, CORNER_PX, fill)
                canvas.drawRoundRect(it, CORNER_PX, CORNER_PX, border)
            }
            FrameShape.ROUND -> {
                canvas.drawCircle(size / 2, size / 2, size / 2 - inset, fill)
                canvas.drawCircle(size / 2, size / 2, size / 2 - inset, border)
            }
            FrameShape.NONE -> Unit
        }
        canvas.drawBitmap(words, 0f, 0f, null)
        frame.ornaments.forEach {
            DecorationPainter.drawEmoji(canvas, Decoration.Emoji(it.emoji, it.x, it.y, it.size, it.angle))
        }
        return out
    }
}
