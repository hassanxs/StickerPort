package pk.org.x.stickerport.data.telegram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SetNameTest {

    private val telegramRule = Regex("^[a-z][a-z0-9]*(_[a-z0-9]+)*$")

    @Test
    fun `title becomes a readable name`() {
        assertEquals("porty_test_k3x9", setNameFor("Porty Test", "k3x9"))
        assertEquals("cafe_creme_ab12", setNameFor("Café   Crème!!", "ab12"))
    }

    @Test
    fun `names always start with a letter`() {
        assertEquals("sp_2024_cats_ab12", setNameFor("2024 Cats", "ab12"))
        assertEquals("sp_ab12", setNameFor("😀😀", "ab12"))
        assertEquals("sp_ab12", setNameFor("", "ab12"))
    }

    @Test
    fun `long titles are cut and still follow Telegram's rules`() {
        val name = setNameFor("A very long sticker pack title that goes on and on", "zz99")
        assertTrue(name.length <= 25)
        assertTrue(name, telegramRule.matches(name))
        assertTrue(telegramRule.matches(setNameFor("__Hi -- there__", "a1b2")))
    }
}
