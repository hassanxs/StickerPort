package pk.org.x.stickerport.ui.editor

import android.graphics.Bitmap
import android.widget.ImageView

/** Shows a still sticker, or plays a moving one in a loop, in the given image views. */
class FramePlayer(private val views: List<ImageView>) {

    private var frames: List<Bitmap>? = null
    private var durations: IntArray? = null
    private var index = 0
    private val tick = object : Runnable {
        override fun run() {
            val list = frames ?: return
            index = (index + 1) % list.size
            views.forEach { it.setImageBitmap(list[index]) }
            views.first().postDelayed(this, delayOf(index))
        }
    }

    private fun delayOf(i: Int): Long = (durations?.getOrNull(i) ?: StickerAnimator.FRAME_MS).toLong()

    /** Plays [moving] (each frame for its [times] entry, in ms) when there is one, else shows [still]. */
    fun show(moving: List<Bitmap>?, still: Bitmap?, times: IntArray? = null) {
        if (moving === frames && moving != null) return
        stop()
        frames = moving?.takeIf { it.isNotEmpty() }
        durations = times
        val first = frames?.first() ?: still
        views.forEach { it.setImageBitmap(first) }
        if (frames != null) views.first().postDelayed(tick, delayOf(0))
    }

    fun stop() {
        views.first().removeCallbacks(tick)
        frames = null
        index = 0
    }
}
