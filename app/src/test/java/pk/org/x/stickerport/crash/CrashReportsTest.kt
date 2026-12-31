package pk.org.x.stickerport.crash

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class CrashReportsTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun `report starts with the app, phone and thread, then the error and its cause`() {
        val report = CrashReports.describe("main", IllegalStateException("boom", RuntimeException("root")))
        val lines = report.lines()
        assertTrue(lines[0], lines[0].startsWith("StickerPort "))
        assertTrue(lines[1], lines[1].startsWith("Android "))
        assertEquals("Thread: main", lines[3])
        assertTrue(report.contains("java.lang.IllegalStateException: boom"))
        assertTrue(report.contains("Caused by: java.lang.RuntimeException: root"))
    }

    @Test
    fun `a waiting report is read until it is discarded`() {
        File(context.filesDir, "crash").mkdirs()
        File(context.filesDir, "crash/last.txt").writeText("report")
        assertEquals("report", CrashReports.pending(context))
        CrashReports.discard(context)
        assertNull(CrashReports.pending(context))
    }
}
