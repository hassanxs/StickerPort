package pk.org.x.stickerport.data.emoji

import android.content.Context
import android.graphics.BitmapFactory
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

/**
 * Suggests emojis for a sticker from its words and from what is in its picture. The picture part is
 * Google's ML Kit image labelling: it runs on the phone, with the model from Google Play services;
 * without it, only the words are used. Nothing leaves the phone.
 */
class EmojiSuggester(context: Context) {

    private val appContext = context.applicationContext
    private val labeler by lazy {
        ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(MIN_CONFIDENCE).build())
    }
    private var modelAsked = false

    /** Up to three emojis: the words' first, then the picture's. Empty when nothing fits. */
    suspend fun suggest(file: File, words: String? = null): List<String> {
        val fromWords = words?.let { EmojiWords.forWords(it) }.orEmpty()
        if (fromWords.size >= MAX) return fromWords.take(MAX)
        return (fromWords + forPicture(file)).distinct().take(MAX)
    }

    /** Emojis for what ML Kit sees in the picture, most certain first. */
    suspend fun forPicture(file: File): List<String> = withContext(Dispatchers.Default) {
        val bitmap = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() ?: return@withContext emptyList()
        try {
            if (!modelReady()) return@withContext emptyList()
            val labels = withTimeoutOrNull(LABEL_TIMEOUT_MS) { await(labeler.process(InputImage.fromBitmap(bitmap, 0))) }.orEmpty()
            labels.sortedByDescending { it.confidence }.mapNotNull { EmojiWords.forLabel(it.text) }.distinct().take(MAX)
        } catch (_: RuntimeException) {
            emptyList()
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * False when Play services says the labelling model is missing: it is then asked for, once. When
     * Play services cannot say (an older version), labelling is simply tried.
     */
    private suspend fun modelReady(): Boolean {
        val client = ModuleInstall.getClient(appContext)
        val ready = await(client.areModulesAvailable(labeler))?.areModulesAvailable() ?: return true
        if (!ready && !modelAsked) {
            modelAsked = true
            client.installModules(ModuleInstallRequest.newBuilder().addApi(labeler).build())
        }
        return ready
    }

    private suspend fun <T> await(task: Task<T>): T? = suspendCancellableCoroutine { continuation ->
        task.addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
            .addOnFailureListener { if (continuation.isActive) continuation.resume(null) }
            .addOnCanceledListener { if (continuation.isActive) continuation.resume(null) }
    }

    private companion object {
        const val MAX = 3
        const val MIN_CONFIDENCE = 0.6f
        const val LABEL_TIMEOUT_MS = 10_000L
    }
}

/**
 * The words on stickers the editor made, so their emojis can come from the words: the editor
 * remembers them by the picture it saved. Kept in memory only; a lost entry just means no words.
 */
object StickerWords {
    private const val KEEP = 200
    private val words = object : LinkedHashMap<String, String>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > KEEP
    }

    @Synchronized
    fun remember(uri: String, text: String) {
        if (text.isNotBlank()) words[uri] = text
    }

    @Synchronized
    fun of(uri: String): String? = words[uri]
}
