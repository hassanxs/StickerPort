package pk.org.x.stickerport.data.backup

import pk.org.x.stickerport.data.local.entity.StickerEntity
import pk.org.x.stickerport.data.local.entity.StickerPackEntity
import pk.org.x.stickerport.data.repository.StickerRepository
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** How many packs and stickers a backup or restore handled; [skipped] packs were already in the app. */
data class BackupResult(val packs: Int, val stickers: Int, val skipped: Int = 0)

/**
 * Backs up every library pack to one file and restores packs from it. [stickerLabel] names a sticker
 * for screen readers from its number.
 */
class PackBackup(
    private val repository: StickerRepository,
    private val filesDir: File,
    private val stickerLabel: (Int) -> String
) {

    private companion object {
        const val STATUS_READY = "READY"
        const val DEFAULT_EMOJI = "😀"
        val SAFE_ID = Regex("^[A-Za-z0-9_]{1,64}$")
    }

    /** Writes the backup; call off the main thread. */
    suspend fun backUp(out: OutputStream, appVersion: String): BackupResult {
        val packs = repository.getAllPacksSync().mapNotNull { pack ->
            val stickers = repository.getStickersForPackSync(pack.identifier).filter { it.status == STATUS_READY }
            if (stickers.isEmpty()) return@mapNotNull null
            BackupPack(
                identifier = pack.identifier,
                name = pack.name,
                publisher = pack.publisher,
                isAnimated = pack.animatedStickerPack,
                tray = pack.trayImageFile.takeIf { it.isNotEmpty() }?.let(::File),
                stickers = stickers.map { BackupSticker(File(it.imageFile), it.emojis, it.isAnimated, it.isSelected) }
            )
        }
        BackupArchive.write(out, packs, appVersion)
        return BackupResult(packs.size, packs.sumOf { it.stickers.size })
    }

    /** Adds the backup's packs to the app; packs already here are left alone. Call off the main thread. */
    suspend fun restore(input: InputStream, workDir: File): BackupResult {
        try {
            val packs = BackupArchive.read(input, workDir)
            var restored = 0
            var stickers = 0
            var skipped = 0
            val stamp = System.currentTimeMillis()
            packs.forEachIndexed { i, pack ->
                val existing = if (SAFE_ID.matches(pack.identifier)) repository.getPackById(pack.identifier) else null
                if (pack.stickers.isEmpty() || (existing != null && existing.deletedAt == null)) {
                    skipped++
                    return@forEachIndexed
                }
                // A pack waiting in the bin gives way to the one in the backup.
                if (existing != null) repository.deletePack(existing.identifier)
                val id = pack.identifier.takeIf { SAFE_ID.matches(it) } ?: "restored_${stamp}_$i"
                stickers += restorePack(id, pack)
                restored++
            }
            return BackupResult(restored, stickers, skipped)
        } finally {
            workDir.deleteRecursively()
        }
    }

    private suspend fun restorePack(id: String, pack: BackupPack): Int {
        val dir = File(filesDir, "packs/$id").apply { mkdirs() }
        val tray = pack.tray?.let { it.copyTo(File(dir, "tray.${it.extension}"), overwrite = true) }
        val files = pack.stickers.mapIndexed { i, s -> s.file.copyTo(File(dir, "sticker_$i.${s.file.extension}"), overwrite = true) }
        repository.insertPack(
            StickerPackEntity(
                identifier = id,
                name = pack.name.ifBlank { id },
                publisher = pack.publisher,
                trayImageFile = tray?.absolutePath.orEmpty(),
                publisherEmail = "",
                publisherWebsite = "",
                privacyPolicyWebsite = "",
                licenseAgreementWebsite = "",
                animatedStickerPack = pack.isAnimated,
                imageDataVersion = "1",
                avoidCache = false,
                sizeBytes = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() },
                dateAdded = System.currentTimeMillis()
            )
        )
        repository.insertStickers(pack.stickers.mapIndexed { i, s ->
            StickerEntity(
                packId = id,
                imageFile = files[i].absolutePath,
                emojis = s.emojis.ifBlank { DEFAULT_EMOJI },
                accessibilityText = stickerLabel(i + 1),
                status = STATUS_READY,
                isSelected = s.isSelected,
                isAnimated = s.isAnimated,
                position = i
            )
        })
        return pack.stickers.size
    }
}
