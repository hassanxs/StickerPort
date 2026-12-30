package pk.org.x.stickerport.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class PackBinTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L

    @Test
    fun `a pack deleted just now has the whole week left`() {
        assertEquals(PackBin.KEEP_DAYS, PackBin.daysLeft(now, now))
    }

    @Test
    fun `days left count down and part of a day counts as a day`() {
        assertEquals(6, PackBin.daysLeft(now - day, now))
        assertEquals(1, PackBin.daysLeft(now - 6 * day - 1000, now))
    }

    @Test
    fun `an expired pack has no days left`() {
        assertEquals(0, PackBin.daysLeft(now - 8 * day, now))
    }
}
