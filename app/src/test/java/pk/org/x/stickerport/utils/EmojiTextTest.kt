package pk.org.x.stickerport.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EmojiTextTest {

    @Test
    fun `keeps only emojis, whole`() {
        assertEquals(listOf("😀", "🇵🇰", "👍🏽", "👨‍👩‍👧"), EmojiText.parse("a😀 b🇵🇰,👍🏽 hi 👨‍👩‍👧!"))
    }

    @Test
    fun `heart with variation selector and keycaps count as emojis, plain digits do not`() {
        assertEquals(listOf("❤️", "1️⃣"), EmojiText.parse("❤️ 1️⃣ 7 #"))
    }

    @Test
    fun `stored form has at most three, comma separated`() {
        assertEquals("😀,😂,🥲", EmojiText.toStored("😀😂🥲🔥"))
        assertEquals("", EmojiText.toStored("no emojis here"))
    }

    @Test
    fun `stored form reads back without commas`() {
        assertEquals("😀😂", EmojiText.fromStored("😀,😂"))
    }
}
