package pk.org.x.stickerport.ui.editor

import android.graphics.Bitmap
import pk.org.x.stickerport.engine.encoder.AnimatedWebpEncoder
import java.io.File

/**
 * A sticker as the editor shows it: [base] without decorations (the Draw tab draws them live on top),
 * [preview] with them, and [frames] when the words move.
 */
data class Composed(val base: Bitmap? = null, val preview: Bitmap? = null, val frames: List<Bitmap>? = null)

/** Puts the editor's work together into a finished sticker, and writes it to a file. */
object StickerComposer {
    private const val WEBP_QUALITY = 90
    private const val PNG_QUALITY = 100

    /** The sticker for [state]; [mask] is the editor's mask, or null while nothing was removed. */
    fun compose(state: EditorState, mask: Bitmap?): Composed = if (state.textOnly) composeText(state) else composePicture(state, mask)

    private fun composeText(state: EditorState): Composed {
        val look = state.look
        if (look.caption.isBlank()) return Composed()
        val still = StickerRenderer.renderText(look.copy(motion = TextMotion.NONE))
        val frames = if (look.motion == TextMotion.NONE) {
            null
        } else {
            StickerAnimator.frames(look) { DecorationPainter.apply(it, state.decorations) }
        }
        return Composed(still, frames?.first() ?: DecorationPainter.apply(still, state.decorations), frames)
    }

    private fun composePicture(state: EditorState, mask: Bitmap?): Composed {
        val source = state.source
        val crop = state.crop
        val base = if (source != null && crop != null) StickerRenderer.renderEdited(source, crop, mask, state.look) else null
        return if (base == null) Composed() else Composed(base, DecorationPainter.apply(base, state.decorations))
    }

    /** Writes [sticker] into [dir]: an animated WebP when it moves, else a PNG. Null if encoding failed. */
    fun write(sticker: Composed, dir: File): File? {
        dir.mkdirs()
        val stamp = System.currentTimeMillis()
        val frames = sticker.frames
        val preview = sticker.preview
        return when {
            frames != null -> writeFrames(frames, File(dir, "edit_$stamp.webp"))
            preview != null -> File(dir, "edit_$stamp.png").also { out ->
                out.outputStream().use { preview.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
            }
            else -> null
        }
    }

    private fun writeFrames(frames: List<Bitmap>, out: File): File? {
        val bytes = AnimatedWebpEncoder().encode(frames.toTypedArray(), IntArray(frames.size) { StickerAnimator.FRAME_MS }, WEBP_QUALITY)
        return bytes?.let { out.apply { writeBytes(it) } }
    }
}
