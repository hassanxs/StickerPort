package pk.org.x.stickerport.ui.manual

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import pk.org.x.stickerport.R
import pk.org.x.stickerport.databinding.DialogVideoTrimBinding
import pk.org.x.stickerport.engine.decoder.VideoClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Formats milliseconds as m:ss. */
fun formatClipTime(ms: Long): String {
    val seconds = ms / 1000
    return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
}

/**
 * Lets people pick the part of a video that becomes the sticker: a two-handle slider, at most
 * [maxMs] long, with a preview of the first frame of the part.
 */
object VideoTrimDialog {
    private const val MIN_CLIP_SECONDS = 0.5f
    private const val PREVIEW_SIZE = 360
    private const val PREVIEW_DELAY_MS = 150L

    /** [video] must be a video with a clip. */
    /** [onEdit] keeps the chosen part and opens it in the sticker editor. */
    fun show(fragment: Fragment, video: ManualUploadItem, maxMs: Long, onSave: (VideoClip) -> Unit, onEdit: (VideoClip) -> Unit) {
        val uri = video.uri
        val current = video.clip ?: return
        val videoMs = video.videoMs
        val context = fragment.requireContext()
        val binding = DialogVideoTrimBinding.inflate(fragment.layoutInflater)
        val total = (videoMs / 1000f).coerceAtLeast(MIN_CLIP_SECONDS)
        val maxSpan = (maxMs / 1000f).coerceAtMost(total)
        val slider = binding.sliderTrim
        slider.valueFrom = 0f
        slider.valueTo = roundToStep(total)
        slider.setMinSeparationValue(MIN_CLIP_SECONDS.coerceAtMost(slider.valueTo))
        val start = roundToStep((current.startMs / 1000f).coerceIn(0f, slider.valueTo))
        val end = roundToStep(((current.startMs + current.durationMs) / 1000f).coerceIn(start, slider.valueTo))
        slider.values = listOf(start, end.coerceAtLeast(start + slider.minSeparation).coerceAtMost(slider.valueTo))

        var previewJob: Job? = null
        fun refresh(movedStart: Boolean) {
            var (from, to) = slider.values.let { it[0] to it[1] }
            if (to - from > maxSpan) {
                // Keep the handle being moved where it is and pull the other one along.
                if (movedStart) to = roundToStep(from + maxSpan) else from = roundToStep(to - maxSpan)
                slider.values = listOf(from, to)
            }
            binding.txtTrimRange.text = context.getString(
                R.string.trim_range, formatClipTime((from * 1000).toLong()), formatClipTime((to * 1000).toLong()),
                String.format(Locale.US, "%.1f", to - from)
            )
            previewJob?.cancel()
            previewJob = fragment.viewLifecycleOwner.lifecycleScope.launch {
                delay(PREVIEW_DELAY_MS)
                val frame = withContext(Dispatchers.IO) { frameAt(fragment, uri, (from * 1000).toLong()) }
                if (frame != null) binding.imgTrimPreview.setImageBitmap(frame)
            }
        }
        var lastStart = slider.values[0]
        slider.addOnChangeListener { s, _, fromUser ->
            if (!fromUser) return@addOnChangeListener
            val moved = s.values[0] != lastStart
            lastStart = s.values[0]
            refresh(moved)
        }
        refresh(movedStart = true)

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.trim_title)
            .setMessage(context.getString(R.string.trim_message, (maxMs / 1000).toInt()))
            .setView(binding.root)
            .setPositiveButton(R.string.action_save) { _, _ ->
                val (from, to) = slider.values.let { it[0] to it[1] }
                onSave(VideoClip((from * 1000).toLong(), ((to - from) * 1000).toLong()))
            }
            .setNeutralButton(R.string.clip_edit) { _, _ ->
                val (from, to) = slider.values.let { it[0] to it[1] }
                val clip = VideoClip((from * 1000).toLong(), ((to - from) * 1000).toLong())
                onSave(clip)
                onEdit(clip)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .setOnDismissListener { previewJob?.cancel() }
            .show()
    }

    private fun roundToStep(seconds: Float) = Math.round(seconds * 10) / 10f

    private fun frameAt(fragment: Fragment, uri: Uri, timeMs: Long): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(fragment.requireContext().applicationContext, uri)
            retriever.getScaledFrameAtTime(timeMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, PREVIEW_SIZE, PREVIEW_SIZE)
        } catch (_: RuntimeException) {
            null
        } finally {
            retriever.release()
        }
    }
}
