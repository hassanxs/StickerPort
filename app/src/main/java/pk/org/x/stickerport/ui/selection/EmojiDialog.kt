package pk.org.x.stickerport.ui.selection

import android.app.Dialog
import android.text.InputType
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.emoji.EmojiSuggester
import pk.org.x.stickerport.data.local.entity.StickerEntity
import pk.org.x.stickerport.utils.EmojiText
import java.io.File

/**
 * The emojis of one sticker: a field for up to three, and below it emojis suggested from the
 * picture, which a tap adds.
 */
class EmojiDialog(private val fragment: Fragment, private val suggester: EmojiSuggester) {

    private var dialog: Dialog? = null

    fun show(sticker: StickerEntity, onSave: (String) -> Unit) {
        val context = fragment.requireContext()
        val current = EmojiText.fromStored(sticker.emojis)
        val input = TextInputEditText(context).apply {
            setText(current)
            setSelection(current.length)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        val field = TextInputLayout(context).apply {
            hint = context.getString(R.string.emojis_hint)
            addView(input)
        }
        val label = TextView(context).apply {
            setText(R.string.emojis_suggested)
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
            isVisible = false
        }
        val chips = ChipGroup(context)
        val pad = context.resources.getDimensionPixelSize(R.dimen.dialog_field_padding)
        val form = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(field)
            addView(label)
            addView(chips)
        }
        dialog?.dismiss()
        dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.emojis_title)
            .setMessage(R.string.emojis_message)
            .setView(form)
            .setPositiveButton(R.string.action_save) { _, _ -> onSave(input.text?.toString().orEmpty()) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
        input.requestFocus()
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val suggested = suggester.forPicture(File(sticker.imageFile))
            if (suggested.isEmpty()) return@launch
            label.isVisible = true
            suggested.forEach { emoji -> chips.addView(chip(emoji) { add(input, emoji) }) }
        }
    }

    private fun chip(emoji: String, onTap: () -> Unit) = Chip(fragment.requireContext()).apply {
        text = emoji
        textSize = EMOJI_SP
        setOnClickListener { onTap() }
    }

    /** Adds [emoji] unless it is there already; with three already, it replaces the last. */
    private fun add(input: TextInputEditText, emoji: String) {
        val now = EmojiText.parse(input.text?.toString().orEmpty())
        if (emoji in now) return
        val next = (if (now.size >= EmojiText.MAX_EMOJIS) now.take(EmojiText.MAX_EMOJIS - 1) else now) + emoji
        input.setText(next.joinToString(""))
        input.setSelection(input.length())
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }

    private companion object {
        const val EMOJI_SP = 20f
    }
}
