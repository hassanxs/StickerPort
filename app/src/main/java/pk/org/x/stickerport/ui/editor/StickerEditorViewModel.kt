package pk.org.x.stickerport.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.RectF
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class EditorState(
    val source: Bitmap? = null,
    val loadFailed: Boolean = false,
    val crop: RectF? = null,
    val look: StickerLook = StickerLook(),
    val removeBackground: Boolean = false,
    val cutting: Boolean = false,
    val preview: Bitmap? = null
)

sealed class EditorEvent {
    object CutoutDownloading : EditorEvent()
    object CutoutUnavailable : EditorEvent()
    object NoSubject : EditorEvent()
    data class Saved(val file: File) : EditorEvent()
}

/** Holds one picture being edited, so edits survive rotation; the finished sticker is a 512 px PNG. */
class StickerEditorViewModel(context: Context) : ViewModel() {

    private val appContext = context.applicationContext
    private val _state = MutableStateFlow(EditorState())
    val state: StateFlow<EditorState> = _state.asStateFlow()
    private val _events = Channel<EditorEvent>(Channel.BUFFERED)
    val events: Flow<EditorEvent> = _events.receiveAsFlow()

    private var loadedUri: Uri? = null
    private var cutout: Pair<RectF, Bitmap?>? = null // the crop it was made for, and the result
    private var renderJob: Job? = null

    fun load(uri: Uri) {
        if (loadedUri == uri) return
        loadedUri = uri
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) { decode(uri) }
            _state.value = if (bitmap == null) {
                EditorState(loadFailed = true)
            } else {
                EditorState(source = bitmap, crop = RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat()))
            }
            refresh()
        }
    }

    fun setCrop(crop: RectF) {
        _state.update { it.copy(crop = crop) }
        refresh()
    }

    fun setOutline(on: Boolean) {
        _state.update { it.copy(look = it.look.copy(outline = on)) }
        refresh()
    }

    fun setCaption(text: String) {
        _state.update { it.copy(look = it.look.copy(caption = text.trim())) }
        refresh()
    }

    fun toggleCaptionPlace() {
        _state.update { it.copy(look = it.look.copy(captionOnTop = !it.look.captionOnTop)) }
        refresh()
    }

    fun setRemoveBackground(on: Boolean) {
        _state.update { it.copy(removeBackground = on) }
        refresh()
    }

    /** Draws the preview again; a background cut-out is made once per crop. */
    private fun refresh() {
        val current = _state.value
        val source = current.source ?: return
        val crop = current.crop ?: return
        renderJob?.cancel()
        renderJob = viewModelScope.launch {
            val picture = withContext(Dispatchers.Default) { StickerRenderer.crop(source, crop) }
            val shown = if (current.removeBackground) cutoutFor(crop, picture) ?: return@launch else picture
            val preview = withContext(Dispatchers.Default) { StickerRenderer.render(shown, current.look) }
            _state.update { it.copy(preview = preview) }
        }
    }

    private suspend fun cutoutFor(crop: RectF, picture: Bitmap): Bitmap? {
        cutout?.takeIf { it.first == crop }?.let { return it.second }
        _state.update { it.copy(cutting = true) }
        val cut = SubjectCutout.cut(appContext, picture) { _events.trySend(EditorEvent.CutoutDownloading) }
        val trimmed = cut?.let {
            withContext(Dispatchers.Default) { if (StickerRenderer.isInvisible(it)) null else StickerRenderer.trimTransparent(it) }
        }
        _state.update { it.copy(cutting = false) }
        if (trimmed == null) {
            _events.send(if (cut == null) EditorEvent.CutoutUnavailable else EditorEvent.NoSubject)
            _state.update { it.copy(removeBackground = false) }
            refresh()
        } else {
            cutout = crop to trimmed
        }
        return trimmed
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
    }
}
