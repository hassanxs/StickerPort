package pk.org.x.stickerport.ui.editor

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class StickerNamesAndStylesTest {

    @Test
    fun `names split at commas, Urdu commas and new lines`() {
        assertEquals(listOf("Ammi", "Abbu", "علی", "Sara"), StickerNames.parse(" Ammi, Abbu،علی\nSara ,, Ammi"))
        assertEquals(StickerNames.MAX, StickerNames.parse((1..40).joinToString(",") { "N$it" }).size)
        assertTrue(StickerNames.parse(" , ").isEmpty())
    }

    @Test
    fun `a name goes on its own line under the words`() {
        assertEquals("Eid Mubarak\nAli", StickerLook(caption = "Eid Mubarak ").withName(" Ali").caption)
        assertEquals("Eid Mubarak", StickerLook(caption = "Eid Mubarak").withName(" ").caption)
    }

    @Test
    fun `a style keeps the words and changes the rest`() {
        val style = SavedStyle("Gold", StickerFont.RETRO, StickerColors.GOLD, true, Color.BLACK, TextMotion.POP, StickerFrame.MOON, Color.RED)
        val look = style.applyTo(StickerLook(caption = "Hello"))
        assertEquals("Hello", look.caption)
        assertEquals(StickerFont.RETRO, look.font)
        assertEquals(StickerColors.GOLD, look.textColor)
        assertEquals(StickerFrame.MOON, look.frame)
        assertEquals(TextMotion.POP, look.motion)
    }

    @Test
    fun `an English style keeps an Urdu font on Urdu words`() {
        val style = SavedStyle("Gold", StickerFont.RETRO, StickerColors.GOLD, true, Color.BLACK, TextMotion.POP, StickerFrame.MOON, Color.RED)
        val look = style.applyTo(StickerLook(caption = "عید مبارک", font = StickerFont.NASTALIQ))
        assertEquals(StickerFont.NASTALIQ, look.font)
        assertEquals(StickerColors.GOLD, look.textColor)
    }

    @Test
    fun `styles are kept, replaced by name, removed, and limited`() {
        val store = SavedStyles(RuntimeEnvironment.getApplication())
        val look = StickerLook(font = StickerFont.KUFI, textColor = Color.BLUE, frame = StickerFrame.CARD)
        assertTrue(store.add(SavedStyle.of("A", look)))
        assertTrue(store.add(SavedStyle.of("A", look.copy(textColor = Color.GREEN))))
        assertEquals(listOf(SavedStyle.of("A", look.copy(textColor = Color.GREEN))), store.all())
        store.remove("A")
        assertTrue(store.all().isEmpty())
        repeat(SavedStyles.MAX) { store.add(SavedStyle.of("S$it", look)) }
        assertTrue(store.isFull)
        assertFalse(store.add(SavedStyle.of("one more", look)))
    }

    @Test
    fun `an unknown font in a saved style is skipped`() {
        val json = SavedStyle.of("A", StickerLook()).toJson().put("font", "GONE")
        assertNull(SavedStyle.fromJson(json))
    }
}
