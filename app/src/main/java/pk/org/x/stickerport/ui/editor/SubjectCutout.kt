package pk.org.x.stickerport.ui.editor

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.common.api.OptionalModuleApi
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Cuts the main subject out of a picture with Google's ML Kit. It runs on the phone; Google Play
 * services provides the model and downloads it the first time, so phones without it get null.
 */
object SubjectCutout {
    private const val DOWNLOAD_TIMEOUT_MS = 120_000L

    /**
     * [picture] with its background made see-through, or null when it cannot be done here.
     * [onDownloading] is called when the model has to be fetched first.
     */
    suspend fun cut(context: Context, picture: Bitmap, onDownloading: () -> Unit): Bitmap? {
        val segmenter = SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundBitmap().build())
        return try {
            if (ensureModel(context, segmenter, onDownloading)) process(segmenter, picture) else null
        } finally {
            segmenter.close()
        }
    }

    /** True once the model is on the phone, downloading it through Play services if needed. */
    private suspend fun ensureModel(context: Context, api: OptionalModuleApi, onDownloading: () -> Unit): Boolean {
        val client = ModuleInstall.getClient(context)
        val available = await(client.areModulesAvailable(api))?.areModulesAvailable() ?: return false
        if (available) return true
        onDownloading()
        return withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                lateinit var listener: InstallStatusListener
                fun finish(ok: Boolean) {
                    client.unregisterListener(listener)
                    if (continuation.isActive) continuation.resume(ok)
                }
                listener = InstallStatusListener { update: ModuleInstallStatusUpdate ->
                    when (update.installState) {
                        InstallState.STATE_COMPLETED -> finish(true)
                        InstallState.STATE_FAILED, InstallState.STATE_CANCELED -> finish(false)
                        else -> Unit
                    }
                }
                continuation.invokeOnCancellation { client.unregisterListener(listener) }
                client.installModules(ModuleInstallRequest.newBuilder().addApi(api).setListener(listener).build())
                    .addOnSuccessListener { if (it.areModulesAlreadyInstalled()) finish(true) }
                    .addOnFailureListener { finish(false) }
            }
        } ?: false
    }

    private suspend fun process(segmenter: SubjectSegmenter, picture: Bitmap): Bitmap? =
        try {
            await(segmenter.process(InputImage.fromBitmap(picture, 0)))?.foregroundBitmap
        } catch (_: RuntimeException) {
            null
        }

    /** The task's result, or null when it fails. */
    private suspend fun <T> await(task: Task<T>): T? = suspendCancellableCoroutine { continuation ->
        task.addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
            .addOnFailureListener { if (continuation.isActive) continuation.resume(null) }
            .addOnCanceledListener { if (continuation.isActive) continuation.resume(null) }
    }
}
