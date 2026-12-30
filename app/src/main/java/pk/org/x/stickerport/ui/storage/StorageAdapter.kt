package pk.org.x.stickerport.ui.storage

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import pk.org.x.stickerport.R
import pk.org.x.stickerport.databinding.ItemStoragePackBinding
import pk.org.x.stickerport.ui.common.formatFileSize
import pk.org.x.stickerport.ui.common.clearImage
import pk.org.x.stickerport.ui.common.loadStickerFile

class StorageAdapter(
    private val onPackClick: (PackStorageInfo) -> Unit,
    private val onDeleteClick: (PackStorageInfo) -> Unit
) : ListAdapter<PackStorageInfo, StorageAdapter.StorageViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StorageViewHolder {
        val binding = ItemStoragePackBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return StorageViewHolder(binding)
    }

    override fun onBindViewHolder(holder: StorageViewHolder, position: Int) {
        val info = getItem(position)
        holder.bind(info)
        holder.itemView.setOnClickListener { onPackClick(info) }
        holder.binding.btnDeletePack.setOnClickListener { onDeleteClick(info) }
    }

    override fun onViewRecycled(holder: StorageViewHolder) {
        super.onViewRecycled(holder)
        holder.binding.imgTrayPreview.clearImage()
    }

    class StorageViewHolder(val binding: ItemStoragePackBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(info: PackStorageInfo) {
            val pack = info.pack
            val context = binding.root.context
            if (pack.trayImageFile.isNotEmpty()) {
                binding.imgTrayPreview.loadStickerFile(pack.trayImageFile)
            } else {
                binding.imgTrayPreview.setImageResource(R.drawable.ic_empty_packs)
            }
            binding.txtPackName.text = pack.name
            binding.txtPackDetails.text = context.resources.getQuantityString(
                R.plurals.pack_details, info.totalStickers, info.totalStickers, formatFileSize(info.sizeBytes)
            )
            binding.txtPackType.setText(if (pack.animatedStickerPack) R.string.pack_type_animated else R.string.pack_type_static)
            when {
                info.exportedBatches > 0 && info.totalBatches > 1 -> {
                    binding.badgeExportStatus.visibility = View.VISIBLE
                    binding.txtExportStatus.text =
                        context.getString(R.string.storage_batches_added, info.exportedBatches, info.totalBatches)
                }
                info.exportedBatches > 0 -> {
                    binding.badgeExportStatus.visibility = View.VISIBLE
                    binding.txtExportStatus.setText(R.string.export_batch_added)
                }
                else -> binding.badgeExportStatus.visibility = View.GONE
            }
            binding.btnDeletePack.contentDescription = context.getString(R.string.cd_delete_named_pack, pack.name)
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<PackStorageInfo>() {
        override fun areItemsTheSame(oldItem: PackStorageInfo, newItem: PackStorageInfo) =
            oldItem.pack.identifier == newItem.pack.identifier

        override fun areContentsTheSame(oldItem: PackStorageInfo, newItem: PackStorageInfo) = oldItem == newItem
    }
}
