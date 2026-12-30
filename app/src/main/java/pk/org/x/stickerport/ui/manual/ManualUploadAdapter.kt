package pk.org.x.stickerport.ui.manual

import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import pk.org.x.stickerport.R
import pk.org.x.stickerport.databinding.ItemManualUploadBinding
import pk.org.x.stickerport.ui.common.clearImage

data class ManualUploadRow(
    val item: ManualUploadItem,
    val isProcessingGlobal: Boolean
)

class ManualUploadAdapter(
    private val onRemoveClick: (Uri) -> Unit,
    /** Tapping a video opens the trim dialog, tapping a still picture the sticker editor. */
    private val onItemClick: (ManualUploadItem) -> Unit
) : ListAdapter<ManualUploadRow, ManualUploadAdapter.UploadViewHolder>(DiffCallback) {

    fun submitList(newList: List<ManualUploadItem>, processing: Boolean) {
        submitList(newList.map { ManualUploadRow(it, processing) })
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): UploadViewHolder {
        val binding = ItemManualUploadBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return UploadViewHolder(binding, onRemoveClick, onItemClick)
    }

    override fun onBindViewHolder(holder: UploadViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onViewRecycled(holder: UploadViewHolder) {
        super.onViewRecycled(holder)
        holder.clearImage()
    }

    class UploadViewHolder(
        private val binding: ItemManualUploadBinding,
        private val onRemove: (Uri) -> Unit,
        private val onItem: (ManualUploadItem) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(row: ManualUploadRow) {
            val item = row.item
            Glide.with(binding.root).load(item.uri).dontAnimate().into(binding.imgUploadSticker)
            binding.imgUploadSticker.contentDescription =
                binding.root.context.getString(R.string.cd_sticker_number, bindingAdapterPosition + 1)

            val status = item.status
            binding.layoutProcessing.isVisible = status == UploadStatus.PROCESSING
            binding.imgSuccess.isVisible = status == UploadStatus.READY
            binding.layoutFailed.isVisible = status == UploadStatus.FAILED
            binding.btnRemove.isVisible = !row.isProcessingGlobal && (status == UploadStatus.IDLE || status == UploadStatus.FAILED)

            binding.btnRemove.setOnClickListener {
                onRemove(item.uri)
            }

            val clip = item.clip
            binding.txtClip.isVisible = item.isVideo && clip != null
            if (clip != null) {
                binding.txtClip.text = binding.root.context.getString(
                    R.string.clip_label, formatClipTime(clip.startMs), formatClipTime(clip.startMs + clip.durationMs)
                )
            }
            val canOpen = (item.isVideo || item.isStill || item.isMoving) && !row.isProcessingGlobal && status != UploadStatus.PROCESSING
            binding.imgEditBadge.isVisible = (item.isStill || item.isMoving) && canOpen
            if (item.isStill || item.isMoving) {
                binding.imgUploadSticker.contentDescription =
                    binding.root.context.getString(R.string.cd_sticker_tap_to_edit, bindingAdapterPosition + 1)
            }
            binding.cardUploadSticker.isClickable = canOpen
            binding.cardUploadSticker.setOnClickListener(if (canOpen) ({ onItem(item) }) else null)
        }

        fun clearImage() {
            binding.imgUploadSticker.clearImage()
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<ManualUploadRow>() {
        override fun areItemsTheSame(oldItem: ManualUploadRow, newItem: ManualUploadRow): Boolean =
            oldItem.item.uri == newItem.item.uri

        override fun areContentsTheSame(oldItem: ManualUploadRow, newItem: ManualUploadRow): Boolean =
            oldItem == newItem
    }
}
