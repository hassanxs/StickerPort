package pk.org.x.stickerport.data.repository

import pk.org.x.stickerport.data.local.dao.StickerEditDao

/** Edits to a saved pack: a sticker's emojis and picture, and the order of the stickers. */
class PackEditor(private val dao: StickerEditDao) {

    suspend fun updateEmojis(stickerId: Long, emojis: String) = dao.updateEmojis(stickerId, emojis)

    suspend fun reorder(ids: List<Long>) = dao.reorder(ids)

    /** The place after the pack's last sticker. */
    suspend fun nextPosition(packId: String): Int = dao.maxPosition(packId) + 1

    /** Points a sticker at a new picture; the WhatsApp pack it is in, if any, fetches its pictures again. */
    suspend fun replaceImage(stickerId: Long, imageFile: String, exportPackId: String?) {
        dao.updateImage(stickerId, imageFile)
        exportPackId?.let { dao.bumpImageVersion(it) }
    }
}
