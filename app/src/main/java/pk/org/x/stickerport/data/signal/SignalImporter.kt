package pk.org.x.stickerport.data.signal

import android.content.Context
import android.util.Log
import pk.org.x.stickerport.data.local.AppPreferences
import pk.org.x.stickerport.data.local.entity.StickerEntity
import pk.org.x.stickerport.data.local.entity.StickerPackEntity
import pk.org.x.stickerport.data.repository.PackBin
import pk.org.x.stickerport.data.repository.StickerRepository
import pk.org.x.stickerport.engine.StickerConversionEngine
import pk.org.x.stickerport.engine.StickerConversionResult
import pk.org.x.stickerport.utils.ImageProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import pk.org.x.stickerport.data.network.FileDownloader
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** Where a Signal import stands. */
sealed class SignalImportState {
    object Idle : SignalImportState()
    object Loading : SignalImportState()
    data class Ready(val link: SignalLink, val manifest: SignalManifest, val cover: File?, val existingPackId: String?) :
        SignalImportState()
    data class Converting(val title: String, val done: Int, val total: Int) : SignalImportState()
    data class Done(val packId: String, val converted: Int, val failed: Int) : SignalImportState()
    data class Failed(val offline: Boolean) : SignalImportState()
}

/**
 * Brings a Signal sticker pack into StickerPort. The files come from Signal's public sticker server
 * through the proxy (no account, nothing sent but the pack id) and are opened with the key in the link.
 * It runs for the whole app, so the conversion goes on when its screen is left.
 */
class SignalImporter(
    context: Context,
    private val downloader: FileDownloader,
    private val repository: StickerRepository,
    private val engine: StickerConversionEngine,
    private val preferences: AppPreferences,
    private val bin: PackBin
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<SignalImportState>(SignalImportState.Idle)
    val state: StateFlow<SignalImportState> = _state.asStateFlow()
    private var job: Job? = null

    /** Reads the pack's name, author, cover and sticker list. */
    fun open(link: SignalLink) {
        val current = _state.value
        if (current is SignalImportState.Converting) return
        if (current is SignalImportState.Ready && current.link == link) return
        job?.cancel()
        _state.value = SignalImportState.Loading
        job = scope.launch {
            _state.value = try {
                val manifest = SignalManifestParser.parse(fetch(link, "manifest.proto"))
                if (manifest.stickers.isEmpty()) throw SignalPackException("Empty pack")
                val cover = (manifest.cover ?: manifest.stickers.first()).let { sticker ->
                    runCatching { File(workDir(link), "cover").apply { writeBytes(fetch(link, "full/${sticker.id}")) } }.getOrNull()
                }
                val id = packIdOf(link)
                val live = repository.getPackById(id)?.takeIf { it.deletedAt == null }
                SignalImportState.Ready(link, manifest, cover, live?.identifier)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SignalPackException) {
                Log.w(TAG, "Cannot open Signal pack", e)
                SignalImportState.Failed(offline = false)
            } catch (e: IOException) {
                Log.w(TAG, "Signal unreachable", e)
                SignalImportState.Failed(offline = true)
            } catch (e: Exception) {
                Log.w(TAG, "Cannot open Signal pack", e)
                SignalImportState.Failed(offline = false)
            }
        }
    }

    /** Downloads and converts every sticker of the opened pack into a new saved pack. */
    fun convert() {
        val ready = _state.value as? SignalImportState.Ready ?: return
        val manifest = ready.manifest
        _state.value = SignalImportState.Converting(manifest.title, 0, manifest.stickers.size)
        job = scope.launch {
            val packId = packIdOf(ready.link)
            bin.purgeIfBinned(packId)
            val packDir = File(appContext.filesDir, "packs/$packId").apply { mkdirs() }
            try {
                val made = convertAll(ready.link, manifest, packDir)
                if (made.isEmpty()) {
                    packDir.deleteRecursively()
                    _state.value = SignalImportState.Failed(offline = false)
                    return@launch
                }
                savePack(packId, manifest, ready.cover, packDir, made)
                _state.value = SignalImportState.Done(packId, made.size, manifest.stickers.size - made.size)
            } catch (e: CancellationException) {
                packDir.deleteRecursively()
                throw e
            } finally {
                workDir(ready.link).deleteRecursively()
            }
        }
    }

    /** Back to the start, after a finished or failed import has been shown. */
    fun reset() {
        if (_state.value !is SignalImportState.Converting) _state.value = SignalImportState.Idle
    }

    private data class Made(val sticker: SignalSticker, val file: File, val animated: Boolean)

    private suspend fun convertAll(link: SignalLink, manifest: SignalManifest, packDir: File): List<Made> = coroutineScope {
        val done = AtomicInteger(0)
        val gate = Semaphore(PARALLEL)
        manifest.stickers.map { sticker ->
            async {
                gate.withPermit {
                    convertOne(link, sticker, packDir).also {
                        _state.update { SignalImportState.Converting(manifest.title, done.incrementAndGet(), manifest.stickers.size) }
                    }
                }
            }
        }.awaitAll().filterNotNull()
    }

    private suspend fun convertOne(link: SignalLink, sticker: SignalSticker, packDir: File): Made? {
        val input = File(workDir(link), "sticker_${sticker.id}")
        val out = File(packDir, "signal_${sticker.id}.webp")
        return try {
            input.writeBytes(fetch(link, "full/${sticker.id}"))
            val animated = engine.isAnimatedSource(input)
            val ok = engine.convertSticker(input, out, animated) is StickerConversionResult.Success
            if (ok) Made(sticker, out, animated) else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Signal sticker ${sticker.id} failed", e)
            null
        }
    }

    private suspend fun savePack(packId: String, manifest: SignalManifest, cover: File?, packDir: File, made: List<Made>) {
        val tray = File(packDir, "tray.webp")
        val trayOk = cover?.let { ImageProcessor.processTrayIcon(it, tray) } == true ||
            made.any { ImageProcessor.processTrayIcon(it.file, tray) }
        repository.insertPack(
            StickerPackEntity(
                identifier = packId,
                name = manifest.title.ifBlank { DEFAULT_TITLE },
                publisher = preferences.packAuthor,
                trayImageFile = if (trayOk) tray.absolutePath else "",
                publisherEmail = "",
                publisherWebsite = "",
                privacyPolicyWebsite = "",
                licenseAgreementWebsite = "",
                animatedStickerPack = made.any { it.animated },
                imageDataVersion = "1",
                avoidCache = false,
                sizeBytes = packDir.walkTopDown().filter { it.isFile }.sumOf { it.length() },
                dateAdded = System.currentTimeMillis()
            )
        )
        repository.insertStickers(made.mapIndexed { i, m ->
            StickerEntity(
                packId = packId,
                imageFile = m.file.absolutePath,
                emojis = m.sticker.emoji.ifBlank { DEFAULT_EMOJI },
                accessibilityText = "Sticker ${i + 1}",
                status = "READY",
                isAnimated = m.animated,
                position = i
            )
        })
    }

    /**
     * One file of the pack, opened. It comes through the StickerPort proxy, which works where Signal is
     * blocked and keeps the phone's address from Signal; the key stays on the phone.
     */
    private suspend fun fetch(link: SignalLink, path: String): ByteArray {
        val target = File(workDir(link), "download_${path.replace('/', '_')}_${System.nanoTime()}")
        try {
            val outcome = downloader.downloadProxyFile("/v1/signal/${link.packId}/$path", target)
            if (!outcome.success) throw IOException("Download failed for $path")
            if (target.length() > MAX_FILE_BYTES) throw SignalPackException("File too large")
            return SignalCrypto.decrypt(link.packKey, target.readBytes())
        } finally {
            target.delete()
        }
    }

    private fun workDir(link: SignalLink) = File(appContext.cacheDir, "signal/${link.packId}").apply { mkdirs() }

    companion object {
        private const val TAG = "StickerPort:Signal"
        private const val PARALLEL = 4
        private const val MAX_FILE_BYTES = 5L * 1024 * 1024
        private const val DEFAULT_TITLE = "Signal pack"
        private const val DEFAULT_EMOJI = "😀"

        /** Saved packs from Signal are named after the Signal pack, so the same pack is not brought twice. */
        fun packIdOf(link: SignalLink) = "signal_${link.packId}"
    }
}
