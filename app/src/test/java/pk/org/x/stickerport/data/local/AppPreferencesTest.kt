package pk.org.x.stickerport.data.local

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class AppPreferencesTest {

    private lateinit var prefs: AppPreferences

    @Before
    fun setUp() {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences(AppPreferences.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        prefs = AppPreferences(ctx)
    }

    @Test
    fun `defaults match expected workflow behavior`() {
        assertEquals("", prefs.defaultAuthor)
        assertEquals(AppPreferences.THEME_SYSTEM, prefs.themeMode)
        assertTrue(prefs.preferUnexportedSelection)
        assertFalse(prefs.defaultConvertFirst30)
    }

    @Test
    fun `persists trimmed author and workflow switches`() {
        prefs.defaultAuthor = "  Hassan  "
        prefs.preferUnexportedSelection = false
        prefs.defaultConvertFirst30 = true

        val reloaded = AppPreferences(RuntimeEnvironment.getApplication())
        assertEquals("Hassan", reloaded.defaultAuthor)
        assertFalse(reloaded.preferUnexportedSelection)
        assertTrue(reloaded.defaultConvertFirst30)
    }

    @Test
    fun `new packs are by StickerPort unless a default author is set`() {
        assertEquals("StickerPort", prefs.packAuthor)
        prefs.defaultAuthor = "Hassan"
        assertEquals("Hassan", prefs.packAuthor)
        prefs.defaultAuthor = "   "
        assertEquals("StickerPort", prefs.packAuthor)
    }
}
