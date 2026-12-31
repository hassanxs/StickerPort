package pk.org.x.stickerport.data.telegram

import android.content.Intent
import org.robolectric.RuntimeEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class TelegramLinksTest {

    @Test
    fun `bot links use tg resolve in the app and t me on the web`() {
        assertEquals("tg://resolve?domain=stickerporting_bot&start=stickerport", TelegramLinks.botAppLink("stickerporting_bot", "stickerport"))
        assertEquals("https://t.me/stickerporting_bot?start=stickerport", TelegramLinks.botWebLink("stickerporting_bot", "stickerport"))
        assertEquals("tg://resolve?domain=stickerporting_bot", TelegramLinks.botAppLink("stickerporting_bot"))
    }

    @Test
    fun `pack links become tg addstickers and other links stay web only`() {
        assertEquals("tg://addstickers?set=Cats_by_stickerporting_bot", TelegramLinks.appLinkFor("https://t.me/addstickers/Cats_by_stickerporting_bot"))
        assertEquals("tg://addstickers?set=Cats", TelegramLinks.appLinkFor("https://telegram.me/addstickers/Cats"))
        assertNull(TelegramLinks.appLinkFor("https://t.me/stickerporting_bot"))
        assertNull(TelegramLinks.appLinkFor("https://example.com/addstickers/Cats"))
        assertNull(TelegramLinks.appLinkFor("https://t.me/addstickers/bad&name"))
    }

    @Test
    fun `the app link is tried first`() {
        val app = RuntimeEnvironment.getApplication()
        // Robolectric starts any intent, so the first try (the Telegram app) is the one that goes out.
        assertTrue(TelegramLinks.openBot(app, "stickerporting_bot", "stickerport"))
        val sent = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, sent.action)
        assertEquals("tg://resolve?domain=stickerporting_bot&start=stickerport", sent.dataString)
    }
}
