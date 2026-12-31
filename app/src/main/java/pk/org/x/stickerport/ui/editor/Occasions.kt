package pk.org.x.stickerport.ui.editor

import android.graphics.Bitmap
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.annotation.StringRes
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pk.org.x.stickerport.R
import pk.org.x.stickerport.databinding.DialogNameBinding
import pk.org.x.stickerport.databinding.SheetOccasionsBinding

/** A ready-made text sticker for a day people send stickers on; the user can add a name under it. */
data class Occasion(
    @StringRes val label: Int,
    val words: String,
    val font: StickerFont,
    val color: Int,
    val frame: StickerFrame,
    val motion: TextMotion = TextMotion.NONE,
    val frameColor: Int = StickerColors.PAKISTAN_GREEN
) {
    /** The sticker's look, with [name] on a line of its own under the words. */
    fun look(name: String = ""): StickerLook = StickerLook(
        outline = frame.shape == FrameShape.NONE,
        outlineColor = Color.WHITE,
        caption = if (name.isBlank()) words else "$words\n${name.trim()}",
        font = font,
        textColor = color,
        motion = motion,
        frame = frame,
        frameColor = frameColor
    )

    companion object {
        private const val WHITE = Color.WHITE
        private val GOLD = StickerColors.GOLD
        private val GREEN = StickerColors.PAKISTAN_GREEN
        private val PINK = StickerColors.PINK
        private val TEAL = StickerColors.all[9]
        private val ORANGE = StickerColors.all[4]

        val all = listOf(
            Occasion(R.string.occasion_eid, "عید مبارک", StickerFont.NASTALIQ, GOLD, StickerFrame.MOON, TextMotion.POP),
            Occasion(R.string.occasion_eid, "Eid Mubarak", StickerFont.RETRO, GOLD, StickerFrame.MOON, TextMotion.SWING),
            Occasion(R.string.occasion_eid_adha, "عید الاضحیٰ مبارک", StickerFont.NASTALIQ, WHITE, StickerFrame.CARD, TextMotion.POP),
            Occasion(R.string.occasion_chaand_raat, "چاند رات مبارک", StickerFont.NASTALIQ, GOLD, StickerFrame.STARS, TextMotion.NEON),
            Occasion(R.string.occasion_jumma, "جمعہ مبارک", StickerFont.NASTALIQ, StickerColors.all[10], StickerFrame.MOSQUE),
            Occasion(R.string.occasion_jumma, "Jumma Mubarak", StickerFont.BRUSH, TEAL, StickerFrame.MOSQUE, TextMotion.WAVE),
            Occasion(R.string.occasion_ramadan, "رمضان کریم", StickerFont.RUQAA, GOLD, StickerFrame.MOON, TextMotion.NEON),
            Occasion(R.string.occasion_ramadan, "Ramadan Kareem", StickerFont.RETRO, GOLD, StickerFrame.STARS, TextMotion.TYPING),
            Occasion(R.string.occasion_shaadi, "شادی مبارک", StickerFont.NASTALIQ, PINK, StickerFrame.HEARTS, TextMotion.HEARTBEAT),
            Occasion(R.string.occasion_shaadi, "Shaadi Mubarak", StickerFont.BRUSH, PINK, StickerFrame.FLOWERS, TextMotion.HEARTBEAT),
            Occasion(R.string.occasion_pakistan, "پاکستان زندہ باد", StickerFont.NASTALIQ, WHITE, StickerFrame.ROUND, TextMotion.WAVE),
            Occasion(R.string.occasion_pakistan, "Happy Pakistan Day", StickerFont.CARTOON, GREEN, StickerFrame.FLAG, TextMotion.BOUNCE),
            Occasion(R.string.occasion_azadi, "جشنِ آزادی مبارک", StickerFont.NASTALIQ, GREEN, StickerFrame.FLAG, TextMotion.FLIP),
            Occasion(R.string.occasion_birthday, "سالگرہ مبارک", StickerFont.LIVELY, ORANGE, StickerFrame.PARTY, TextMotion.BOUNCE),
            Occasion(R.string.occasion_birthday, "Happy Birthday", StickerFont.CARTOON, ORANGE, StickerFrame.PARTY, TextMotion.JELLY)
        )
    }
}

/** The occasion stickers in a sheet; picking one asks for a name, then hands both to [onPick]. */
object OccasionSheet {
    private const val COLUMNS = 3

    fun show(fragment: Fragment, onPick: (Occasion, String) -> Unit) {
        val context = fragment.requireContext()
        val dialog = BottomSheetDialog(context)
        val binding = SheetOccasionsBinding.inflate(LayoutInflater.from(context))
        val adapter = Adapter { occasion ->
            dialog.dismiss()
            askName(fragment, occasion, onPick)
        }
        binding.listOccasions.layoutManager = GridLayoutManager(context, COLUMNS)
        binding.listOccasions.adapter = adapter
        dialog.setContentView(binding.root)
        dialog.show()
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            Occasion.all.forEachIndexed { i, occasion ->
                val picture = withContext(Dispatchers.Default) { preview(occasion) }
                adapter.setPreview(i, picture)
            }
        }
    }

    private fun preview(occasion: Occasion): Bitmap {
        val look = occasion.look().copy(motion = TextMotion.NONE)
        return FramePainter.compose(StickerRenderer.renderText(look), look)
    }

    private fun askName(fragment: Fragment, occasion: Occasion, onPick: (Occasion, String) -> Unit) {
        val context = fragment.context ?: return
        val binding = DialogNameBinding.inflate(LayoutInflater.from(context))
        val field: TextInputEditText = binding.etName
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.occasion_name_title)
            .setMessage(R.string.occasion_name_message)
            .setView(binding.root)
            .setPositiveButton(R.string.occasion_name_add) { _, _ -> onPick(occasion, field.text?.toString().orEmpty()) }
            .setNegativeButton(R.string.occasion_name_skip) { _, _ -> onPick(occasion, "") }
            .show()
        field.requestFocus()
    }

    private class Adapter(private val onPick: (Occasion) -> Unit) : RecyclerView.Adapter<Adapter.Holder>() {
        private val previews = arrayOfNulls<Bitmap>(Occasion.all.size)

        class Holder(val image: ImageView) : RecyclerView.ViewHolder(image)

        fun setPreview(index: Int, picture: Bitmap) {
            previews[index] = picture
            notifyItemChanged(index)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_occasion, parent, false) as ImageView)

        override fun getItemCount() = Occasion.all.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val occasion = Occasion.all[position]
            holder.image.setImageBitmap(previews[position])
            holder.image.contentDescription = holder.image.context.getString(occasion.label)
            holder.image.setOnClickListener { onPick(occasion) }
            holder.image.visibility = View.VISIBLE
        }
    }
}
