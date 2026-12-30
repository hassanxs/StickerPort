package pk.org.x.stickerport.engine.decoder

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.Log
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import pk.org.x.stickerport.engine.frame.FrameData
import java.io.File

/** A part of a video: where it starts and how long it lasts. */
data class VideoClip(val startMs: Long, val durationMs: Long)

/**
 * Takes frames from a phone video (MP4, MOV, 3GP) with Android's own frame reader, which handles every
 * codec the phone can play. Clips are short, so reading frame by frame is fast enough.
 */
object VideoClipDecoder {
    private const val TAG = "StickerPort:Video"
    private const val MS_PER_SECOND = 1000L
    private const val US_PER_MS = 1000L

    // The encoder needs ARGB_8888; the frame reader's default is a smaller format it rejects.
    private val FULL_COLOR = MediaMetadataRetriever.BitmapParams().apply { preferredConfig = Bitmap.Config.ARGB_8888 }

    /** Length of the video in milliseconds, or 0 when it cannot be read. */
    fun durationMs(file: File): Long = withRetriever(file) { r ->
        r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
    } ?: 0L

    /** One frame at [timeMs], scaled to fit [size]; null when the video cannot be read. */
    fun frameAt(file: File, timeMs: Long, size: Int): Bitmap? = withRetriever(file) { r ->
        r.getScaledFrameAtTime(timeMs * US_PER_MS, MediaMetadataRetriever.OPTION_CLOSEST, size, size, FULL_COLOR)
    }

    /**
     * Frames of [clip] at [fps], each scaled to fit [size]. The clip is cut to the video's length and
     * to [maxDurationMs].
     */
    suspend fun decode(file: File, clip: VideoClip, fps: Int, size: Int, maxDurationMs: Long): List<FrameData> {
        val retriever = MediaMetadataRetriever()
        val frames = mutableListOf<FrameData>()
        try {
            retriever.setDataSource(file.absolutePath)
            val length = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val start = clip.startMs.coerceIn(0L, (length - 1).coerceAtLeast(0L))
            val duration = clip.durationMs.coerceAtMost(maxDurationMs).coerceAtMost(length - start).coerceAtLeast(1L)
            val stepMs = MS_PER_SECOND / fps
            val count = (duration / stepMs).coerceAtLeast(1L)
            for (i in 0 until count) {
                currentCoroutineContext().ensureActive()
                val time = start + i * stepMs
                val bitmap = retriever.getScaledFrameAtTime(
                    time * US_PER_MS, MediaMetadataRetriever.OPTION_CLOSEST, size, size, FULL_COLOR
                ) ?: continue
                frames += FrameData(bitmap, stepMs.toInt())
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Cannot read video ${file.name}", e)
            frames.forEach { it.bitmap.recycle() }
            return emptyList()
        } finally {
            retriever.release()
        }
        return frames
    }

    private fun <T> withRetriever(file: File, block: (MediaMetadataRetriever) -> T?): T? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            block(retriever)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Cannot read video ${file.name}", e)
            null
        } finally {
            retriever.release()
        }
    }
}
