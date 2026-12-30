package pk.org.x.stickerport.ui.selection

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.local.AppPreferences
import pk.org.x.stickerport.data.local.entity.StickerEntity
import pk.org.x.stickerport.data.repository.PackEditor
import pk.org.x.stickerport.data.repository.StickerRepository
import pk.org.x.stickerport.engine.BatchPartitioner
import pk.org.x.stickerport.engine.StickerConversionEngine
import pk.org.x.stickerport.engine.StickerConversionResult
import pk.org.x.stickerport.utils.EmojiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

sealed class SelectionEvent {
    data class ShowMixedPackPrompt(val stickerId: Long, val targetIsAnimated: Boolean) : SelectionEvent()
    object NoUnexportedStickers : SelectionEvent()
    data class BatchesPrepared(val packId: String) : SelectionEvent()
    object PrepareFailed : SelectionEvent()
    object EmojisNeeded : SelectionEvent()
    data class StickersAdded(val added: Int, val failed: Int) : SelectionEvent()
}

data class SelectableSticker(
    val entity: StickerEntity,
    val isSelected: Boolean,
    val isInExportedBatch: Boolean = false
)

data class SelectionUiState(
    val isLoading: Boolean = true,
    val isPreparing: Boolean = false,
    val stickers: List<SelectableSticker> = emptyList(),
    val exportedBatchCount: Int = 0,
    /** Edit mode: taps open a sticker's options and stickers can be dragged into a new order. */
    val isEditing: Boolean = false,
    val isAdding: Boolean = false
) {
    val selectedCount: Int get() = stickers.count { it.isSelected }
    val newSelectedCount: Int get() = stickers.count { it.isSelected && !it.isInExportedBatch }
    val unexportedCount: Int get() = stickers.count { !it.isInExportedBatch }
    val newBatchSizes: List<Int>
        get() = BatchPartitioner.partition(stickers.filter { it.isSelected && !it.isInExportedBatch }).map { it.size }
    val canContinue: Boolean
        get() = !isPreparing && (newSelectedCount >= BatchPartitioner.MIN_STICKERS || (newSelectedCount == 0 && exportedBatchCount > 0))
}

class SelectionViewModel(
    private val repository: StickerRepository,
    private val preferences: AppPreferences,
    private val editor: PackEditor,
    private val engine: StickerConversionEngine,
    context: Context
) : ViewModel() {

    companion object {
        const val MIN_STICKERS = BatchPartitioner.MIN_STICKERS
        private const val STATUS_READY = "READY"
        private const val DEFAULT_EMOJI = "😀"
    }

    private val appContext = context.applicationContext

    private val _state = MutableStateFlow(SelectionUiState())
    val state: StateFlow<SelectionUiState> = _state.asStateFlow()

    // Channel, not SharedFlow: an event sent while the screen is stopped waits instead of being lost.
    private val _events = Channel<SelectionEvent>(Channel.BUFFERED)
    val events: Flow<SelectionEvent> = _events.receiveAsFlow()

    private var packId: String? = null
    private val writeLock = Mutex() // FIFO: rapid taps are written in the order they happened

    fun load(packId: String) {
        val firstLoad = this.packId != packId
        this.packId = packId
        if (firstLoad) _state.value = SelectionUiState(isLoading = true)
        viewModelScope.launch {
            val ready = repository.getStickersForPackSync(packId).filter { it.status == STATUS_READY }
            val exportedIds = repository.getChildPacksSync(packId)
                .filter { it.isExported }
                .map { it.identifier }
                .toSet()
            val saved = ready.filter { it.isSelected }.map { it.id }
            val unexported = ready.filter { it.exportPackId !in exportedIds }
            val selected = when {
                firstLoad && exportedIds.isNotEmpty() && preferences.preferUnexportedSelection && unexported.size >= MIN_STICKERS ->
                    defaultSelection(unexported)
                saved.isNotEmpty() -> saved.toSet()
                else -> defaultSelection(ready)
            }
            if ((saved.isEmpty() || selected.toList() != saved) && selected.isNotEmpty()) {
                writeLock.withLock { repository.setSelection(packId, selected.toList()) }
            }
            _state.value = SelectionUiState(
                isLoading = false,
                stickers = ready.map { SelectableSticker(it, it.id in selected, it.exportPackId in exportedIds) },
                exportedBatchCount = exportedIds.size,
                isEditing = _state.value.isEditing
            )
        }
    }

    fun toggle(stickerId: Long) {
        val list = _state.value.stickers
        val item = list.firstOrNull { it.entity.id == stickerId } ?: return
        when {
            item.isSelected -> apply(list.map { if (it.entity.id == stickerId) it.copy(isSelected = false) else it })
            list.any { it.isSelected && it.entity.isAnimated != item.entity.isAnimated } ->
                _events.trySend(SelectionEvent.ShowMixedPackPrompt(stickerId, item.entity.isAnimated))
            else -> apply(list.map { if (it.entity.id == stickerId) it.copy(isSelected = true) else it })
        }
    }

    /** Switches the pack to the other kind: drops the other kind's picks and selects [stickerId]. */
    fun switchKindAndSelect(stickerId: Long, isAnimated: Boolean) {
        apply(_state.value.stickers.map {
            when {
                it.entity.id == stickerId -> it.copy(isSelected = true)
                it.entity.isAnimated != isAnimated -> it.copy(isSelected = false)
                else -> it
            }
        })
    }

    fun selectAll() {
        val list = _state.value.stickers
        if (list.isEmpty()) return
        val targetAnimated = preferredKind(list)
        apply(list.map { it.copy(isSelected = it.entity.isAnimated == targetAnimated) })
    }

    fun selectUnexported() {
        val list = _state.value.stickers
        val targetAnimated = preferredKind(list)
        val picks = list.filter { !it.isInExportedBatch && it.entity.isAnimated == targetAnimated }
        if (picks.isEmpty()) {
            _events.trySend(SelectionEvent.NoUnexportedStickers)
            return
        }
        val pickIds = picks.map { it.entity.id }.toSet()
        apply(list.map { it.copy(isSelected = it.entity.id in pickIds) })
    }

    fun clearSelection() {
        apply(_state.value.stickers.map { it.copy(isSelected = false) })
    }

    fun proceedToExport(appFilesDir: File) {
        val pack = packId ?: return
        if (_state.value.isPreparing) return
        _state.value = _state.value.copy(isPreparing = true)
        viewModelScope.launch {
            try {
                writeLock.withLock { repository.prepareExportBatches(pack, appFilesDir) }
                _state.value = _state.value.copy(isPreparing = false)
                _events.send(SelectionEvent.BatchesPrepared(pack))
            } catch (_: Exception) {
                _state.value = _state.value.copy(isPreparing = false)
                _events.send(SelectionEvent.PrepareFailed)
                load(pack) // stickers that turned out unusable leave the list
            }
        }
    }

    fun setEditing(editing: Boolean) {
        _state.value = _state.value.copy(isEditing = editing)
    }

    /** Saves the emojis typed for a sticker; WhatsApp needs one to three. */
    fun setEmojis(stickerId: Long, typed: String) {
        val stored = EmojiText.toStored(typed)
        if (stored.isEmpty()) {
            _events.trySend(SelectionEvent.EmojisNeeded)
            return
        }
        _state.value = _state.value.copy(stickers = _state.value.stickers.map {
            if (it.entity.id == stickerId) it.copy(entity = it.entity.copy(emojis = stored)) else it
        })
        viewModelScope.launch { writeLock.withLock { editor.updateEmojis(stickerId, stored) } }
    }

    /** Takes a sticker out of the pack and deletes its file. */
    fun removeSticker(stickerId: Long) {
        val item = _state.value.stickers.firstOrNull { it.entity.id == stickerId } ?: return
        _state.value = _state.value.copy(stickers = _state.value.stickers.filterNot { it.entity.id == stickerId })
        viewModelScope.launch {
            writeLock.withLock { repository.deleteStickers(listOf(stickerId)) }
            withContext(Dispatchers.IO) { File(item.entity.imageFile).delete() }
        }
    }

    /** Moves a sticker while it is being dragged; [saveOrder] keeps the result. */
    fun moveSticker(from: Int, to: Int) {
        val list = _state.value.stickers.toMutableList()
        if (from !in list.indices || to !in list.indices || from == to) return
        list.add(to, list.removeAt(from))
        _state.value = _state.value.copy(stickers = list)
    }

    fun saveOrder() {
        val pack = packId ?: return
        val readyIds = _state.value.stickers.map { it.entity.id }
        viewModelScope.launch {
            writeLock.withLock {
                // Stickers still converting or failed keep their places after the ready ones.
                val others = repository.getStickersForPackSync(pack).map { it.id }.filterNot { it in readyIds.toSet() }
                editor.reorder(readyIds + others)
            }
        }
    }

    /** Converts pictures or GIFs and adds them to the end of the pack; each keeps its own kind. */
    fun addStickers(uris: List<Uri>) {
        val pack = packId ?: return
        if (uris.isEmpty() || _state.value.isAdding) return
        _state.value = _state.value.copy(isAdding = true)
        viewModelScope.launch {
            val stamp = System.currentTimeMillis()
            val made = withContext(Dispatchers.IO) { convertAll(pack, uris, stamp) }
            if (made.isNotEmpty()) {
                // New stickers join the selection when they are the kind already picked (packs cannot mix kinds).
                val pickedKind = _state.value.stickers.firstOrNull { it.isSelected }?.entity?.isAnimated
                val first = editor.nextPosition(pack)
                repository.insertStickers(made.mapIndexed { i, (file, animated) ->
                    StickerEntity(
                        packId = pack,
                        imageFile = file.absolutePath,
                        emojis = DEFAULT_EMOJI,
                        accessibilityText = appContext.getString(R.string.cd_sticker_number, first + i + 1),
                        status = STATUS_READY,
                        isSelected = pickedKind == null || pickedKind == animated,
                        isAnimated = animated,
                        position = first + i
                    )
                })
            }
            _state.value = _state.value.copy(isAdding = false)
            _events.send(SelectionEvent.StickersAdded(made.size, uris.size - made.size))
            load(pack)
        }
    }

    private suspend fun convertAll(pack: String, uris: List<Uri>, stamp: Long): List<Pair<File, Boolean>> {
        val packDir = File(appContext.filesDir, "packs/$pack").apply { mkdirs() }
        val workDir = File(appContext.cacheDir, "add_$stamp").apply { mkdirs() }
        return try {
            uris.mapIndexedNotNull { i, uri ->
                val input = File(workDir, "input_$i")
                val copied = runCatching {
                    appContext.contentResolver.openInputStream(uri)?.use { src -> input.outputStream().use { src.copyTo(it) } }
                }.isSuccess && input.length() > 0
                if (!copied) return@mapIndexedNotNull null
                val animated = engine.isAnimatedSource(input)
                val out = File(packDir, "added_${stamp}_$i.webp")
                val ok = engine.convertSticker(input, out, animated) is StickerConversionResult.Success
                if (ok) out to animated else null.also { out.delete() }
            }
        } catch (e: Exception) {
            Log.e("StickerPort:Selection", "Adding stickers failed", e)
            emptyList()
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun preferredKind(list: List<SelectableSticker>): Boolean {
        val current = list.firstOrNull { it.isSelected }?.entity?.isAnimated
        if (current != null) return current
        val animatedCount = list.count { it.entity.isAnimated }
        return animatedCount >= MIN_STICKERS || animatedCount == list.size
    }

    private fun apply(newList: List<SelectableSticker>) {
        _state.value = _state.value.copy(stickers = newList)
        val pack = packId ?: return
        val ids = newList.filter { it.isSelected }.map { it.entity.id }
        viewModelScope.launch { writeLock.withLock { repository.setSelection(pack, ids) } }
    }

    private fun defaultSelection(ready: List<StickerEntity>): Set<Long> {
        val animated = ready.filter { it.isAnimated }
        val pool = if (animated.size >= MIN_STICKERS) animated else ready.filter { !it.isAnimated }.ifEmpty { animated }
        return pool.map { it.id }.toSet()
    }
}
