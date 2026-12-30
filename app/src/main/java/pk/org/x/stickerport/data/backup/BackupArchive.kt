package pk.org.x.stickerport.data.backup

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A file that is not a usable StickerPort backup. */
class BackupException(message: String) : IOException(message)

/** One sticker in a backup: its file and what StickerPort knows about it. */
data class BackupSticker(val file: File, val emojis: String, val isAnimated: Boolean, val isSelected: Boolean)

/** One pack in a backup, its stickers in order. */
data class BackupPack(
    val identifier: String,
    val name: String,
    val publisher: String,
    val isAnimated: Boolean,
    val tray: File?,
    val stickers: List<BackupSticker>
)

/**
 * The StickerPort backup file: a zip with manifest.json and each pack's files under packs/N/.
 * Unlike .wastickers it keeps emojis, order, both kinds of stickers and every pack in one file.
 */
object BackupArchive {
    const val EXTENSION = ".stickerport"
    private const val FORMAT = "stickerport-backup"
    private const val VERSION = 1
    private const val MANIFEST = "manifest.json"
    private val ENTRY_NAME = Regex("^packs/(\\d{1,5})/([A-Za-z0-9_.-]{1,80})$")
    private const val MAX_ENTRIES = 20_000
    private const val MAX_ENTRY_BYTES = 6L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 1024L * 1024 * 1024
    private const val MAX_MANIFEST_BYTES = 8 * 1024 * 1024

    fun write(out: OutputStream, packs: List<BackupPack>, appVersion: String) {
        val manifest = JSONArray()
        ZipOutputStream(out).use { zip ->
            packs.forEachIndexed { p, pack ->
                val prefix = "packs/$p/"
                val tray = pack.tray?.takeIf { it.isFile }?.let { addFile(zip, prefix + "tray.${it.extension.ifEmpty { "webp" }}", it) }
                val stickers = JSONArray()
                pack.stickers.forEachIndexed { i, sticker ->
                    if (!sticker.file.isFile) return@forEachIndexed
                    val name = addFile(zip, prefix + "sticker_$i.${sticker.file.extension.ifEmpty { "webp" }}", sticker.file)
                    stickers.put(
                        JSONObject().put("file", name).put("emojis", sticker.emojis)
                            .put("animated", sticker.isAnimated).put("selected", sticker.isSelected)
                    )
                }
                manifest.put(
                    JSONObject().put("identifier", pack.identifier).put("name", pack.name).put("publisher", pack.publisher)
                        .put("animated", pack.isAnimated).put("tray", tray ?: JSONObject.NULL).put("stickers", stickers)
                )
            }
            zip.putNextEntry(ZipEntry(MANIFEST))
            val root = JSONObject().put("format", FORMAT).put("version", VERSION).put("app", appVersion).put("packs", manifest)
            zip.write(root.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }

    /** Unpacks a backup into [dir] and returns its packs; throws [BackupException] for anything else. */
    fun read(input: InputStream, dir: File): List<BackupPack> {
        dir.mkdirs()
        val unpacked = Unpacked(dir)
        try {
            ZipInputStream(input).use { zip -> generateSequence { zip.nextEntry }.forEach { unpacked.take(it, zip) } }
        } catch (e: BackupException) {
            throw e
        } catch (e: IOException) {
            fail("Not a zip file: ${e.message}")
        } catch (e: IllegalArgumentException) {
            fail("Broken zip file: ${e.message}")
        }
        return parse(unpacked.manifest ?: fail("No manifest"), dir)
    }

    /** Collects a backup's entries as they stream past; anything outside packs/N/ is skipped. */
    private class Unpacked(private val dir: File) {
        var manifest: String? = null
        private var entries = 0
        private var total = 0L

        fun take(entry: ZipEntry, zip: ZipInputStream) {
            if (++entries > MAX_ENTRIES) fail("Too many files")
            when {
                entry.isDirectory -> Unit
                entry.name == MANIFEST -> manifest = String(zip.readLimited(MAX_MANIFEST_BYTES.toLong()), Charsets.UTF_8)
                ENTRY_NAME.matches(entry.name) -> {
                    total += zip.copyLimited(File(dir, entry.name.replace('/', '_')))
                    if (total > MAX_TOTAL_BYTES) fail("Backup is too large")
                }
            }
        }
    }

    private fun parse(text: String, dir: File): List<BackupPack> = try {
        val root = JSONObject(text)
        if (root.optString("format") != FORMAT) fail("Not a StickerPort backup")
        if (root.optInt("version") > VERSION) fail("Made by a newer StickerPort")
        val packs = root.getJSONArray("packs")
        (0 until packs.length()).map { p ->
            val pack = packs.getJSONObject(p)
            val stickers = pack.getJSONArray("stickers")
            BackupPack(
                identifier = pack.getString("identifier"),
                name = pack.optString("name"),
                publisher = pack.optString("publisher"),
                isAnimated = pack.optBoolean("animated"),
                tray = pack.optString("tray").takeIf { it.isNotEmpty() && it != "null" }?.let { fileIn(dir, it) },
                stickers = (0 until stickers.length()).mapNotNull { i ->
                    val s = stickers.getJSONObject(i)
                    val file = fileIn(dir, s.getString("file")) ?: return@mapNotNull null
                    BackupSticker(file, s.optString("emojis"), s.optBoolean("animated"), s.optBoolean("selected", true))
                }
            )
        }
    } catch (e: JSONException) {
        fail("Broken manifest: ${e.message}")
    }

    /** The unpacked file for a manifest path, only if it is one of the backup's own files. */
    private fun fileIn(dir: File, name: String): File? =
        if (ENTRY_NAME.matches(name)) File(dir, name.replace('/', '_')).takeIf { it.isFile } else null

    private fun addFile(zip: ZipOutputStream, name: String, file: File): String {
        zip.putNextEntry(ZipEntry(name))
        file.inputStream().use { it.copyTo(zip) }
        zip.closeEntry()
        return name
    }

    private fun fail(message: String): Nothing = throw BackupException(message)

    private fun ZipInputStream.readLimited(limit: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            if (out.size() > limit) fail("File is too large")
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
                if (written > MAX_ENTRY_BYTES) fail("${target.name} is too large")
                out.write(buffer, 0, read)
            }
        }
        return written
    }
}
