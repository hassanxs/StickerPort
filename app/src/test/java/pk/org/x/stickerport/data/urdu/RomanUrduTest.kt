package pk.org.x.stickerport.data.urdu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RomanUrduTest {

    @Test
    fun `known words come out exactly, with Urdu punctuation`() {
        assertEquals("یار کمال ہو گیا", RomanUrdu.convert("yaar kamal ho gaya"))
        assertEquals("کیا حال ہے؟", RomanUrdu.convert("Kya haal hai?"))
        assertEquals("آپ کا شکریہ", RomanUrdu.convert("aapka shukriya"))
    }

    @Test
    fun `other words are spelled by rule`() {
        assertEquals("کتاب", RomanUrdu.spell("kitaab"))
        assertEquals("بندر", RomanUrdu.spell("bandar"))
        assertEquals("یہ", RomanUrdu.spell("yeh"))
        assertEquals("آم", RomanUrdu.spell("aam"))
    }

    @Test
    fun `Roman Urdu is told apart from English`() {
        assertTrue(RomanUrdu.looksRomanUrdu("yaar kamal ho gaya"))
        assertTrue(RomanUrdu.looksRomanUrdu("main theek hoon"))
        assertFalse(RomanUrdu.looksRomanUrdu("Love you"))
        assertFalse(RomanUrdu.looksRomanUrdu("the main log"))
        assertFalse(RomanUrdu.looksRomanUrdu("یار کمال ہو گیا"))
    }
}
