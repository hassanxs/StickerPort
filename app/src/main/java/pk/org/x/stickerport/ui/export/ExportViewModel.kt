package pk.org.x.stickerport.ui.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.local.AppPreferences
import pk.org.x.stickerport.data.local.entity.StickerEntity
import pk.org.x.stickerport.data.local.entity.StickerPackEntity
import pk.org.x.stickerport.data.repository.StickerRepository
import pk.org.x.stickerport.data.wastickers.WastickersArchive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

data class ExportBatchUi(
    val batchIndex: Int,
    val pack: StickerPackEntity,
    val stickerCount: Int,
    val draftName: String,
    val draftAuthor: String,
    val nameErrorRes: Int? = null,
    val authorErrorRes: Int? = null,
    val showApplyAuthorAll: Boolean = false,
    val isLaunching: Boolean = false
)

/** The outcome of saving a pack as a .wastickers file. */
sealed class FileExportEvent {
    data class Saved(val fileName: String) : FileExportEvent()
    data object Failed : FileExportEvent()
    /** A .wastickers file in the cache, ready to send to another app. */
    data class Share(val file: File) : FileExportEvent()
}

data class ExportUiState(
    val isLoading: Boolean = true,
    val batches: List<ExportBatchUi> = emptyList()
)

class ExportViewModel(
    private val repository: StickerRepository,
    private val preferences: AppPreferences,
    context: Context
) : ViewModel() {

    companion object {
        const val MAX_NAME_LENGTH = 128 // WhatsApp limit for pack name and publisher
        private val OLD_DEFAULT_AUTHORS = setOf("Telegram", "Me")
        private const val COVER_SIZE = 96 // .wastickers tray icon, like WhatsApp's
        private const val SHARE_DIR = "share" // matches file_paths.xml
        private val UNSAFE_FILE_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+")

        /** A file name for the save dialog: the pack name without characters file systems refuse. */
        fun fileNameFor(packName: String): String =
            packName.replace(UNSAFE_FILE_CHARS, " ").trim().take(60).trim().ifEmpty { "stickers" } + WastickersArchive.EXTENSION
    }

    private val appContext = context.applicationContext

    private val _fileEvents = Channel<FileExportEvent>(Channel.BUFFERED)
    val fileEvents: Flow<FileExportEvent> = _fileEvents.receiveAsFlow()

    private val _state = MutableStateFlow(ExportUiState())
    val state: StateFlow<ExportUiState> = _state.asStateFlow()

    // Draft text kept outside StateFlow emissions so typing inside RecyclerView never steals focus.
    private val drafts = mutableMapOf<String, Pair<String, String>>()

    private var loadJob: Job? = null

    fun draft(batchId: String): Pair<String, String>? = drafts[batchId]

    fun load(parentPackId: String) {
        loadJob = viewModelScope.launch {
            val raw = repository.getChildPacksSync(parentPackId)
                .ifEmpty { listOfNotNull(repository.getPackById(parentPackId)) }
            val multi = raw.size > 1
            val items = raw.mapIndexed { index, pack ->
                val count = stickersOf(pack.identifier).size
                // Packs made before the app's name became the default still say "Telegram" or "Me".
                val resolvedPublisher = if (pack.publisher.isBlank() || pack.publisher in OLD_DEFAULT_AUTHORS) {
                    preferences.packAuthor
                } else {
                    pack.publisher
                }
                val draft = drafts.getOrPut(pack.identifier) { pack.name to resolvedPublisher }
                ExportBatchUi(
                    batchIndex = index + 1,
                    pack = pack,
                    stickerCount = count,
                    draftName = draft.first,
                    draftAuthor = draft.second,
                    showApplyAuthorAll = multi
                )
            }
            _state.value = ExportUiState(isLoading = false, batches = items)
        }
    }

    fun updateDraftName(batchId: String, name: String) {
        val current = drafts[batchId] ?: ("" to "")
        drafts[batchId] = name to current.second
    }

    fun updateDraftAuthor(batchId: String, author: String) {
        val current = drafts[batchId] ?: ("" to "")
        drafts[batchId] = current.first to author
    }

    fun applyAuthorToAll(batchId: String) {
        val sourceAuthor = drafts[batchId]?.second?.trim().orEmpty()
        val updated = _state.value.batches.map { item ->
            val currentName = drafts[item.pack.identifier]?.first ?: item.draftName
            drafts[item.pack.identifier] = currentName to sourceAuthor
            item.copy(draftName = currentName, draftAuthor = sourceAuthor, authorErrorRes = null)
        }
        _state.value = _state.value.copy(batches = updated)
        viewModelScope.launch {
            updated.forEach { item ->
                repository.updatePackInfo(item.pack.identifier, item.draftName.trim().ifEmpty { item.pack.name }, sourceAuthor)
            }
        }
    }

    /** Keeps typed names and authors when the screen goes away. */
    fun saveDrafts() {
        viewModelScope.launch {
            withContext(NonCancellable) { // Back clears this ViewModel right after onStop
                _state.value.batches.forEach { item ->
                    val draft = drafts[item.pack.identifier] ?: return@forEach
                    val name = draft.first.trim().ifEmpty { item.pack.name }.take(MAX_NAME_LENGTH)
                    val author = draft.second.trim().ifEmpty { item.pack.publisher }.take(MAX_NAME_LENGTH)
                    repository.updatePackInfo(item.pack.identifier, name, author)
                }
            }
        }
    }

    /**
     * Validates drafts, saves metadata, and bumps image_data_version before launching WhatsApp
     * so edited packs refresh their cached images on WhatsApp's side.
     */
    suspend fun saveForExport(batchId: String): StickerPackEntity? {
        val item = _state.value.batches.firstOrNull { it.pack.identifier == batchId } ?: return null
        val draft = drafts[batchId] ?: (item.pack.name to item.pack.publisher)
        val name = draft.first.trim()
        val author = draft.second.trim()

        val nameErr = validateField(name, R.string.export_name_required)
        val authorErr = validateField(author, R.string.export_author_required)
        if (nameErr != null || authorErr != null) {
            updateBatch(batchId) {
                it.copy(draftName = draft.first, draftAuthor = draft.second, nameErrorRes = nameErr, authorErrorRes = authorErr)
            }
            return null
        }

        updateBatch(batchId) { it.copy(nameErrorRes = null, authorErrorRes = null, isLaunching = true) }
        val version = ((item.pack.imageDataVersion.toIntOrNull() ?: 1) + 1).toString()
        val saved = item.pack.copy(name = name, publisher = author, imageDataVersion = version)
        repository.updatePack(saved)
        drafts[batchId] = name to author
        updateBatch(batchId) { it.copy(pack = saved, draftName = name, draftAuthor = author) }
        return saved
    }

    /** Checks and saves the name and author before the save dialog opens; null when they need fixing. */
    suspend fun saveForFile(batchId: String): StickerPackEntity? {
        val item = _state.value.batches.firstOrNull { it.pack.identifier == batchId } ?: return null
        val draft = drafts[batchId] ?: (item.pack.name to item.pack.publisher)
        val name = draft.first.trim()
        val author = draft.second.trim()
        val nameErr = validateField(name, R.string.export_name_required)
        val authorErr = validateField(author, R.string.export_author_required)
        updateBatch(batchId) {
            it.copy(draftName = draft.first, draftAuthor = draft.second, nameErrorRes = nameErr, authorErrorRes = authorErr)
        }
        if (nameErr != null || authorErr != null) return null
        repository.updatePackInfo(batchId, name, author)
        val saved = item.pack.copy(name = name, publisher = author)
        updateBatch(batchId) { it.copy(pack = saved) }
        return saved
    }

    /** Writes the pack as a .wastickers file to [uri], a document the user picked in the save dialog. */
    fun writeFile(batchId: String, uri: Uri) {
        viewModelScope.launch {
            val pack = packOf(batchId)
            val ok = pack != null && writeArchive(pack) { appContext.contentResolver.openOutputStream(uri, "wt") }
            _fileEvents.send(if (ok) FileExportEvent.Saved(savedName(uri) ?: fileNameFor(pack!!.name)) else FileExportEvent.Failed)
        }
    }

    /** Makes a .wastickers file of the pack to send to a friend through any app. */
    fun shareFile(batchId: String) {
        viewModelScope.launch {
            val pack = saveForFile(batchId) ?: return@launch
            val dir = File(appContext.cacheDir, SHARE_DIR)
            val file = File(dir, fileNameFor(pack.name))
            val ok = withContext(Dispatchers.IO) {
                dir.deleteRecursively() // only the latest shared file is kept
                dir.mkdirs()
            } && writeArchive(pack) { file.outputStream() }
            _fileEvents.send(if (ok) FileExportEvent.Share(file) else FileExportEvent.Failed)
        }
    }

    private suspend fun packOf(batchId: String): StickerPackEntity? =
        _state.value.batches.firstOrNull { it.pack.identifier == batchId }?.pack ?: repository.getPackById(batchId)

    private suspend fun writeArchive(pack: StickerPackEntity, open: () -> java.io.OutputStream?): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val stickers = stickersOf(pack.identifier).map { File(it.imageFile) }.filter { it.isFile }
                if (stickers.isEmpty()) return@withContext false
                val cover = coverPng(File(pack.trayImageFile)) ?: coverPng(stickers.first())
                open()?.use { out -> WastickersArchive.write(out, pack.name, pack.publisher, cover, stickers) } != null
            } catch (e: Exception) {
                Log.e("StickerPort:Export", "Cannot write .wastickers", e)
                false
            }
        }

    /** The name the file really got: the save dialog may have changed it, e.g. "Pack (1).wastickers". */
    private suspend fun savedName(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    private suspend fun stickersOf(packId: String): List<StickerEntity> =
        repository.getReadyStickersForExportPackSync(packId)
            .ifEmpty { repository.getStickersForPackSync(packId).filter { it.status == "READY" && it.isSelected } }

    /** The tray icon as a 96 px PNG, the cover of a .wastickers file. */
    private fun coverPng(source: File): ByteArray? {
        if (!source.isFile) return null
        val bitmap = BitmapFactory.decodeFile(source.absolutePath) ?: return null
        val scaled = Bitmap.createScaledBitmap(bitmap, COVER_SIZE, COVER_SIZE, true)
        return ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    }

    fun markExported(batchId: String) {
        viewModelScope.launch {
            // By id, not from the list: after a process restart the result arrives before the list has loaded.
            repository.markPackExported(batchId)
            loadJob?.join()
            updateBatch(batchId) { it.copy(pack = it.pack.copy(isExported = true), isLaunching = false) }
        }
    }

    fun clearLaunching(batchId: String) {
        updateBatch(batchId) { it.copy(isLaunching = false) }
    }

    private fun validateField(value: String, emptyErrRes: Int): Int? = when {
        value.isEmpty() -> emptyErrRes
        value.length > MAX_NAME_LENGTH -> R.plurals.export_too_long
        else -> null
    }

    private fun updateBatch(batchId: String, transform: (ExportBatchUi) -> ExportBatchUi) {
        _state.value = _state.value.copy(
            batches = _state.value.batches.map { if (it.pack.identifier == batchId) transform(it) else it }
        )
    }
}
