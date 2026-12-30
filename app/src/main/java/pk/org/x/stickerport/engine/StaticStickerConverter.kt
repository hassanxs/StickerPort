package pk.org.x.stickerport.engine

import android.graphics.Bitmap
import pk.org.x.stickerport.engine.frame.FrameNormalizer
import pk.org.x.stickerport.engine.frame.StillImageDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** Still image to a 512x512 WebP under 100 KB, as sharp as the size limit allows. */
class StaticStickerConverter {

    suspend fun convert(inputFile: File, outputFile: File, config: ConversionConfig): StickerConversionResult =
        withContext(Dispatchers.IO) {
            val decoded = StillImageDecoder.decode(inputFile, maxOf(config.targetWidth, config.targetHeight))
                ?: return@withContext StickerConversionResult.Failed("Could not decode image.")
            val canvas = FrameNormalizer.normalizeToSubCanvas(decoded, config.targetWidth, config.targetHeight)
            try {
                val bytes = compress(canvas, config.maxStaticSizeBytes, config.maxStillQuality)
                    ?: return@withContext StickerConversionResult.Failed("Image can't be compressed under ${config.maxStaticSizeBytes / 1024} KB.")
                outputFile.parentFile?.mkdirs()
                outputFile.writeBytes(bytes)
                WhatsAppStickerValidator.validateOutput(outputFile, isAnimated = false, config = config)
            } finally {
                canvas.recycle()
            }
        }

    /** Lossless if it fits (flat sticker art often does), else the highest lossy quality up to [maxQuality] that fits. */
    private fun compress(bitmap: Bitmap, maxBytes: Long, maxQuality: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 75, out)
        if (out.size() <= maxBytes) return out.toByteArray()
        var best: ByteArray? = null
        var low = 10
        var high = maxQuality
        var quality = high // most Telegram stickers fit at the top quality, which saves the whole search
        while (low <= high) {
            out.reset()
            bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, out)
            if (out.size() <= maxBytes) {
                best = out.toByteArray()
                low = quality + 1
            } else {
                high = quality - 1
            }
            quality = (low + high) / 2
        }
        return best
    }
}
