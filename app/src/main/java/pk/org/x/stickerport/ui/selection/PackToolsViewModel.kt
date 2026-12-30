package pk.org.x.stickerport.ui.selection

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import pk.org.x.stickerport.data.local.AppPreferences
import pk.org.x.stickerport.data.local.entity.StickerEntity
import pk.org.x.stickerport.data.local.entity.StickerPackEntity
import pk.org.x.stickerport.data.repository.PackChoice
import pk.org.x.stickerport.data.repository.PackEditor
import pk.org.x.stickerport.data.repository.PackOrganizer
import pk.org.x.stickerport.data.repository.StickerRepository
import pk.org.x.stickerport.engine.StickerConversionEngine
import pk.org.x.stickerport.engine.StickerConversionResult
import pk.org.x.stickerport.service.ConversionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed class PackToolsEvent {
    /** The pack's stickers changed; the list loads again. */
    object Changed : PackToolsEvent()
    data class Copied(val target: String) : PackToolsEvent()
    data class Moved(val target: String) : PackToolsEvent()
    data class Merged(val targetId: String, val target: String, val count: Int) : PackToolsEvent()
    object PictureReplaced : PackToolsEvent()
    object Renamed : PackToolsEvent()
    object CoverChanged : PackToolsEvent()
    object Failed : PackToolsEvent()
    data class TelegramNew(val count: Int, val title: String) : PackToolsEvent()
    object TelegramUpToDate : PackToolsEvent()
    object TelegramFailed : PackToolsEvent()
    object ConversionBusy : PackToolsEvent()
    data class TelegramStarted(val title: String) : PackToolsEvent()
}

/** What the pack screen's menu needs to know. */
data class PackToolsState(
    val isTelegramPack: Boolean = false,
    val busy: Boolean = false,
    val name: String = "",
    val author: String = ""
)

/**
 * The pack screen's tools beyond picking stickers: copy, move and merge, editing a sticker's picture,
 * and checking Telegram for stickers added to the pack since it was brought over.
 */
class PackToolsViewModel(
    private val repository: StickerRepository,
    private val organizer: PackOrganizer,
    private val editor: PackEditor,
    private val engine: StickerConversionEngine,
    private val preferences: AppPreferences,
    private val conversions: ConversionManager
) : ViewModel() {

    private val _state = MutableStateFlow(PackToolsState())
    val state: StateFlow<PackToolsState> = _state.asStateFlow()
    private val _events = Channel<PackToolsEvent>(Channel.BUFFERED)
    val events: Flow<PackToolsEvent> = _events.receiveAsFlow()

    private var packId = ""

    fun load(packId: String) {
        if (this.packId == packId) return
        this.packId = packId
        viewModelScope.launch { refreshPack() }
    }

    private suspend fun refreshPack() {
        val pack = repository.getPackById(packId) ?: return
        _state.value = _state.value.copy(isTelegramPack = isTelegramPack(pack), name = pack.name, author = pack.publisher)
    }

    /** Gives the pack a new name and author. */
    fun rename(name: String, author: String) = run(reload = false) {
        organizer.rename(packId, name.trim(), author.trim())
        refreshPack()
        PackToolsEvent.Renamed
    }

    /** Makes a sticker the pack's icon. */
    fun setCover(sticker: StickerEntity) = run(reload = false) {
        if (organizer.setCover(packId, sticker)) PackToolsEvent.CoverChanged else PackToolsEvent.Failed
    }

    /** The packs a sticker can be copied, moved or merged into. */
    suspend fun targets(): List<PackChoice> = organizer.targets(packId)

    fun copy(sticker: StickerEntity, target: StickerPackEntity) = run {
        if (organizer.copy(sticker, target.identifier)) PackToolsEvent.Copied(target.name) else PackToolsEvent.Failed
    }

    fun move(sticker: StickerEntity, target: StickerPackEntity) = run {
        if (organizer.move(sticker, target.identifier)) PackToolsEvent.Moved(target.name) else PackToolsEvent.Failed
    }

    fun merge(target: StickerPackEntity) = run {
        conversions.forget(packId) // a conversion of this pack must not write into a deleted folder
        val count = organizer.merge(packId, target.identifier)
        PackToolsEvent.Merged(target.identifier, target.name, count)
    }

    /** Puts the sticker editor's picture in place of a sticker's; a moving sticker stays moving. */
    fun replacePicture(sticker: StickerEntity, edited: Uri) = run {
        val out = File(File(sticker.imageFile).parentFile, "edited_${System.currentTimeMillis()}.webp")
        val input = File(requireNotNull(edited.path))
        val ok = engine.convertSticker(input, out, isAnimatedPack = sticker.isAnimated) is StickerConversionResult.Success
        if (ok) {
            editor.replaceImage(sticker.id, out.absolutePath, sticker.exportPackId)
            withContext(Dispatchers.IO) { File(sticker.imageFile).delete() }
            preferences.skipStickers(packId, listOf(File(sticker.imageFile).nameWithoutExtension))
            PackToolsEvent.PictureReplaced
        } else {
            PackToolsEvent.Failed
        }
    }

    /** Asks Telegram how many stickers the pack has that are not here yet. */
    fun checkTelegram() = run(reload = false) {
        val set = repository.fetchTelegramPackMetadata(packId).getOrNull() ?: return@run PackToolsEvent.TelegramFailed
        val known = repository.getStickersForPackSync(packId)
            .filter { it.imageFile.isNotEmpty() }
            .map { File(it.imageFile).nameWithoutExtension }
            .toSet() + preferences.skippedStickers(packId)
        val missing = set.stickers.count { it.fileUniqueId !in known }
        if (missing == 0) PackToolsEvent.TelegramUpToDate else PackToolsEvent.TelegramNew(missing, set.title.ifBlank { packId })
    }

    /** Downloads and converts the new stickers; they are added at the end of the pack. */
    fun startTelegramUpdate(title: String) {
        val running = conversions.progressData.value
        if (running.isRunning && running.packName != packId) {
            _events.trySend(PackToolsEvent.ConversionBusy)
            return
        }
        conversions.initAndStart(packId, title, convertAll = true, forceRestart = true)
        _events.trySend(PackToolsEvent.TelegramStarted(title))
    }

    /** Runs one change at a time; afterwards the list loads again unless [reload] is false. */
    private fun run(reload: Boolean = true, block: suspend () -> PackToolsEvent) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true)
        viewModelScope.launch {
            val event = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("StickerPort:PackTools", "Pack change failed", e)
                PackToolsEvent.Failed
            }
            _state.value = _state.value.copy(busy = false)
            _events.send(event)
            if (reload && event != PackToolsEvent.Failed) _events.send(PackToolsEvent.Changed)
        }
    }

    private companion object {
        val TELEGRAM_NAME = Regex("^[A-Za-z0-9_]{1,64}$")

        /** Packs brought over from Telegram keep the Telegram pack's name as their id. */
        fun isTelegramPack(pack: StickerPackEntity) =
            pack.parentPackId == null && TELEGRAM_NAME.matches(pack.identifier) &&
                SAVED_HERE.none { pack.identifier.startsWith(it) }

        /** Ids StickerPort gives packs it made itself or brought from elsewhere. */
        val SAVED_HERE = listOf("custom_", "restored_", "signal_")
    }
}
