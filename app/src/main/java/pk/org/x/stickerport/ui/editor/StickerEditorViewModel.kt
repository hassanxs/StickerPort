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
import pk.org.x.stickerport.engine.decoder.VideoClip
import java.io.File

/** The editor's tabs. */
enum class EditorTool { CROP, BACKGROUND, DRAW, TEXT, OUTLINE }

data class EditorState(
    /** A sticker of words only, with no picture. */
    val textOnly: Boolean = false,
    val source: Bitmap? = null,
    val loadFailed: Boolean = false,
    val crop: RectF? = null,
    val look: StickerLook = StickerLook(),
    val cutting: Boolean = false,
    /** The finished sticker without decorations, for the Draw tab. */
    val base: Bitmap? = null,
    val preview: Bitmap? = null,
    /** The frames of a moving sticker (words that move, or an edited GIF or video), shown in a loop. */
    val frames: List<Bitmap>? = null,
    /** How long each of [frames] shows, in ms; null for moving words (even timing). */
    val frameTimes: IntArray? = null,
    /** A GIF, animated sticker or video clip is being edited. */
    val moving: Boolean = false,
    val decorations: List<Decoration> = emptyList(),
    val tool: EditorTool = EditorTool.CROP,
    val erasing: Boolean = true,
    /** Changes whenever the mask is replaced or changed outside the brush, so the brush view shows it. */
    val maskVersion: Int = 0,
    val canUndo: Boolean = false,
    val removedSome: Boolean = false,
    /** Text stickers: names, each put under the words of its own copy; the first one is shown. */
    val names: List<String> = emptyList(),
    /** The finished stickers are being written. */
    val saving: Boolean = false
)

sealed class EditorEvent {
    object CutoutDownloading : EditorEvent()
    object CutoutUnavailable : EditorEvent()
    object NoSubject : EditorEvent()
    /** Making [count] stickers, one for each name. */
    data class SavingMany(val count: Int) : EditorEvent()

    /** The finished stickers, with the words on each. */
    data class Saved(val files: List<File>, val words: List<String>) : EditorEvent()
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
    private var moving: FrameSet? = null
    private var renderJob: Job? = null

    /** Something was changed, so leaving without Done asks first. */
    var edited = false
        private set

    /**
     * Opens a picture, GIF, animated sticker or video ([clip] is the part to use) to edit; only the
     * first call counts.
     */
    fun load(uri: Uri, clip: VideoClip? = null) {
        if (started) return
        started = true
        viewModelScope.launch {
            val frames = AnimatedSource.load(appContext, uri, clip)
            moving = frames
            val bitmap = frames?.first ?: withContext(Dispatchers.IO) { decodePicture(appContext, uri) }
            if (bitmap == null) {
                _state.value = EditorState(loadFailed = true)
                return@launch
            }
            masks.reset(bitmap.width, bitmap.height)
            _state.value = EditorState(source = bitmap, crop = fullCrop(bitmap), moving = frames != null)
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
        edited = true
        _state.update { it.copy(crop = crop) }
        refresh()
    }

    /** Replaces the pen lines and emojis, after the Draw tab changed them. */
    fun setDecorations(items: List<Decoration>) {
        edited = true
        _state.update { it.copy(decorations = items) }
        refresh()
    }

    /** Changes the words, font, colours, motion or outline. */
    fun updateLook(change: (StickerLook) -> StickerLook) {
        edited = true
        _state.update { it.copy(look = change(it.look)) }
        refresh()
    }

    /** Puts [names] under the words, one sticker each; [look], a ready-made sticker, replaces the words being made. */
    fun setNames(names: List<String>, look: StickerLook? = null) {
        edited = true
        _state.update { it.copy(names = names, look = look ?: it.look) }
        refresh()
    }

    fun setErasing(erasing: Boolean) = _state.update { it.copy(erasing = erasing) }

    fun strokeEnded() {
        edited = true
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
        edited = true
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
        edited = true
        val current = _state.value
        val source = current.source ?: return
        if (current.cutting) return
        val matrix = matrixFor(source.width, source.height)
        val turned = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        val crop = RectF(current.crop ?: fullCrop(source)).also { matrix.mapRect(it) }
        crop.intersect(0f, 0f, turned.width.toFloat(), turned.height.toFloat())
        masks.transform(matrix)
        moving?.transform(matrix)
        cutoutCache = null
        _state.update {
            it.copy(source = turned, crop = crop, maskVersion = it.maskVersion + 1, canUndo = masks.canUndo)
        }
        refresh()
    }

    /** Draws the sticker again, a moment after the last change. */
    private fun refresh() {
        val current = _state.value
        if (!current.textOnly && current.source == null) return
        val mask = if (current.textOnly) null else masks.snapshot()
        renderJob?.cancel()
        val frames = moving
        renderJob = viewModelScope.launch {
            delay(if (frames != null) MOVING_RENDER_DELAY_MS else RENDER_DELAY_MS) // every frame is drawn again
            val made = withContext(Dispatchers.Default) { StickerComposer.compose(current, mask, frames) }
            _state.update { it.copy(base = made.base, preview = made.preview, frames = made.frames, frameTimes = made.durations) }
        }
    }

    /**
     * Writes the finished sticker (a PNG, or an animated WebP when it moves) and reports it; with
     * several names, one sticker for each.
     */
    fun save() {
        if (_state.value.saving) return
        viewModelScope.launch {
            renderJob?.join()
            val current = _state.value
            if (current.preview == null) return@launch
            _state.update { it.copy(saving = true) }
            val dir = File(appContext.cacheDir, "edits")
            val many = current.textOnly && current.names.size > 1
            if (many) _events.send(EditorEvent.SavingMany(current.names.size))
            val names = if (many) current.names else listOf(current.names.firstOrNull().orEmpty())
            val files = mutableListOf<File>()
            val words = mutableListOf<String>()
            names.forEach { name ->
                val made = if (many) {
                    withContext(Dispatchers.Default) { StickerComposer.compose(current.copy(names = listOf(name)), null) }
                } else {
                    Composed(current.base, current.preview, current.frames, current.frameTimes)
                }
                val file = withContext(Dispatchers.IO) { StickerComposer.write(made, dir) }
                if (file != null) {
                    files += file
                    val look = current.look.withName(name)
                    words += "${look.topCaption} ${look.caption}".trim()
                }
            }
            _state.update { it.copy(saving = false) }
            if (files.isNotEmpty()) _events.send(EditorEvent.Saved(files, words))
        }
    }

    private companion object {
        const val QUARTER_TURN = 90f
        const val RENDER_DELAY_MS = 80L
        const val MOVING_RENDER_DELAY_MS = 300L
    }
}

/** Opens a picture to edit, scaled down so its longest side is at most [MAX_PICTURE_SIDE]. */
private fun decodePicture(context: Context, uri: Uri): Bitmap? = try {
    val source = if (uri.scheme == "file") {
        ImageDecoder.createSource(File(requireNotNull(uri.path)))
    } else {
        ImageDecoder.createSource(context.contentResolver, uri)
    }
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.isMutableRequired = false
        val longest = maxOf(info.size.width, info.size.height)
        if (longest > MAX_PICTURE_SIDE) decoder.setTargetSampleSize((longest + MAX_PICTURE_SIDE - 1) / MAX_PICTURE_SIDE)
    }.copy(Bitmap.Config.ARGB_8888, false)
} catch (_: Exception) {
    null
}

private const val MAX_PICTURE_SIDE = 1600
