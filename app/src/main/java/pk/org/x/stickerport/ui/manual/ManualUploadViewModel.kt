package pk.org.x.stickerport.ui.manual

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.local.AppPreferences
import pk.org.x.stickerport.data.local.entity.StickerEntity
import pk.org.x.stickerport.data.local.entity.StickerPackEntity
import pk.org.x.stickerport.data.repository.StickerRepository
import pk.org.x.stickerport.data.wastickers.WastickersArchive
import pk.org.x.stickerport.engine.ConversionConfig
import pk.org.x.stickerport.engine.StickerConversionEngine
import pk.org.x.stickerport.engine.StickerConversionResult
import pk.org.x.stickerport.engine.decoder.VideoClip
import pk.org.x.stickerport.service.STATUS_READY
import pk.org.x.stickerport.utils.ImageProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class UploadStatus { IDLE, PROCESSING, READY, FAILED }

data class ManualUploadItem(
    val uri: Uri,
    val status: UploadStatus = UploadStatus.IDLE,
    val finalPath: String = "",
    /** Length of a video in ms; 0 for pictures and GIFs. */
    val videoMs: Long = 0,
    /** The part of a video that becomes the sticker. */
    val clip: VideoClip? = null,
    /** A still picture, which the sticker editor can open. */
    val isStill: Boolean = false
) {
    val isVideo: Boolean get() = videoMs > 0
}

sealed class ManualUploadEvent {
    data class NavigateToSelection(val packId: String, val skipped: Int) : ManualUploadEvent()
    data class ShowMessage(@StringRes val messageRes: Int, val arg: Int = 0) : ManualUploadEvent()
    data class NotEnoughConverted(val converted: Int) : ManualUploadEvent()
    data class FileOpened(val title: String, val count: Int) : ManualUploadEvent()
}

/** What a .wastickers file brought besides its images: they replace the default name, author and icon. */
data class ImportedPackInfo(val title: String, val author: String, val cover: File?, val dir: File)

class ManualUploadViewModel(
    private val repository: StickerRepository,
    private val engine: StickerConversionEngine,
    private val preferences: AppPreferences,
    context: Context
) : ViewModel() {

    private val appContext = context.applicationContext
    private val config = ConversionConfig()

    private val _items = MutableStateFlow<List<ManualUploadItem>>(emptyList())
    val items: StateFlow<List<ManualUploadItem>> = _items.asStateFlow()

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    private var imported: ImportedPackInfo? = null

    private val _events = Channel<ManualUploadEvent>(Channel.BUFFERED)
    val events: Flow<ManualUploadEvent> = _events.receiveAsFlow()

    val maxItems: Int get() = config.maxPackStickers
    val minItems: Int get() = config.minPackStickers
    val maxClipMs: Long get() = config.maxDurationMs

    fun addFiles(uris: List<Uri>) {
        var dropped = 0
        _items.update { current ->
            val known = current.map { it.uri }.toSet()
            val fresh = uris.filterNot { it in known }
            val room = (config.maxPackStickers - current.size).coerceAtLeast(0)
            dropped = (fresh.size - room).coerceAtLeast(0)
            current + fresh.take(room).map { ManualUploadItem(it) }
        }
        if (dropped > 0) _events.trySend(ManualUploadEvent.ShowMessage(R.string.manual_limit_reached, config.maxPackStickers))
        findKinds(uris)
    }

    /**
     * Sorts the new items: videos get their length and a first clip, still pictures can be edited.
     * Reading files takes a moment, so it happens in the background.
     */
    private fun findKinds(uris: List<Uri>) {
        viewModelScope.launch(Dispatchers.IO) {
            uris.forEach { uri ->
                if (appContext.contentResolver.getType(uri)?.startsWith("video/") == true) {
                    val length = videoLength(uri)
                    if (length <= 0) return@forEach
                    val clip = VideoClip(0, minOf(length, StickerConversionEngine.DEFAULT_CLIP_MS))
                    _items.update { list -> list.map { if (it.uri == uri) it.copy(videoMs = length, clip = clip) else it } }
                } else if (isStillPicture(uri)) {
                    _items.update { list -> list.map { if (it.uri == uri) it.copy(isStill = true) else it } }
                }
            }
        }
    }

    private fun isStillPicture(uri: Uri): Boolean = runCatching {
        val head = ByteArray(StickerConversionEngine.HEAD_BYTES)
        val read = appContext.contentResolver.openInputStream(uri)?.use { it.read(head) } ?: 0
        read > 0 && StickerConversionEngine.detect(head, read) == StickerConversionEngine.SourceType.STILL
    }.getOrDefault(false)

    /** Puts the sticker editor's result in place of the picture it was made from. */
    fun replaceWithEdited(original: Uri, edited: Uri) = _items.update { list ->
        list.map { if (it.uri == original) ManualUploadItem(edited, isStill = true) else it }
    }

    private fun videoLength(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: RuntimeException) {
            0L
        } finally {
            retriever.release()
        }
    }

    fun setClip(uri: Uri, clip: VideoClip) = _items.update { list -> list.map { if (it.uri == uri) it.copy(clip = clip) else it } }

    fun removeFile(uri: Uri) = _items.update { list -> list.filterNot { it.uri == uri } }

    fun clearFiles() {
        _items.value = emptyList()
        dropImported()
    }

    private var openedFromArgument = false

    /** Opens the file this screen was started with, the first time only. */
    fun openWastickersOnce(uri: Uri) {
        if (openedFromArgument) return
        openedFromArgument = true
        openWastickers(uri)
    }

    /**
     * Opens a .wastickers file: its stickers become this screen's images, and its name, author and
     * cover are used for the pack. Anything picked before is replaced.
     */
    fun openWastickers(uri: Uri) {
        if (_isProcessing.value) return
        _isProcessing.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(appContext.cacheDir, "wastickers_${System.currentTimeMillis()}")
            try {
                val contents = appContext.contentResolver.openInputStream(uri)?.use { WastickersArchive.read(it, dir) }
                    ?: throw java.io.IOException("Cannot open $uri")
                dropImported()
                imported = ImportedPackInfo(contents.title, contents.author, contents.cover, dir)
                val files = contents.stickers.take(config.maxPackStickers)
                _items.value = files.map { ManualUploadItem(Uri.fromFile(it)) }
                findKinds(_items.value.map { it.uri })
                _events.send(ManualUploadEvent.FileOpened(contents.title, files.size))
                if (contents.stickers.size > files.size) {
                    _events.send(ManualUploadEvent.ShowMessage(R.string.manual_limit_reached, config.maxPackStickers))
                }
            } catch (e: CancellationException) {
                dir.deleteRecursively()
                throw e
            } catch (e: Exception) {
                Log.w("StickerPort:Manual", "Cannot open .wastickers file", e)
                dir.deleteRecursively()
                _events.send(ManualUploadEvent.ShowMessage(R.string.wastickers_open_failed))
            } finally {
                _isProcessing.value = false
            }
        }
    }

    private fun dropImported() {
        imported?.dir?.deleteRecursively()
        imported = null
    }

    override fun onCleared() {
        dropImported()
        super.onCleared()
    }

    fun processFiles() {
        val items = _items.value
        if (items.size < config.minPackStickers || _isProcessing.value) return
        _isProcessing.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val packId = "custom_${System.currentTimeMillis()}"
            val packDir = File(appContext.filesDir, "packs/$packId").apply { mkdirs() }
            val workDir = File(appContext.cacheDir, "manual_$packId").apply { mkdirs() }
            try {
                items.forEach { setStatus(it.uri, UploadStatus.PROCESSING) }
                val inputs = items.mapIndexed { i, item -> item to copyToCache(item.uri, File(workDir, "input_$i")) }
                // One animated source (a GIF) makes the whole pack animated: WhatsApp forbids mixing.
                val animatedPack = inputs.any { (_, file) -> file != null && engine.isAnimatedSource(file) }
                coroutineScope {
                    inputs.mapIndexed { i, (item, file) ->
                        async {
                            val out = File(packDir, "sticker_$i.webp")
                            val ok = file != null &&
                                engine.convertSticker(file, out, animatedPack, item.clip) is StickerConversionResult.Success
                            setStatus(item.uri, if (ok) UploadStatus.READY else UploadStatus.FAILED, if (ok) out.absolutePath else "")
                        }
                    }.awaitAll()
                }

                val done = _items.value.filter { it.status == UploadStatus.READY }
                if (done.size < config.minPackStickers) {
                    packDir.deleteRecursively()
                    _events.send(ManualUploadEvent.NotEnoughConverted(done.size))
                    return@launch
                }
                savePack(packId, packDir, done, animatedPack)
                _events.send(ManualUploadEvent.NavigateToSelection(packId, skipped = items.size - done.size))
            } catch (e: CancellationException) {
                packDir.deleteRecursively()
                throw e
            } catch (e: Exception) {
                Log.e("StickerPort:Manual", "Processing failed", e)
                packDir.deleteRecursively()
                _events.send(ManualUploadEvent.ShowMessage(R.string.manual_failed))
            } finally {
                workDir.deleteRecursively()
                // Failed images keep their mark; the others can be removed or converted again.
                _items.update { list -> list.map { if (it.status == UploadStatus.FAILED) it else it.copy(status = UploadStatus.IDLE) } }
                _isProcessing.value = false
            }
        }
    }

    /**
     * Writes the pack and its stickers to the database. The tray icon is an opened file's cover, else the
     * first sticker that works.
     */
    private suspend fun savePack(packId: String, packDir: File, done: List<ManualUploadItem>, animatedPack: Boolean) {
        val trayFile = File(packDir, "tray.webp")
        val info = imported
        val trayOk = info?.cover?.let { ImageProcessor.processTrayIcon(it, trayFile) } == true ||
            done.any { ImageProcessor.processTrayIcon(File(it.finalPath), trayFile) }
        val packNumber = repository.getAllPacksSync().count { it.identifier.startsWith("custom_") } + 1
        repository.insertPack(
            StickerPackEntity(
                identifier = packId,
                name = info?.title?.ifBlank { null } ?: appContext.getString(R.string.manual_pack_name, packNumber),
                publisher = info?.author?.ifBlank { null }
                    ?: preferences.defaultAuthor.ifBlank { appContext.getString(R.string.manual_pack_publisher) },
                trayImageFile = if (trayOk) trayFile.absolutePath else "",
                publisherEmail = "",
                publisherWebsite = "",
                privacyPolicyWebsite = "",
                licenseAgreementWebsite = "",
                animatedStickerPack = animatedPack,
                imageDataVersion = "1",
                avoidCache = false,
                sizeBytes = packDir.walkTopDown().filter { it.isFile }.sumOf { it.length() },
                dateAdded = System.currentTimeMillis()
            )
        )
        repository.insertStickers(done.mapIndexed { i, item ->
            StickerEntity(
                packId = packId,
                imageFile = item.finalPath,
                emojis = DEFAULT_EMOJI,
                accessibilityText = appContext.getString(R.string.cd_sticker_number, i + 1),
                status = STATUS_READY,
                isSelected = true,
                isAnimated = animatedPack
            )
        })
    }

    private fun copyToCache(uri: Uri, target: File): File? = try {
        appContext.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
        target.takeIf { it.length() > 0 }
    } catch (e: Exception) {
        Log.w("StickerPort:Manual", "Cannot read $uri", e)
        null
    }

    private fun setStatus(uri: Uri, status: UploadStatus, path: String = "") =
        _items.update { list -> list.map { if (it.uri == uri) it.copy(status = status, finalPath = path) else it } }

    private companion object {
        const val DEFAULT_EMOJI = "😀"
    }
}
