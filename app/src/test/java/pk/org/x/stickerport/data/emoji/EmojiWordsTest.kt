package pk.org.x.stickerport.data.emoji

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EmojiWordsTest {

    @Test
    fun `English, Roman Urdu and Urdu words call up emojis`() {
        assertEquals(listOf("❤️"), EmojiWords.forWords("Love you"))
        assertEquals(listOf("🤩", "🙏"), EmojiWords.forWords("Kamal hai, shukriya!"))
        assertEquals(listOf("🤩"), EmojiWords.forWords("یار کمال ہو گیا"))
    }

    @Test
    fun `typed emojis come first and there are at most three`() {
        assertEquals(listOf("🐱", "❤️", "😂"), EmojiWords.forWords("🐱 love lol wow thanks"))
        assertEquals(emptyList<String>(), EmojiWords.forWords("just words"))
    }

    @Test
    fun `picture labels map regardless of case`() {
        assertEquals("🐱", EmojiWords.forLabel("Cat"))
        assertEquals("🎸", EmojiWords.forLabel("musical instrument"))
        assertNull(EmojiWords.forLabel("Porcelain"))
    }
}
