package pk.org.x.stickerport.ui.editor

import android.content.Context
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

/** The days people send stickers on. */
enum class OccasionDay(@StringRes val label: Int) {
    EID(R.string.occasion_eid),
    EID_ADHA(R.string.occasion_eid_adha),
    CHAAND_RAAT(R.string.occasion_chaand_raat),
    JUMMA(R.string.occasion_jumma),
    RAMADAN(R.string.occasion_ramadan),
    SHAADI(R.string.occasion_shaadi),
    PAKISTAN(R.string.occasion_pakistan),
    AZADI(R.string.occasion_azadi),
    BIRTHDAY(R.string.occasion_birthday)
}

/** A ready-made text sticker for a day people send stickers on; names can go under it. */
data class Occasion(
    val day: OccasionDay,
    val words: String,
    val font: StickerFont,
    val color: Int,
    val frame: StickerFrame,
    val motion: TextMotion = TextMotion.NONE,
    val frameColor: Int = StickerColors.PAKISTAN_GREEN
) {
    @get:StringRes
    val label: Int get() = day.label

    /** The sticker's look; names go under the words separately (see [withName]). */
    fun look(): StickerLook = StickerLook(
        outline = frame.shape == FrameShape.NONE,
        outlineColor = Color.WHITE,
        caption = words,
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
            Occasion(OccasionDay.EID, "عید مبارک", StickerFont.NASTALIQ, GOLD, StickerFrame.MOON, TextMotion.POP),
            Occasion(OccasionDay.EID, "Eid Mubarak", StickerFont.RETRO, GOLD, StickerFrame.MOON, TextMotion.SWING),
            Occasion(OccasionDay.EID_ADHA, "عید الاضحیٰ مبارک", StickerFont.NASTALIQ, WHITE, StickerFrame.CARD, TextMotion.POP),
            Occasion(OccasionDay.CHAAND_RAAT, "چاند رات مبارک", StickerFont.NASTALIQ, GOLD, StickerFrame.STARS, TextMotion.NEON),
            Occasion(OccasionDay.JUMMA, "جمعہ مبارک", StickerFont.NASTALIQ, StickerColors.all[10], StickerFrame.MOSQUE),
            Occasion(OccasionDay.JUMMA, "Jumma Mubarak", StickerFont.BRUSH, TEAL, StickerFrame.MOSQUE, TextMotion.WAVE),
            Occasion(OccasionDay.RAMADAN, "رمضان کریم", StickerFont.RUQAA, GOLD, StickerFrame.MOON, TextMotion.NEON),
            Occasion(OccasionDay.RAMADAN, "Ramadan Kareem", StickerFont.RETRO, GOLD, StickerFrame.STARS, TextMotion.TYPING),
            Occasion(OccasionDay.SHAADI, "شادی مبارک", StickerFont.NASTALIQ, PINK, StickerFrame.HEARTS, TextMotion.HEARTBEAT),
            Occasion(OccasionDay.SHAADI, "Shaadi Mubarak", StickerFont.BRUSH, PINK, StickerFrame.FLOWERS, TextMotion.HEARTBEAT),
            Occasion(OccasionDay.PAKISTAN, "پاکستان زندہ باد", StickerFont.NASTALIQ, WHITE, StickerFrame.ROUND, TextMotion.WAVE),
            Occasion(OccasionDay.PAKISTAN, "Happy Pakistan Day", StickerFont.CARTOON, GREEN, StickerFrame.FLAG, TextMotion.BOUNCE),
            Occasion(OccasionDay.AZADI, "جشنِ آزادی مبارک", StickerFont.NASTALIQ, GREEN, StickerFrame.FLAG, TextMotion.FLIP),
            Occasion(OccasionDay.BIRTHDAY, "سالگرہ مبارک", StickerFont.LIVELY, ORANGE, StickerFrame.PARTY, TextMotion.BOUNCE),
            Occasion(OccasionDay.BIRTHDAY, "Happy Birthday", StickerFont.CARTOON, ORANGE, StickerFrame.PARTY, TextMotion.JELLY)
        )
    }
}

/**
 * The occasion stickers in a sheet, those of [first] days at the top; picking one asks for names, then
 * hands both to [onPick].
 */
object OccasionSheet {
    private const val COLUMNS = 3

    fun show(fragment: Fragment, first: List<OccasionDay> = emptyList(), onPick: (Occasion, List<String>) -> Unit) {
        val context = fragment.requireContext()
        val dialog = BottomSheetDialog(context)
        val binding = SheetOccasionsBinding.inflate(LayoutInflater.from(context))
        val shown = Occasion.all.sortedBy { occasion -> first.indexOf(occasion.day).let { if (it < 0) first.size else it } }
        val adapter = Adapter(shown) { occasion ->
            dialog.dismiss()
            askNames(fragment, occasion, onPick)
        }
        binding.listOccasions.layoutManager = GridLayoutManager(context, COLUMNS)
        binding.listOccasions.adapter = adapter
        dialog.setContentView(binding.root)
        dialog.show()
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            shown.forEachIndexed { i, occasion ->
                val picture = withContext(Dispatchers.Default) { preview(occasion) }
                adapter.setPreview(i, picture)
            }
        }
    }

    private fun preview(occasion: Occasion): Bitmap {
        val look = occasion.look().copy(motion = TextMotion.NONE)
        return FramePainter.compose(StickerRenderer.renderText(look), look)
    }

    private fun askNames(fragment: Fragment, occasion: Occasion, onPick: (Occasion, List<String>) -> Unit) {
        val context = fragment.context ?: return
        NamesDialog.show(
            context, R.string.occasion_name_title, R.string.occasion_name_message, emptyList(),
            yes = R.string.occasion_name_add, no = R.string.occasion_name_skip,
            onNo = { onPick(occasion, emptyList()) }
        ) { onPick(occasion, it) }
    }

    private class Adapter(
        private val occasions: List<Occasion>,
        private val onPick: (Occasion) -> Unit
    ) : RecyclerView.Adapter<Adapter.Holder>() {
        private val previews = arrayOfNulls<Bitmap>(occasions.size)

        class Holder(val image: ImageView) : RecyclerView.ViewHolder(image)

        fun setPreview(index: Int, picture: Bitmap) {
            previews[index] = picture
            notifyItemChanged(index)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_occasion, parent, false) as ImageView)

        override fun getItemCount() = occasions.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val occasion = occasions[position]
            holder.image.setImageBitmap(previews[position])
            holder.image.contentDescription = holder.image.context.getString(occasion.label)
            holder.image.setOnClickListener { onPick(occasion) }
            holder.image.visibility = View.VISIBLE
        }
    }
}

/** Asks for names to put under a sticker's words: one, or several to make one sticker each. */
object NamesDialog {
    @Suppress("LongParameterList") // a dialog's words and its three answers
    fun show(
        context: Context,
        @StringRes title: Int,
        @StringRes message: Int,
        current: List<String>,
        @StringRes yes: Int,
        @StringRes no: Int,
        onNo: () -> Unit = {},
        onYes: (List<String>) -> Unit
    ) {
        val binding = DialogNameBinding.inflate(LayoutInflater.from(context))
        val field: TextInputEditText = binding.etName
        field.setText(current.joinToString(", "))
        field.setSelection(field.text?.length ?: 0)
        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMessage(message)
            .setView(binding.root)
            .setPositiveButton(yes) { _, _ -> onYes(StickerNames.parse(field.text?.toString().orEmpty())) }
            .setNegativeButton(no) { _, _ -> onNo() }
            .show()
        field.requestFocus()
    }
}
