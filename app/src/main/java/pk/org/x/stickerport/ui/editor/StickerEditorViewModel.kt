package pk.org.x.stickerport.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.RectF
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The editor's tabs. */
enum class EditorTool { CROP, BACKGROUND, TEXT, OUTLINE }

data class EditorState(
    /** A sticker of words only, with no picture. */
    val textOnly: Boolean = false,
    val source: Bitmap? = null,
    val loadFailed: Boolean = false,
    val crop: RectF? = null,
    val look: StickerLook = StickerLook(),
    val cutting: Boolean = false,
    val preview: Bitmap? = null,
    val tool: EditorTool = EditorTool.CROP,
    val erasing: Boolean = true,
    /** Changes whenever the mask is replaced or changed outside the brush, so the brush view shows it. */
    val maskVersion: Int = 0,
    val canUndo: Boolean = false,
    val removedSome: Boolean = false
)

sealed class EditorEvent {
    object CutoutDownloading : EditorEvent()
    object CutoutUnavailable : EditorEvent()
    object NoSubject : EditorEvent()
    data class Saved(val file: File) : EditorEvent()
}

private fun fullCrop(bitmap: Bitmap) = RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())

/** Holds one sticker being made, so edits survive rotation; the finished sticker is a 512 px PNG. */
class StickerEditorViewModel(context: Context) : ViewModel() {

    private val appContext = context.applicationContext
    private val _state = MutableStateFlow(EditorState())
    val state: StateFlow<EditorState> = _state.asStateFlow()
    private val _events = Channel<EditorEvent>(Channel.BUFFERED)
    val events: Flow<EditorEvent> = _events.receiveAsFlow()

    val masks = MaskEditor()
    private var started = false
    private var cutoutCache: Bitmap? = null
    private var renderJob: Job? = null

    /** Opens a picture to edit; only the first call counts. */
    fun load(uri: Uri) {
        if (started) return
        started = true
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) { decode(uri) }
            if (bitmap == null) {
                _state.value = EditorState(loadFailed = true)
                return@launch
            }
            masks.reset(bitmap.width, bitmap.height)
            _state.value = EditorState(source = bitmap, crop = fullCrop(bitmap))
            refresh()
        }
    }

    /** Starts a sticker of words; only the first call counts. */
    fun startText() {
        if (started) return
        started = true
        _state.value = EditorState(
            textOnly = true,
            tool = EditorTool.TEXT,
            look = StickerLook(outline = true, textColor = StickerColors.all[2])
        )
    }

    fun setTool(tool: EditorTool) = _state.update { it.copy(tool = tool) }

    fun setCrop(crop: RectF) {
        _state.update { it.copy(crop = crop) }
        refresh()
    }

    /** Changes the words, font, colours or outline. */
    fun updateLook(change: (StickerLook) -> StickerLook) {
        _state.update { it.copy(look = change(it.look)) }
        refresh()
    }

    fun setErasing(erasing: Boolean) = _state.update { it.copy(erasing = erasing) }

    fun strokeStarted() = masks.keepUndo()

    fun strokeEnded() {
        masks.markTouched()
        _state.update { it.copy(canUndo = masks.canUndo, removedSome = masks.touched) }
        refresh()
    }

    fun undo() {
        if (masks.undo()) maskChanged()
    }

    fun startOver() {
        masks.startOver()
        maskChanged()
    }

    private fun maskChanged() {
        _state.update { it.copy(maskVersion = it.maskVersion + 1, canUndo = masks.canUndo, removedSome = masks.touched) }
        refresh()
    }

    /** Cuts the main subject out automatically, on the phone; the brush can fix the result. */
    fun removeBackground() {
        val source = _state.value.source ?: return
        if (_state.value.cutting) return
        _state.update { it.copy(cutting = true) }
        viewModelScope.launch {
            val alpha = cutoutCache ?: cutOut(source)?.also { cutoutCache = it }
            _state.update { it.copy(cutting = false) }
            if (alpha != null) {
                masks.keepOnly(alpha)
                maskChanged()
            }
        }
    }

    private suspend fun cutOut(source: Bitmap): Bitmap? {
        val cut = SubjectCutout.cut(appContext, source) { _events.trySend(EditorEvent.CutoutDownloading) }
        if (cut == null) {
            _events.send(EditorEvent.CutoutUnavailable)
            return null
        }
        val empty = withContext(Dispatchers.Default) { StickerRenderer.isInvisible(cut) }
        if (empty) {
            _events.send(EditorEvent.NoSubject)
            return null
        }
        return cut.extractAlpha()
    }

    /** Turns the picture a quarter to the right. */
    fun rotate() = turn { _, h -> Matrix().apply { postRotate(QUARTER_TURN); postTranslate(h.toFloat(), 0f) } }

    /** Mirrors the picture left to right. */
    fun flip() = turn { w, _ -> Matrix().apply { postScale(-1f, 1f); postTranslate(w.toFloat(), 0f) } }

    private fun turn(matrixFor: (Int, Int) -> Matrix) {
        val current = _state.value
        val source = current.source ?: return
        if (current.cutting) return
        val matrix = matrixFor(source.width, source.height)
        val turned = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        val crop = RectF(current.crop ?: fullCrop(source)).also { matrix.mapRect(it) }
        crop.intersect(0f, 0f, turned.width.toFloat(), turned.height.toFloat())
        masks.transform(matrix)
        cutoutCache = null
        _state.update {
            it.copy(source = turned, crop = crop, maskVersion = it.maskVersion + 1, canUndo = masks.canUndo)
        }
        refresh()
    }

    /** Draws the preview again, a moment after the last change. */
    private fun refresh() {
        val current = _state.value
        renderJob?.cancel()
        if (current.textOnly) {
            renderJob = viewModelScope.launch {
                delay(RENDER_DELAY_MS)
                val preview = if (current.look.caption.isBlank()) {
                    null
                } else {
                    withContext(Dispatchers.Default) { StickerRenderer.renderText(current.look) }
                }
                _state.update { it.copy(preview = preview) }
            }
            return
        }
        val source = current.source ?: return
        val crop = current.crop ?: return
        val mask = masks.snapshot()
        renderJob = viewModelScope.launch {
            delay(RENDER_DELAY_MS)
            val preview = withContext(Dispatchers.Default) { StickerRenderer.renderEdited(source, crop, mask, current.look) }
            _state.update { it.copy(preview = preview) }
        }
    }

    /** Writes the finished sticker as a PNG in the cache and reports it. */
    fun save() {
        viewModelScope.launch {
            renderJob?.join()
            val preview = _state.value.preview ?: return@launch
            val file = withContext(Dispatchers.IO) {
                val dir = File(appContext.cacheDir, "edits").apply { mkdirs() }
                File(dir, "edit_${System.currentTimeMillis()}.png").also { out ->
                    out.outputStream().use { preview.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
                }
            }
            _events.send(EditorEvent.Saved(file))
        }
    }

    private fun decode(uri: Uri): Bitmap? = try {
        val source = if (uri.scheme == "file") {
            ImageDecoder.createSource(File(requireNotNull(uri.path)))
        } else {
            ImageDecoder.createSource(appContext.contentResolver, uri)
        }
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > MAX_SIDE) decoder.setTargetSampleSize((longest + MAX_SIDE - 1) / MAX_SIDE)
        }.copy(Bitmap.Config.ARGB_8888, false)
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val MAX_SIDE = 1600
        const val PNG_QUALITY = 100
        const val QUARTER_TURN = 90f
        const val RENDER_DELAY_MS = 80L
    }
}
