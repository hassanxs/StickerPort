package pk.org.x.stickerport.data.repository

import pk.org.x.stickerport.data.local.AppPreferences
import pk.org.x.stickerport.data.local.dao.StickerEditDao
import pk.org.x.stickerport.data.local.entity.StickerPackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Deleted packs wait here for [KEEP_DAYS] days, so a wrong tap can be undone. Packs already added to
 * WhatsApp stay there meanwhile; going for good removes their files too.
 */
class PackBin(
    private val repository: StickerRepository,
    private val dao: StickerEditDao,
    private val preferences: AppPreferences,
    private val filesDir: File,
    private val cacheDir: File
) {
    suspend fun moveToBin(packId: String) = dao.setDeletedAt(packId, System.currentTimeMillis())

    suspend fun restore(packId: String) = dao.setDeletedAt(packId, null)

    suspend fun binned(): List<StickerPackEntity> = dao.getBinnedPacks()

    /** True when [packId] is in the bin, i.e. it exists but is not shown. */
    suspend fun isBinned(packId: String): Boolean = repository.getPackById(packId)?.deletedAt != null

    /** Deletes a pack, its stickers and files for good. */
    suspend fun purge(packId: String) = withContext(Dispatchers.IO) {
        repository.deletePack(packId) // stickers and WhatsApp packs go with it
        File(filesDir, "packs/$packId").deleteRecursively()
        File(cacheDir, "telegram/$packId").deleteRecursively()
        preferences.forgetSkippedStickers(packId)
    }

    /** A pack brought over again under the same id starts fresh, instead of filling a pack in the bin. */
    suspend fun purgeIfBinned(packId: String) {
        if (isBinned(packId)) purge(packId)
    }

    suspend fun emptyBin() = binned().forEach { purge(it.identifier) }

    /** Packs in the bin longer than [KEEP_DAYS] days go for good. */
    suspend fun purgeExpired(now: Long = System.currentTimeMillis()) {
        binned().filter { now - (it.deletedAt ?: now) > KEEP_MS }.forEach { purge(it.identifier) }
    }

    companion object {
        const val KEEP_DAYS = 7
        private const val KEEP_MS = KEEP_DAYS * 24L * 60 * 60 * 1000

        /** Whole days left before a pack deleted at [deletedAt] goes for good. */
        fun daysLeft(deletedAt: Long, now: Long = System.currentTimeMillis()): Int {
            val day = 24L * 60 * 60 * 1000
            val left = deletedAt + KEEP_MS - now
            return ((left + day - 1) / day).toInt().coerceIn(0, KEEP_DAYS)
        }
    }
}
