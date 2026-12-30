package pk.org.x.stickerport.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class BackupArchiveTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun file(name: String, vararg bytes: Byte) = File(tmp.root, name).apply { writeBytes(bytes) }

    @Test
    fun `packs come back with emojis, order, kinds and icons`() {
        val packs = listOf(
            BackupPack(
                "HotCherry", "Hot Cherry", "Telegram", true, file("tray.webp", 9),
                listOf(
                    BackupSticker(file("b.webp", 2), "😀,😂", true, true),
                    BackupSticker(file("a.webp", 1), "🍒", true, false)
                )
            ),
            BackupPack("custom_1", "Mine", "Hassan", false, null, listOf(BackupSticker(file("c.webp", 3), "🙂", false, true)))
        )
        val out = ByteArrayOutputStream()
        BackupArchive.write(out, packs, "1.2.0")

        val read = BackupArchive.read(ByteArrayInputStream(out.toByteArray()), tmp.newFolder("in"))
        assertEquals(2, read.size)
        val cherry = read[0]
        assertEquals("HotCherry", cherry.identifier)
        assertEquals("Hot Cherry", cherry.name)
        assertTrue(cherry.isAnimated)
        assertArrayEquals(byteArrayOf(9), cherry.tray!!.readBytes())
        assertEquals(listOf("😀,😂", "🍒"), cherry.stickers.map { it.emojis })
        assertEquals(listOf<Byte>(2, 1), cherry.stickers.map { it.file.readBytes()[0] })
        assertEquals(listOf(true, false), cherry.stickers.map { it.isSelected })
        assertNull(read[1].tray)
        assertEquals("Hassan", read[1].publisher)
    }

    @Test(expected = BackupException::class)
    fun `a zip without a manifest is rejected`() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry("packs/0/sticker_0.webp")); it.write(1); it.closeEntry() }
        BackupArchive.read(ByteArrayInputStream(out.toByteArray()), tmp.newFolder("in"))
    }

    @Test(expected = BackupException::class)
    fun `a wastickers or other zip is not a backup`() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry("manifest.json")); it.write("""{"format":"other"}""".toByteArray()); it.closeEntry() }
        BackupArchive.read(ByteArrayInputStream(out.toByteArray()), tmp.newFolder("in"))
    }

    @Test
    fun `entries outside the pack folders are never written`() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("../evil.webp")); zip.write(1); zip.closeEntry()
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write("""{"format":"stickerport-backup","version":1,"packs":[]}""".toByteArray())
            zip.closeEntry()
        }
        val dir = tmp.newFolder("in")
        assertEquals(0, BackupArchive.read(ByteArrayInputStream(out.toByteArray()), dir).size)
        assertTrue(dir.listFiles()!!.isEmpty())
        assertTrue(!File(tmp.root, "evil.webp").exists())
    }
}
