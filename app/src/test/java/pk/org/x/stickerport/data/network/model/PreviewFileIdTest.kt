package pk.org.x.stickerport.data.network.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PreviewFileIdTest {

    private fun sticker(id: String, animated: Boolean = false, video: Boolean = false, thumb: String? = "t_$id") =
        TelegramSticker(id, "u_$id", animated, video, thumbnail = thumb?.let { PhotoSize(it) })

    @Test
    fun `animated packs use the first sticker's still thumbnail, not the animated set thumbnail`() {
        val set = TelegramStickerSet("p", "P", listOf(sticker("a", animated = true)), thumbnail = PhotoSize("set_tgs"))
        assertEquals("t_a", set.previewFileId)
    }

    @Test
    fun `video packs use the first sticker's still thumbnail`() {
        val set = TelegramStickerSet("p", "P", listOf(sticker("v", video = true)), thumbnail = PhotoSize("set_webm"))
        assertEquals("t_v", set.previewFileId)
    }

    @Test
    fun `still packs keep their own set thumbnail`() {
        val set = TelegramStickerSet("p", "P", listOf(sticker("s")), thumbnail = PhotoSize("set_webp"))
        assertEquals("set_webp", set.previewFileId)
    }

    @Test
    fun `an animated pack without sticker thumbnails falls back to the set thumbnail`() {
        val set = TelegramStickerSet("p", "P", listOf(sticker("a", animated = true, thumb = null)), thumbnail = PhotoSize("set"))
        assertEquals("set", set.previewFileId)
    }

    @Test
    fun `a still sticker file is the last resort, an animated one never`() {
        assertEquals("s", TelegramStickerSet("p", "P", listOf(sticker("s", thumb = null))).previewFileId)
        assertNull(TelegramStickerSet("p", "P", listOf(sticker("a", animated = true, thumb = null))).previewFileId)
    }
}
