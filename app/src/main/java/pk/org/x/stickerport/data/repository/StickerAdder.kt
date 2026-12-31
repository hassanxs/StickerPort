package pk.org.x.stickerport.data.repository

import android.content.Context
import android.net.Uri
import android.util.Log
import pk.org.x.stickerport.data.emoji.EmojiSuggester
import pk.org.x.stickerport.data.emoji.StickerWords
import pk.org.x.stickerport.data.local.entity.StickerEntity
import pk.org.x.stickerport.engine.StickerConversionEngine
import pk.org.x.stickerport.engine.StickerConversionResult
import pk.org.x.stickerport.engine.decoder.VideoClip
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** One picture, GIF or video to add; [clip] is the part of a video to use. */
data class StickerInput(val uri: Uri, val clip: VideoClip? = null)

/**
 * Converts pictures, GIFs and videos and adds them to the end of a saved pack. Each keeps its own
 * kind: a saved pack may hold both, and its WhatsApp packs are split by kind when exported.
 */
class StickerAdder(
    context: Context,
    private val repository: StickerRepository,
    private val editor: PackEditor,
    private val engine: StickerConversionEngine,
    private val stickerLabel: (Int) -> String
) {
    private val appContext = context.applicationContext
    private val emojiSuggester = EmojiSuggester(appContext)

    /** Returns how many were added; the others could not be read or converted. */
    suspend fun add(packId: String, inputs: List<StickerInput>): Int {
        if (inputs.isEmpty()) return 0
        val stamp = System.currentTimeMillis()
        val made = withContext(Dispatchers.IO) { convertAll(packId, inputs, stamp) }
        if (made.isEmpty()) return 0
        // New stickers join the selection when they are the kind already picked (WhatsApp packs cannot mix kinds).
        val pickedKind = repository.getStickersForPackSync(packId).firstOrNull { it.isSelected }?.isAnimated
        val first = editor.nextPosition(packId)
        // words typed in the editor, by the file each input becomes (see convertAll)
        val words = inputs.withIndex().associate { (i, input) -> outName(stamp, i) to StickerWords.of(input.uri.toString()) }
        val emojis = made.map { (file, _) -> emojiSuggester.suggest(file, words[file.name]).joinToString(",").ifEmpty { DEFAULT_EMOJI } }
        repository.insertStickers(made.mapIndexed { i, (file, animated) ->
            StickerEntity(
                packId = packId,
                imageFile = file.absolutePath,
                emojis = emojis[i],
                accessibilityText = stickerLabel(first + i + 1),
                status = STATUS_READY,
                isSelected = pickedKind == null || pickedKind == animated,
                isAnimated = animated,
                position = first + i
            )
        })
        return made.size
    }

    private suspend fun convertAll(packId: String, inputs: List<StickerInput>, stamp: Long): List<Pair<File, Boolean>> {
        val packDir = File(appContext.filesDir, "packs/$packId").apply { mkdirs() }
        val workDir = File(appContext.cacheDir, "add_$stamp").apply { mkdirs() }
        return try {
            inputs.mapIndexedNotNull { i, input -> convertOne(input, File(workDir, "input_$i"), File(packDir, outName(stamp, i))) }
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun outName(stamp: Long, index: Int) = "added_${stamp}_$index.webp"

    private suspend fun convertOne(input: StickerInput, copy: File, out: File): Pair<File, Boolean>? = try {
        appContext.contentResolver.openInputStream(input.uri)?.use { src -> copy.outputStream().use { src.copyTo(it) } }
        if (copy.length() == 0L) {
            null
        } else {
            val animated = engine.isAnimatedSource(copy)
            val ok = engine.convertSticker(copy, out, animated, input.clip) is StickerConversionResult.Success
            if (ok) out to animated else null.also { out.delete() }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("StickerPort:Adder", "Cannot add ${input.uri}", e)
        out.delete()
        null
    }

    private companion object {
        const val STATUS_READY = "READY"
        const val DEFAULT_EMOJI = "😀"
    }
}
