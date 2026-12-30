package pk.org.x.stickerport.data.repository

import pk.org.x.stickerport.data.local.dao.StickerEditDao

/** Edits to a saved pack: a sticker's emojis and the order of the stickers. */
class PackEditor(private val dao: StickerEditDao) {

    suspend fun updateEmojis(stickerId: Long, emojis: String) = dao.updateEmojis(stickerId, emojis)

    suspend fun reorder(ids: List<Long>) = dao.reorder(ids)

    /** The place after the pack's last sticker. */
    suspend fun nextPosition(packId: String): Int = dao.maxPosition(packId) + 1
}
