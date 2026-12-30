package pk.org.x.stickerport.ui.storage

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bumptech.glide.Glide
import pk.org.x.stickerport.data.local.entity.StickerPackEntity
import pk.org.x.stickerport.data.repository.PackBin
import pk.org.x.stickerport.data.repository.StickerRepository
import pk.org.x.stickerport.service.ConversionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class PackStorageInfo(
    val pack: StickerPackEntity,
    val totalStickers: Int,
    val sizeBytes: Long,
    val exportedBatches: Int = 0,
    val totalBatches: Int = 0
)

data class StorageUiState(
    val isLoading: Boolean = true,
    val packs: List<PackStorageInfo> = emptyList(),
    val totalBytes: Long = 0L,
    val cacheBytes: Long = 0L,
    /** Deleted packs waiting in the bin, newest first. */
    val binned: List<StickerPackEntity> = emptyList()
)

/** Packs just moved to the bin, for the Undo button. */
data class BinnedEvent(val packIds: List<String>, val name: String)

class StorageViewModel(
    private val repository: StickerRepository,
    private val conversionManager: ConversionManager,
    private val bin: PackBin,
    context: Context
) : ViewModel() {

    private val appContext = context.applicationContext
    private val _binnedEvents = Channel<BinnedEvent>(Channel.BUFFERED)
    val binnedEvents: Flow<BinnedEvent> = _binnedEvents.receiveAsFlow()

    private val _state = MutableStateFlow(StorageUiState())
    val state: StateFlow<StorageUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _state.value = withContext(Dispatchers.IO) {
                val infos = repository.getAllPacksSync()
                    .sortedByDescending { it.dateAdded }
                    .map { pack ->
                        val children = repository.getChildPacksSync(pack.identifier)
                        PackStorageInfo(
                            pack = pack,
                            totalStickers = repository.getReadyStickerCount(pack.identifier),
                            sizeBytes = folderSize(packDir(pack.identifier)),
                            exportedBatches = children.count { it.isExported },
                            totalBatches = children.size
                        )
                    }
                StorageUiState(
                    isLoading = false,
                    packs = infos,
                    totalBytes = infos.sumOf { it.sizeBytes },
                    cacheBytes = folderSize(appContext.cacheDir),
                    binned = bin.binned()
                )
            }
        }
    }

    /** Moves a pack to the bin; it can be restored for a week. */
    fun deletePack(pack: StickerPackEntity) {
        viewModelScope.launch {
            conversionManager.forget(pack.identifier)
            bin.moveToBin(pack.identifier)
            _binnedEvents.send(BinnedEvent(listOf(pack.identifier), pack.name))
            load()
        }
    }

    /** Moves every pack to the bin. */
    fun deleteAll() {
        viewModelScope.launch {
            val packs = repository.getAllPacksSync()
            packs.forEach {
                conversionManager.forget(it.identifier)
                bin.moveToBin(it.identifier)
            }
            if (packs.isNotEmpty()) _binnedEvents.send(BinnedEvent(packs.map { it.identifier }, ""))
            load()
        }
    }

    fun restore(packIds: List<String>) {
        viewModelScope.launch {
            packIds.forEach { bin.restore(it) }
            load()
        }
    }

    fun deleteForever(packId: String) {
        viewModelScope.launch {
            bin.purge(packId)
            load()
        }
    }

    fun emptyBin() {
        viewModelScope.launch {
            bin.emptyBin()
            load()
        }
    }

    /**
     * Clears image caches and leftover temporary files: edited and shared pictures, finished downloads.
     * Files from the last few minutes and the folder of a running conversion are left alone, since a
     * screen or the conversion may still be using them.
     */
    fun clearCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                Glide.get(appContext).clearDiskCache()
                val running = conversionManager.progressData.value.takeIf { it.isRunning }?.packName
                val keep = setOfNotNull(GLIDE_DIR, UPDATES_DIR, running?.let { "telegram/$it" })
                val cutoff = System.currentTimeMillis() - RECENT_MS
                appContext.cacheDir.walkBottomUp()
                    .filter { it != appContext.cacheDir }
                    .filter { file -> keep.none { file.relativeTo(appContext.cacheDir).path.replace('\\', '/').startsWith(it) } }
                    .forEach { file ->
                        if (file.isFile && file.lastModified() < cutoff) file.delete()
                        if (file.isDirectory) file.delete() // only goes when empty
                    }
            }
            Glide.get(appContext).clearMemory()
            load()
        }
    }

    private companion object {
        const val GLIDE_DIR = "image_manager_disk_cache"
        const val UPDATES_DIR = "updates" // downloaded app updates; the update manager cleans these
        const val RECENT_MS = 10 * 60 * 1000L
    }

    private fun packDir(packId: String) = File(appContext.filesDir, "packs/$packId")

    private fun folderSize(folder: File): Long =
        folder.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
