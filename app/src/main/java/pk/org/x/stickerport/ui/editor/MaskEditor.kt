package pk.org.x.stickerport.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint

/**
 * Which parts of the picture stay: an ALPHA_8 bitmap the picture's size, opaque where the picture
 * shows. The brush paints into [mask] itself; this keeps undo copies and applies whole changes.
 */
class MaskEditor {

    var mask: Bitmap? = null
        private set

    /** False while nothing was removed, so the picture is used as it is. */
    var touched = false
        private set

    private val undoStack = ArrayDeque<Pair<Bitmap, Boolean>>()
    val canUndo: Boolean get() = undoStack.isNotEmpty()

    /** A fresh mask that keeps all of a [width] x [height] picture. */
    fun reset(width: Int, height: Int) {
        mask = opaque(width, height)
        touched = false
        undoStack.clear()
    }

    /** Keeps a copy to go back to, before the mask changes. */
    fun keepUndo() {
        val current = mask ?: return
        undoStack.addLast(current.copy(Bitmap.Config.ALPHA_8, false) to touched)
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
    }

    /** Marks the mask as changed after a brush stroke. */
    fun markTouched() {
        touched = true
    }

    fun undo(): Boolean {
        val (previous, wasTouched) = undoStack.removeLastOrNull() ?: return false
        mask?.let { copyInto(previous, it) }
        touched = wasTouched
        return true
    }

    /** Back to the whole picture; can be undone. */
    fun startOver() {
        val current = mask ?: return
        keepUndo()
        current.eraseColor(Color.BLACK)
        touched = false
    }

    /** Keeps only what [alpha] (an ALPHA_8 bitmap the mask's size) shows, such as an automatic cut-out. */
    fun keepOnly(alpha: Bitmap) {
        val current = mask ?: return
        keepUndo()
        copyInto(alpha, current)
        touched = true
    }

    /** Turns or mirrors the mask with the picture; undo copies no longer fit and are dropped. */
    fun transform(matrix: Matrix) {
        val current = mask ?: return
        val turned = Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, false)
        mask = (if (turned.config == Bitmap.Config.ALPHA_8) turned else turned.extractAlpha()).copy(Bitmap.Config.ALPHA_8, true)
        undoStack.clear()
    }

    /** A copy safe to read on another thread, or null while nothing was removed. */
    fun snapshot(): Bitmap? = if (touched) mask?.copy(Bitmap.Config.ALPHA_8, false) else null

    private companion object {
        const val MAX_UNDO = 12

        fun opaque(width: Int, height: Int): Bitmap =
            Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8).apply { eraseColor(Color.BLACK) }

        /**
         * Makes [to] a copy of [from]. An ALPHA_8 bitmap is drawn as coverage over what is there, so [to]
         * is cleared first and [from] drawn on top.
         */
        fun copyInto(from: Bitmap, to: Bitmap) {
            to.eraseColor(Color.TRANSPARENT)
            Canvas(to).drawBitmap(from, null, android.graphics.Rect(0, 0, to.width, to.height), Paint(Paint.FILTER_BITMAP_FLAG))
        }
    }
}
