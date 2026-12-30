package pk.org.x.stickerport.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import pk.org.x.stickerport.engine.StickerConversionEngine
import pk.org.x.stickerport.engine.decoder.AnimatedWebpDecoder
import pk.org.x.stickerport.engine.decoder.GifDecoder
import pk.org.x.stickerport.engine.decoder.VideoClip
import pk.org.x.stickerport.engine.decoder.VideoClipDecoder
import pk.org.x.stickerport.engine.frame.FrameData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The frames of a moving picture being edited, all the same size, with how long each shows. */
class FrameSet(frames: List<FrameData>) {
    var frames: List<FrameData> = frames
        private set

    val first: Bitmap get() = frames.first().bitmap

    /** Turns or mirrors every frame, like the still picture. */
    fun transform(matrix: Matrix) {
        frames = frames.map { FrameData(Bitmap.createBitmap(it.bitmap, 0, 0, it.bitmap.width, it.bitmap.height, matrix, true), it.durationMs) }
    }
}

/** Opens GIFs, animated WebPs and video clips for the editor. */
object AnimatedSource {
    /** At most this many frames are kept, so a long animation does not fill the memory. */
    const val MAX_FRAMES = 60
    private const val SIZE = StickerRenderer.SIZE
    private const val MAX_DURATION_MS = 10_000L
    private const val VIDEO_FPS = 15

    /** The frames of [uri], or null when it is not a moving picture (or cannot be read). */
    suspend fun load(context: Context, uri: Uri, clip: VideoClip?): FrameSet? = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "editor_source_${System.currentTimeMillis()}")
        try {
            val copied = if (uri.scheme == "file") {
                File(requireNotNull(uri.path)).copyTo(file, overwrite = true)
            } else {
                context.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
            }
            if (copied == null || file.length() == 0L) return@withContext null
            val frames = when (StickerConversionEngine.detect(file)) {
                StickerConversionEngine.SourceType.GIF -> GifDecoder.decode(context, file, SIZE, MAX_DURATION_MS)
                StickerConversionEngine.SourceType.ANIMATED_WEBP -> AnimatedWebpDecoder.decode(file, SIZE, MAX_DURATION_MS)
                StickerConversionEngine.SourceType.VIDEO ->
                    VideoClipDecoder.decode(file, clip ?: VideoClip(0, StickerConversionEngine.DEFAULT_CLIP_MS), VIDEO_FPS, SIZE, MAX_DURATION_MS)
                else -> emptyList()
            }
            if (frames.size < 2) null else FrameSet(thin(frames))
        } catch (_: Exception) {
            null
        } finally {
            file.delete()
        }
    }

    /** Keeps every n-th frame so there are at most [MAX_FRAMES]; the kept ones show for as long as all did. */
    internal fun thin(frames: List<FrameData>, max: Int = MAX_FRAMES): List<FrameData> {
        if (frames.size <= max) return frames
        val step = (frames.size + max - 1) / max
        return frames.chunked(step).map { group -> FrameData(group.first().bitmap, group.sumOf { it.durationMs }) }
    }
}
