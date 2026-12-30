package pk.org.x.stickerport.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction

/** Changes made while editing a pack: emojis, pictures and the order of its stickers. */
@Dao
interface StickerEditDao {

    @Query("UPDATE stickers SET emojis = :emojis WHERE id = :stickerId")
    suspend fun updateEmojis(stickerId: Long, emojis: String)

    @Query("UPDATE stickers SET position = :position WHERE id = :stickerId")
    suspend fun updatePosition(stickerId: Long, position: Int)

    /** Gives the stickers [ids] the places 0, 1, 2… in that order. */
    @Transaction
    suspend fun reorder(ids: List<Long>) {
        ids.forEachIndexed { i, id -> updatePosition(id, i) }
    }

    @Query("UPDATE stickers SET imageFile = :imageFile WHERE id = :stickerId")
    suspend fun updateImage(stickerId: Long, imageFile: String)

    /** Makes WhatsApp fetch a pack's pictures again after one of them changed. */
    @Query("UPDATE sticker_packs SET imageDataVersion = CAST(CAST(imageDataVersion AS INTEGER) + 1 AS TEXT) WHERE identifier = :packId")
    suspend fun bumpImageVersion(packId: String)

    @Query("SELECT COALESCE(MAX(position), -1) FROM stickers WHERE packId = :packId")
    suspend fun maxPosition(packId: String): Int
}
