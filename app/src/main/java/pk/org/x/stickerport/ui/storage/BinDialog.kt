package pk.org.x.stickerport.ui.storage

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.local.entity.StickerPackEntity
import pk.org.x.stickerport.data.repository.PackBin

/** The bin: each deleted pack with Restore and Delete for good, and a way to empty it. */
class BinDialog(
    private val context: Context,
    private val onRestore: (StickerPackEntity) -> Unit,
    private val onDeleteForever: (StickerPackEntity) -> Unit,
    private val onEmpty: () -> Unit
) {
    private var dialog: AlertDialog? = null

    fun show(packs: List<StickerPackEntity>) {
        dismiss()
        val density = context.resources.displayMetrics.density
        val pad = (PAD_DP * density).toInt()
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            packs.forEach { addView(row(it)) }
        }
        dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.bin_title)
            .setMessage(context.resources.getQuantityString(R.plurals.bin_message, PackBin.KEEP_DAYS, PackBin.KEEP_DAYS))
            .setView(ScrollView(context).apply { addView(list) })
            .setPositiveButton(R.string.action_close, null)
            .setNegativeButton(R.string.bin_empty) { _, _ -> onEmpty() }
            .show()
    }

    private fun row(pack: StickerPackEntity) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(context).apply {
                text = pack.name
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge)
            })
            val days = PackBin.daysLeft(pack.deletedAt ?: System.currentTimeMillis())
            addView(TextView(context).apply {
                text = context.resources.getQuantityString(R.plurals.bin_days_left, days, days)
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            })
        }
        addView(texts)
        addView(button(R.string.bin_restore) { onRestore(pack); dismiss() })
        addView(button(R.string.bin_delete_forever) { onDeleteForever(pack); dismiss() })
    }

    private fun button(label: Int, onClick: () -> Unit) =
        MaterialButton(context, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            setText(label)
            setOnClickListener { onClick() }
        }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }

    private companion object {
        const val PAD_DP = 24f
    }
}
