package pk.org.x.stickerport.ui.editor

import android.graphics.Bitmap
import android.graphics.Rect
import pk.org.x.stickerport.engine.encoder.AnimatedWebpEncoder
import java.io.File

/**
 * A sticker as the editor shows it: [base] without decorations (the Draw tab draws them live on top),
 * [preview] with them, and [frames] when the words move.
 */
data class Composed(
    val base: Bitmap? = null,
    val preview: Bitmap? = null,
    val frames: List<Bitmap>? = null,
    /** How long each of [frames] shows, in ms; null means [StickerAnimator.FRAME_MS] each. */
    val durations: IntArray? = null
)

/** Puts the editor's work together into a finished sticker, and writes it to a file. */
object StickerComposer {
    private const val WEBP_QUALITY = 90
    private const val PNG_QUALITY = 100
    private var count = 0

    /**
     * The sticker for [state]; [mask] is the editor's mask, or null while nothing was removed, and
     * [moving] the frames of a GIF or video being edited.
     */
    fun compose(state: EditorState, mask: Bitmap?, moving: FrameSet? = null): Composed = when {
        state.textOnly -> composeText(state)
        moving != null -> composeMoving(state, moving)
        else -> composePicture(state, mask)
    }

    /** Every frame cropped, with words, outline, frame and decorations, keeping its own timing. */
    private fun composeMoving(state: EditorState, moving: FrameSet): Composed {
        val crop = state.crop ?: return Composed()
        val look = state.look
        val plain = moving.frames.mapNotNull { StickerRenderer.renderEdited(it.bitmap, crop, null, look) }
        if (plain.size != moving.frames.size || plain.isEmpty()) return Composed()
        // one size and place for every frame, so the picture does not jump inside the frame
        val bounds = if (look.frame.isFull) null else FramePainter.unionBounds(plain)
        val framed = plain.map { framed(it, look, bounds) }
        val frames = framed.map { DecorationPainter.apply(it, state.decorations) }
        return Composed(framed.first(), frames.first(), frames, moving.frames.map { it.durationMs }.toIntArray())
    }

    /** Words alone; with names, the first name goes under them. */
    private fun composeText(state: EditorState): Composed {
        if (state.look.caption.isBlank()) return Composed()
        val look = state.look.withName(state.names.firstOrNull().orEmpty())
        val still = FramePainter.compose(StickerRenderer.renderText(look.copy(motion = TextMotion.NONE)), look)
        val frames = if (look.motion == TextMotion.NONE) {
            null
        } else {
            StickerAnimator.frames(look) { DecorationPainter.apply(FramePainter.compose(it, look), state.decorations) }
        }
        return Composed(still, frames?.first() ?: DecorationPainter.apply(still, state.decorations), frames)
    }

    private fun composePicture(state: EditorState, mask: Bitmap?): Composed {
        val source = state.source
        val crop = state.crop
        val plain = if (source != null && crop != null) StickerRenderer.renderEdited(source, crop, mask, state.look) else null
        val base = plain?.let { framed(it, state.look) }
        return if (base == null) Composed() else Composed(base, DecorationPainter.apply(base, state.decorations))
    }

    /** A finished picture sticker made smaller to sit inside [look]'s frame; [bounds] is the part to keep. */
    private fun framed(sticker: Bitmap, look: StickerLook, bounds: Rect? = null): Bitmap {
        if (look.frame.isFull) return sticker
        return FramePainter.compose(FramePainter.fitInto(sticker, look.frame.box, bounds), look)
    }

    /** Writes [sticker] into [dir]: an animated WebP when it moves, else a PNG. Null if encoding failed. */
    fun write(sticker: Composed, dir: File): File? {
        dir.mkdirs()
        val stamp = "${System.currentTimeMillis()}_${count++}" // several stickers can be written in one millisecond
        val frames = sticker.frames
        val preview = sticker.preview
        return when {
            frames != null -> writeFrames(frames, sticker.durations, File(dir, "edit_$stamp.webp"))
            preview != null -> File(dir, "edit_$stamp.png").also { out ->
                out.outputStream().use { preview.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
            }
            else -> null
        }
    }

    private fun writeFrames(frames: List<Bitmap>, durations: IntArray?, out: File): File? {
        val times = durations ?: IntArray(frames.size) { StickerAnimator.FRAME_MS }
        val bytes = AnimatedWebpEncoder().encode(frames.toTypedArray(), times, WEBP_QUALITY)
        return bytes?.let { out.apply { writeBytes(it) } }
    }
}
