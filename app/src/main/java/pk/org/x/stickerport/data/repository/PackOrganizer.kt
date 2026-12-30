package pk.org.x.stickerport.data.repository

import pk.org.x.stickerport.data.local.AppPreferences
import pk.org.x.stickerport.data.local.entity.StickerEntity
import pk.org.x.stickerport.data.local.entity.StickerPackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** A saved pack offered in a list, with its number of stickers so packs of the same name can be told apart. */
data class PackChoice(val pack: StickerPackEntity, val stickers: Int)

/** Copies and moves stickers between saved packs, and merges whole packs. */
class PackOrganizer(
    private val repository: StickerRepository,
    private val editor: PackEditor,
    private val preferences: AppPreferences,
    private val filesDir: File
) {

    /** Saved packs stickers can go to, newest first: every pack but [exceptPackId]. */
    suspend fun targets(exceptPackId: String? = null): List<PackChoice> =
        repository.getAllPacksSync()
            .filter { it.identifier != exceptPackId }
            .sortedByDescending { it.dateAdded }
            .map { PackChoice(it, repository.getReadyStickerCount(it.identifier)) }

    /** Puts a copy of [sticker] at the end of [targetPackId]. */
    suspend fun copy(sticker: StickerEntity, targetPackId: String): Boolean = copyAll(listOf(sticker), targetPackId) == 1

    /** Moves [sticker] to the end of [targetPackId]. */
    suspend fun move(sticker: StickerEntity, targetPackId: String): Boolean {
        if (!copy(sticker, targetPackId)) return false
        remove(sticker)
        return true
    }

    /** Deletes a sticker and its file; a Telegram sticker is not brought back by checking for new ones. */
    suspend fun remove(sticker: StickerEntity) {
        repository.deleteStickers(listOf(sticker.id))
        withContext(Dispatchers.IO) { File(sticker.imageFile).delete() }
        preferences.skipStickers(sticker.packId, listOf(File(sticker.imageFile).nameWithoutExtension))
    }

    /** Moves every ready sticker of [sourcePackId] into [targetPackId], then deletes the source pack. */
    suspend fun merge(sourcePackId: String, targetPackId: String): Int {
        val stickers = repository.getStickersForPackSync(sourcePackId).filter { it.status == STATUS_READY }
        val moved = copyAll(stickers, targetPackId)
        repository.deletePack(sourcePackId)
        preferences.forgetSkippedStickers(sourcePackId)
        withContext(Dispatchers.IO) { File(filesDir, "packs/$sourcePackId").deleteRecursively() }
        return moved
    }

    private suspend fun copyAll(stickers: List<StickerEntity>, targetPackId: String): Int {
        if (stickers.isEmpty()) return 0
        val stamp = System.currentTimeMillis()
        val dir = File(filesDir, "packs/$targetPackId")
        val copies = withContext(Dispatchers.IO) {
            dir.mkdirs()
            stickers.mapIndexedNotNull { i, sticker ->
                val target = File(dir, "moved_${stamp}_$i.${File(sticker.imageFile).extension.ifEmpty { "webp" }}")
                runCatching { File(sticker.imageFile).copyTo(target, overwrite = true) }.getOrNull()?.let { sticker to it }
            }
        }
        if (copies.isEmpty()) return 0
        val selectedKind = repository.getStickersForPackSync(targetPackId).firstOrNull { it.isSelected }?.isAnimated
        val first = editor.nextPosition(targetPackId)
        repository.insertStickers(copies.mapIndexed { i, (sticker, file) ->
            sticker.copy(
                id = 0,
                packId = targetPackId,
                imageFile = file.absolutePath,
                isSelected = selectedKind == null || selectedKind == sticker.isAnimated,
                exportPackId = null,
                position = first + i
            )
        })
        return copies.size
    }

    private companion object {
        const val STATUS_READY = "READY"
    }
}
