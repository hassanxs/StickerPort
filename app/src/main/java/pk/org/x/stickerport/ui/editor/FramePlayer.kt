package pk.org.x.stickerport.ui.editor

import android.graphics.Bitmap
import android.widget.ImageView

/** Shows a still sticker, or plays a moving one in a loop, in the given image views. */
class FramePlayer(private val views: List<ImageView>) {

    private var frames: List<Bitmap>? = null
    private var index = 0
    private val tick = object : Runnable {
        override fun run() {
            val list = frames ?: return
            index = (index + 1) % list.size
            views.forEach { it.setImageBitmap(list[index]) }
            views.first().postDelayed(this, StickerAnimator.FRAME_MS.toLong())
        }
    }

    /** Plays [moving] when there is one, else shows [still]. */
    fun show(moving: List<Bitmap>?, still: Bitmap?) {
        if (moving === frames && moving != null) return
        stop()
        frames = moving?.takeIf { it.isNotEmpty() }
        val first = frames?.first() ?: still
        views.forEach { it.setImageBitmap(first) }
        if (frames != null) views.first().postDelayed(tick, StickerAnimator.FRAME_MS.toLong())
    }

    fun stop() {
        views.first().removeCallbacks(tick)
        frames = null
        index = 0
    }
}
