package pk.org.x.stickerport.engine

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.bumptech.glide.gifdecoder.GifHeaderParser
import pk.org.x.stickerport.engine.decoder.AnimatedWebpDecoder
import pk.org.x.stickerport.engine.decoder.FrameExtractor
import pk.org.x.stickerport.engine.decoder.GifDecoder
import pk.org.x.stickerport.engine.decoder.TgsDecoder
import pk.org.x.stickerport.engine.decoder.VideoClip
import pk.org.x.stickerport.engine.decoder.VideoClipDecoder
import pk.org.x.stickerport.engine.decoder.WebmDecoder
import pk.org.x.stickerport.engine.encoder.AnimatedWebpEncoder
import pk.org.x.stickerport.engine.frame.FrameData
import pk.org.x.stickerport.engine.frame.FrameNormalizer
import pk.org.x.stickerport.engine.frame.FrameTimingAdjuster
import pk.org.x.stickerport.engine.frame.StillImageDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

/**
 * Converts any supported sticker source into a WhatsApp-compliant WebP.
 *
 * Sources are detected by content, not file name:
 * TGS (gzip Lottie), WebM (VP8/VP9, with alpha), GIF, animated WebP, or a still image.
 * Animated output goes through a quality-first ladder ([ConversionConfig.animatedLadder]):
 * the first rung that fits 500 KB wins, so simple stickers stay smooth and sharp.
 */
class StickerConversionEngine(
    private val context: Context,
    /** The quality setting, read for every sticker so a change applies to the next one. */
    private val quality: () -> StickerQuality = { StickerQuality.BEST }
) {

    /** VIDEO: phone videos (MP4, MOV, 3GP). */
    enum class SourceType { TGS, WEBM, GIF, ANIMATED_WEBP, VIDEO, STILL }

    private val config: ConversionConfig get() = ConversionConfig.forQuality(quality())
    private val staticConverter = StaticStickerConverter()
    private val encoder = AnimatedWebpEncoder()

    private val staticSemaphore = Semaphore(4)
    private val animatedSemaphore = Semaphore(animatedPermits())
    // Uploaded GIFs and WebPs can hold 200+ frames; Telegram's own stickers stop at 3 s (60 frames).
    private val longSourceSemaphore = Semaphore(2)

    /** Animated work holds ~1 MB per frame, so parallelism follows RAM as well as cores. */
    private fun animatedPermits(): Int {
        val cores = Runtime.getRuntime().availableProcessors()
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memory)
        return when {
            cores >= 8 && memory.totalMem >= SIX_GB_CLASS_BYTES -> 4
            cores >= 6 -> 2
            else -> 1
        }
    }

    /** [clip] picks the part of a video to use; videos without one start at the beginning. */
    suspend fun convertSticker(
        inputFile: File,
        outputFile: File,
        isAnimatedPack: Boolean,
        clip: VideoClip? = null
    ): StickerConversionResult {
        if (!inputFile.exists() || inputFile.length() == 0L) {
            return StickerConversionResult.Failed("Input file is missing or empty: ${inputFile.name}")
        }
        outputFile.parentFile?.mkdirs()
        return try {
            val type = detect(inputFile)
            when {
                // The pack decides, not the file: a GIF or animated WebP can hold a single frame.
                !isAnimatedPack -> staticSemaphore.withPermit { staticConverter.convert(inputFile, outputFile, config) }
                type == SourceType.STILL -> animatedSemaphore.withPermit { stillAsAnimated(inputFile, outputFile) }
                type == SourceType.GIF || type == SourceType.ANIMATED_WEBP -> longSourceSemaphore.withPermit {
                    animatedSemaphore.withPermit { animated(inputFile, outputFile, type) }
                }
                else -> animatedSemaphore.withPermit { animated(inputFile, outputFile, type, clip) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Out of memory converting ${inputFile.name}", e)
            StickerConversionResult.Failed("Not enough memory to convert ${inputFile.name}", e)
        } catch (e: Exception) {
            Log.e(TAG, "Conversion failed for ${inputFile.name}", e)
            StickerConversionResult.Failed(e.message ?: "Conversion failed", e)
        }
    }

    /** True when [file] has more than one frame, i.e. it must go into an animated pack. */
    suspend fun isAnimatedSource(file: File): Boolean = when (detect(file)) {
        SourceType.TGS, SourceType.WEBM, SourceType.VIDEO -> true
        SourceType.GIF -> withContext(Dispatchers.IO) {
            runCatching { GifHeaderParser().setData(file.readBytes()).parseHeader().numFrames > 1 }.getOrDefault(false)
        }
        SourceType.ANIMATED_WEBP -> withContext(Dispatchers.IO) { AnimatedWebpDecoder.frameCount(file) > 1 }
        SourceType.STILL -> false
    }

    private suspend fun stillAsAnimated(inputFile: File, outputFile: File): StickerConversionResult = withContext(Dispatchers.IO) {
        val decoded = StillImageDecoder.decode(inputFile, maxOf(config.targetWidth, config.targetHeight))
            ?: return@withContext StickerConversionResult.Failed("Could not decode image.")
        val frame = FrameNormalizer.normalizeToSubCanvas(decoded, config.targetWidth, config.targetHeight)
        try {
            encodeLadder(holdStill(frame), outputFile, sourceFps = config.targetFps)
        } finally {
            frame.recycle()
        }
    }

    /** WhatsApp rejects single-frame animated stickers, so hold the image over two frames. */
    private fun holdStill(bitmap: Bitmap) = List(2) { FrameData(bitmap, 500) }

    private suspend fun animated(
        inputFile: File,
        outputFile: File,
        type: SourceType,
        clip: VideoClip? = null
    ): StickerConversionResult = withContext(Dispatchers.IO) {
        var frames: List<FrameData> = emptyList()
        try {
            frames = decodeFrames(inputFile, type, clip)
            if (frames.isEmpty()) return@withContext StickerConversionResult.Failed("No frames could be decoded.")
            if (frames.size == 1) frames = holdStill(frames[0].bitmap)
            encodeLadder(frames, outputFile, sourceFps = config.targetFps)
        } finally {
            frames.map { it.bitmap }.distinct().forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    private suspend fun decodeFrames(file: File, type: SourceType, clip: VideoClip? = null): List<FrameData> = when (type) {
        SourceType.TGS -> {
            val composition = TgsDecoder.decode(file) ?: return emptyList()
            FrameExtractor.extractFromLottie(composition, config.targetWidth, config.targetHeight, config.targetFps, config.maxDurationMs)
        }
        SourceType.WEBM -> normalize(WebmDecoder.decode(file, config.targetFps, config.maxDurationMs))
        SourceType.GIF -> resample(GifDecoder.decode(context, file, config.targetWidth, config.maxDurationMs))
        SourceType.ANIMATED_WEBP -> resample(AnimatedWebpDecoder.decode(file, config.targetWidth, config.maxDurationMs))
        SourceType.VIDEO -> normalize(
            VideoClipDecoder.decode(
                file, clip ?: VideoClip(0, DEFAULT_CLIP_MS), config.targetFps, config.targetWidth, config.maxDurationMs
            )
        )
        SourceType.STILL -> emptyList()
    }

    /** Re-times variable-delay frames onto the target fps clock; dropped bitmaps are recycled. */
    private fun resample(frames: List<FrameData>): List<FrameData> {
        if (frames.size < 2) return frames
        val starts = frames.runningFold(0L) { acc, f -> acc + f.durationMs * 1000L }.dropLast(1)
        val totalUs = frames.sumOf { it.durationMs.toLong() } * 1000L
        val timeline = FrameTimingAdjuster.selectPresentationTimes(starts, config.targetFps, totalUs)
        val byStart = starts.zip(frames).toMap()
        val kept = timeline.mapNotNull { (pts, ms) -> byStart[pts]?.let { FrameData(it.bitmap, ms) } }
        val keptBitmaps = kept.map { it.bitmap }.toSet()
        frames.forEach { if (it.bitmap !in keptBitmaps) it.bitmap.recycle() }
        return kept
    }

    private fun normalize(frames: List<FrameData>): List<FrameData> = frames.map {
        FrameData(FrameNormalizer.normalizeToSubCanvas(it.bitmap, config.targetWidth, config.targetHeight), it.durationMs)
    }

    private suspend fun encodeLadder(frames: List<FrameData>, outputFile: File, sourceFps: Int): StickerConversionResult {
        val bytes = encodeBestFit(frames, sourceFps)
            ?: return StickerConversionResult.Failed("Animation can't be encoded under WhatsApp's 500 KB limit.")
        outputFile.writeBytes(bytes)
        return WhatsAppStickerValidator.validateOutput(outputFile, isAnimated = true, config = config)
    }

    /**
     * Best rung that fits, without paying for the ones that clearly won't. Each rung re-encodes every
     * frame, so the cheap last rung goes first: its size predicts where to start, and it is the fallback.
     * Every real size then narrows the range between the best rung that fits and the last one that didn't.
     */
    private suspend fun encodeBestFit(frames: List<FrameData>, sourceFps: Int): ByteArray? {
        val ladder = config.animatedLadder
        val smallest = encodeRung(frames, sourceFps, ladder.last())
        if (smallest != null && smallest.size > config.maxAnimatedSizeBytes) {
            return encodeRung(frames, sourceFps, ladder.last(), method = 4, minimizeSize = true)
                ?.takeIf { it.size <= config.maxAnimatedSizeBytes }
        }
        var best = smallest
        var fits = ladder.lastIndex
        var tooBig = -1
        var index = if (smallest == null) 0 else config.nextRung(ladder.lastIndex, smallest.size, from = 0)
        while (index in tooBig + 1 until fits) {
            val bytes = encodeRung(frames, sourceFps, ladder[index])
            if (bytes != null && bytes.size <= config.maxAnimatedSizeBytes) {
                best = bytes
                fits = index
            } else {
                tooBig = index
            }
            index = if (bytes == null) index + 1 else config.nextRung(index, bytes.size, from = tooBig + 1)
        }
        return best
    }

    /** Null when the rung would leave a single frame (WhatsApp rejects those) or libwebp fails. */
    private suspend fun encodeRung(
        frames: List<FrameData>,
        sourceFps: Int,
        rung: Rung,
        method: Int = 2,
        minimizeSize: Boolean = false
    ): ByteArray? {
        currentCoroutineContext().ensureActive()
        val step = FrameTimingAdjuster.decimateFps(frames, sourceFps, rung.fps)
        if (step.size < 2) return null
        val bitmaps = step.map { it.bitmap }.toTypedArray()
        val durations = step.map { it.durationMs }.toIntArray()
        return encoder.encode(bitmaps, durations, rung.quality, method, minimizeSize)
            ?.also { Log.i(TAG, "${step.size} frames, ${rung.fps} fps, q${rung.quality}: ${it.size / 1024} KB") }
    }

    companion object {
        private const val TAG = "StickerPort:Engine"
        private const val SIX_GB_CLASS_BYTES = 5_000_000_000L // the kernel keeps part of the advertised 6 GB

        /** How many leading bytes [detect] needs. */
        const val HEAD_BYTES = 21

        /** A video without a chosen clip gives its first seconds: short clips fit WhatsApp's 500 KB best. */
        const val DEFAULT_CLIP_MS = 3_000L

        fun detect(file: File): SourceType {
            val head = ByteArray(HEAD_BYTES)
            val read = FileInputStream(file).use { it.read(head) }
            return detect(head, read)
        }

        /** The kind of file from its first bytes, as read into [head]. */
        fun detect(head: ByteArray, read: Int): SourceType {
            return when {
                read >= 2 && head.startsWith(0x1F, 0x8B) -> SourceType.TGS
                read >= 4 && head.startsWith(0x1A, 0x45, 0xDF, 0xA3) -> SourceType.WEBM
                read >= 4 && head.ascii(0, 4) == "GIF8" -> SourceType.GIF
                read >= 8 && head.ascii(4, 4) == "ftyp" -> SourceType.VIDEO // MP4, MOV, 3GP
                read >= 21 && isAnimatedWebp(head) -> SourceType.ANIMATED_WEBP
                else -> SourceType.STILL
            }
        }

        /** Extended WebP header (VP8X) with the animation flag set. */
        private fun isAnimatedWebp(head: ByteArray) =
            head.ascii(0, 4) == "RIFF" && head.ascii(8, 4) == "WEBP" && head.ascii(12, 4) == "VP8X" &&
                (head[20].toInt() and 0x02) != 0

        private fun ByteArray.startsWith(vararg bytes: Int) = bytes.indices.all { (this[it].toInt() and 0xFF) == bytes[it] }

        private fun ByteArray.ascii(from: Int, length: Int) = String(this, from, length, Charsets.US_ASCII)
    }
}
