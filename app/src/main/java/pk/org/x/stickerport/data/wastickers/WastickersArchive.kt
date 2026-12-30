package pk.org.x.stickerport.data.wastickers

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A file that is not a usable .wastickers pack. */
class WastickersException(message: String) : IOException(message)

/**
 * Reads and writes .wastickers files: a zip holding title.txt, author.txt, a cover.png tray icon
 * and the sticker images, the layout sticker apps share with each other.
 */
object WastickersArchive {
    const val EXTENSION = ".wastickers"
    const val TITLE_FILE = "title.txt"
    const val AUTHOR_FILE = "author.txt"
    const val COVER_FILE = "cover.png"

    private val IMAGE_TYPES = setOf("webp", "png", "jpg", "jpeg", "gif")
    private val COVER_NAMES = setOf("cover", "tray", "icon")
    private const val MAX_ENTRIES = 200
    private const val MAX_ENTRY_BYTES = 5L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 60L * 1024 * 1024
    private const val MAX_TEXT_BYTES = 4 * 1024
    private const val MAX_TEXT_CHARS = 128 // WhatsApp's limit for pack name and publisher

    data class Contents(val title: String, val author: String, val cover: File?, val stickers: List<File>)

    /** Writes a pack; stickers keep their own file type and are numbered in order. */
    fun write(out: OutputStream, title: String, author: String, coverPng: ByteArray?, stickers: List<File>) {
        ZipOutputStream(out).use { zip ->
            zip.putText(TITLE_FILE, title)
            zip.putText(AUTHOR_FILE, author)
            if (coverPng != null) {
                zip.putNextEntry(ZipEntry(COVER_FILE))
                zip.write(coverPng)
                zip.closeEntry()
            }
            val width = stickers.size.toString().length.coerceAtLeast(2)
            stickers.forEachIndexed { i, file ->
                val type = file.extension.lowercase().ifEmpty { "webp" }
                zip.putNextEntry(ZipEntry("sticker_${(i + 1).toString().padStart(width, '0')}.$type"))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /**
     * Unpacks a pack into [dir], which should be empty. Folder names inside the zip are ignored, so no
     * entry can land outside [dir]. Throws [WastickersException] when the file is not a pack.
     */
    fun read(input: InputStream, dir: File): Contents {
        dir.mkdirs()
        val unpacked = Unpacked(dir)
        try {
            ZipInputStream(input).use { zip -> generateSequence { zip.nextEntry }.forEach { unpacked.take(it, zip) } }
        } catch (e: WastickersException) {
            throw e
        } catch (e: IOException) {
            fail("Not a zip file: ${e.message}")
        } catch (e: IllegalArgumentException) {
            fail("Broken zip file: ${e.message}") // bad entry names
        }
        return unpacked.contents()
    }

    private fun fail(message: String): Nothing = throw WastickersException(message)

    /** Collects one zip's entries as they stream past. */
    private class Unpacked(private val dir: File) {
        private var title = ""
        private var author = ""
        private var cover: File? = null
        private val stickers = mutableListOf<Pair<String, File>>()
        private var entries = 0
        private var total = 0L

        fun take(entry: ZipEntry, zip: ZipInputStream) {
            if (++entries > MAX_ENTRIES) fail("Too many files")
            val name = entry.name.replace('\\', '/').substringAfterLast('/')
            val hidden = name.startsWith(".") || "__MACOSX" in entry.name
            if (entry.isDirectory || name.isEmpty() || hidden) return
            val lower = name.lowercase()
            val type = lower.substringAfterLast('.', "")
            when {
                lower == TITLE_FILE -> title = zip.readText()
                lower == AUTHOR_FILE -> author = zip.readText()
                type in IMAGE_TYPES -> takeImage(name, lower.substringBeforeLast('.') in COVER_NAMES, type, zip)
            }
        }

        private fun takeImage(name: String, isCover: Boolean, type: String, zip: ZipInputStream) {
            val target = File(dir, if (isCover) "cover.$type" else "sticker_${stickers.size}.$type")
            total += zip.copyLimited(target)
            if (total > MAX_TOTAL_BYTES) fail("Pack is too large")
            if (isCover) cover = target else stickers += name to target
        }

        fun contents(): Contents {
            if (stickers.isEmpty()) fail("No stickers in the file")
            val ordered = stickers.sortedWith { a, b -> naturalCompare(a.first, b.first) }.map { it.second }
            return Contents(title, author, cover, ordered)
        }
    }

    /** "sticker_2" before "sticker_10". */
    internal fun naturalCompare(a: String, b: String): Int {
        val pattern = Regex("\\d+|\\D+")
        val left = pattern.findAll(a.lowercase()).map { it.value }.toList()
        val right = pattern.findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(left.size, right.size)) {
            val x = left[i]
            val y = right[i]
            val result = if (x[0].isDigit() && y[0].isDigit()) {
                x.trimStart('0').length.compareTo(y.trimStart('0').length).takeIf { it != 0 }
                    ?: x.trimStart('0').compareTo(y.trimStart('0'))
            } else {
                x.compareTo(y)
            }
            if (result != 0) return result
        }
        return left.size.compareTo(right.size)
    }

    private fun ZipOutputStream.putText(name: String, text: String) {
        putNextEntry(ZipEntry(name))
        write(text.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun ZipInputStream.readText(): String {
        val bytes = readNBytesCompat(MAX_TEXT_BYTES)
        return String(bytes, Charsets.UTF_8).removePrefix("\uFEFF").trim().take(MAX_TEXT_CHARS)
    }

    private fun ZipInputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        while (out.size() < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun ZipInputStream.copyLimited(target: File): Long {
        var written = 0L
        target.outputStream().use { out ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = read(buffer)
                if (read < 0) break
                written += read
                if (written > MAX_ENTRY_BYTES) throw WastickersException("${target.name} is too large")
                out.write(buffer, 0, read)
            }
        }
        return written
    }
}
