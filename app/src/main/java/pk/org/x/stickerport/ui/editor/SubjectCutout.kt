package pk.org.x.stickerport.ui.editor

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Cuts the main subject out of a picture with Google's ML Kit. It runs on the phone; Google Play
 * services provides the model, so phones without it get null.
 */
object SubjectCutout {

    /** [picture] with its background made see-through, or null when it cannot be done here. */
    suspend fun cut(picture: Bitmap): Bitmap? = suspendCancellableCoroutine { continuation ->
        val segmenter = SubjectSegmentation.getClient(
            SubjectSegmenterOptions.Builder().enableForegroundBitmap().build()
        )
        continuation.invokeOnCancellation { segmenter.close() }
        try {
            segmenter.process(InputImage.fromBitmap(picture, 0))
                .addOnSuccessListener { result ->
                    segmenter.close()
                    if (continuation.isActive) continuation.resume(result.foregroundBitmap)
                }
                .addOnFailureListener {
                    segmenter.close()
                    if (continuation.isActive) continuation.resume(null)
                }
        } catch (_: RuntimeException) {
            segmenter.close()
            if (continuation.isActive) continuation.resume(null)
        }
    }
}
