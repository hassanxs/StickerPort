package pk.org.x.stickerport.data.wastickers

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class WastickersArchiveTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun sticker(name: String, bytes: ByteArray) = File(tmp.root, name).apply { writeBytes(bytes) }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun `written pack has the shared layout and reads back`() {
        val stickers = (1..3).map { sticker("s$it.webp", byteArrayOf(it.toByte(), 9, 9)) }
        val out = ByteArrayOutputStream()
        WastickersArchive.write(out, "Hot Cherry", "Hassan", byteArrayOf(1, 2, 3), stickers)

        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            while (true) names += (zip.nextEntry ?: break).name
        }
        assertEquals(listOf("title.txt", "author.txt", "cover.png", "sticker_01.webp", "sticker_02.webp", "sticker_03.webp"), names)

        val read = WastickersArchive.read(ByteArrayInputStream(out.toByteArray()), tmp.newFolder("in"))
        assertEquals("Hot Cherry", read.title)
        assertEquals("Hassan", read.author)
        assertArrayEquals(byteArrayOf(1, 2, 3), read.cover!!.readBytes())
        assertEquals(3, read.stickers.size)
        read.stickers.forEachIndexed { i, file -> assertArrayEquals(stickers[i].readBytes(), file.readBytes()) }
    }

    @Test
    fun `stickers come back in number order and folders inside the zip are ignored`() {
        val zip = zipOf(
            "pack/title.txt" to "\uFEFF  Animals \n".toByteArray(),
            "pack/10.png" to byteArrayOf(10),
            "pack/2.png" to byteArrayOf(2),
            "../../evil/1.webp" to byteArrayOf(1),
            "pack/tray.png" to byteArrayOf(7),
            "__MACOSX/pack/._2.png" to byteArrayOf(0),
            "pack/readme.md" to byteArrayOf(0)
        )
        val dir = tmp.newFolder("in")
        val read = WastickersArchive.read(ByteArrayInputStream(zip), dir)
        assertEquals("Animals", read.title)
        assertEquals("", read.author)
        assertEquals(listOf<Byte>(1, 2, 10), read.stickers.map { it.readBytes()[0] })
        assertEquals(7.toByte(), read.cover!!.readBytes()[0])
        assertTrue(read.stickers.all { it.parentFile == dir })
        assertTrue(dir.listFiles()!!.all { it.parentFile == dir })
    }

    @Test(expected = WastickersException::class)
    fun `a zip without stickers is rejected`() {
        WastickersArchive.read(ByteArrayInputStream(zipOf("title.txt" to "x".toByteArray())), tmp.newFolder("in"))
    }

    @Test(expected = WastickersException::class)
    fun `a file that is not a zip is rejected`() {
        WastickersArchive.read(ByteArrayInputStream("hello, not a zip".toByteArray()), tmp.newFolder("in"))
    }

    @Test
    fun `a pack without a cover still opens`() {
        val read = WastickersArchive.read(ByteArrayInputStream(zipOf("a.webp" to byteArrayOf(1))), tmp.newFolder("in"))
        assertNull(read.cover)
        assertNotNull(read.stickers.single())
    }

    @Test
    fun `natural order compares numbers by value`() {
        val sorted = listOf("sticker_10.webp", "sticker_2.webp", "sticker_01.webp", "a.webp")
            .sortedWith { a, b -> WastickersArchive.naturalCompare(a, b) }
        assertEquals(listOf("a.webp", "sticker_01.webp", "sticker_2.webp", "sticker_10.webp"), sorted)
    }
}
