package pk.org.x.stickerport.ui.editor

import android.content.Context
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.content.getSystemService
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipDrawable
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.urdu.RomanUrdu

/** Asks for a bubble's words and style; [onDone] gets the bubble being changed (null for a new one). */
class BubbleDialog(
    private val context: Context,
    private val onDone: (old: Decoration.Bubble?, text: String, style: BubbleStyle) -> Unit
) {
    private var dialog: AlertDialog? = null

    fun show(old: Decoration.Bubble?) {
        dismiss()
        val input = TextInputEditText(context).apply {
            setText(old?.text.orEmpty())
            setSelection(text?.length ?: 0)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            filters = arrayOf(InputFilter.LengthFilter(MAX_WORDS))
        }
        val field = TextInputLayout(context).apply {
            hint = context.getString(R.string.editor_bubble_words)
            addView(input)
        }
        var style = old?.style ?: BubbleStyle.SPEECH
        val chips = ChipGroup(context).apply {
            isSingleSelection = true
            isSelectionRequired = true
            BubbleStyle.entries.forEach { s ->
                addView(Chip(context).apply {
                    setChipDrawable(
                        ChipDrawable.createFromAttributes(context, null, 0, com.google.android.material.R.style.Widget_Material3_Chip_Filter)
                    )
                    setText(labelOf(s))
                    isCheckable = true
                    isChecked = s == style
                    setOnClickListener { style = s }
                })
            }
        }
        val pad = context.resources.getDimensionPixelSize(R.dimen.dialog_field_padding)
        val keys = UrduKeysView(context).apply {
            target = input
            isVisible = false
        }
        val form = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(field)
            addView(urduRow(input, keys))
            addView(chips)
            addView(keys)
        }
        dialog = MaterialAlertDialogBuilder(context)
            .setTitle(if (old == null) R.string.editor_add_bubble else R.string.editor_edit_words)
            .setView(form)
            .setPositiveButton(R.string.action_save) { _, _ ->
                val text = input.text?.toString().orEmpty().trim()
                if (text.isNotEmpty()) onDone(old, text, style)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
        input.requestFocus()
    }

    /** The اردو chip, which opens the Urdu keys in place of the phone's keyboard, and the Roman Urdu chip. */
    private fun urduRow(input: TextInputEditText, keys: UrduKeysView): LinearLayout {
        val convert = Chip(context).apply {
            setChipDrawable(ChipDrawable.createFromAttributes(context, null, 0, com.google.android.material.R.style.Widget_Material3_Chip_Assist))
            ellipsize = TextUtils.TruncateAt.END
            isVisible = false
            setOnClickListener {
                input.setText(RomanUrdu.convert(input.text?.toString().orEmpty()))
                input.setSelection(input.length())
            }
        }
        input.doAfterTextChanged { text ->
            val words = text?.toString().orEmpty()
            convert.isVisible = RomanUrdu.looksRomanUrdu(words)
            if (convert.isVisible) convert.text = context.getString(R.string.roman_urdu_chip, RomanUrdu.convert(words))
        }
        val toggle = Chip(context).apply {
            setChipDrawable(ChipDrawable.createFromAttributes(context, null, 0, com.google.android.material.R.style.Widget_Material3_Chip_Filter))
            setText(R.string.urdu_keys_chip)
            setChipIconResource(R.drawable.ic_keyboard)
            isChipIconVisible = true
            isCheckable = true
            setOnCheckedChangeListener { _, open -> showKeys(input, keys, open) }
        }
        keys.onClose = { toggle.isChecked = false }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(toggle, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = context.resources.getDimensionPixelSize(R.dimen.dialog_field_padding) / 2
            })
            addView(convert, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun showKeys(input: TextInputEditText, keys: UrduKeysView, open: Boolean) {
        val imm = context.getSystemService<InputMethodManager>()
        input.showSoftInputOnFocus = !open
        keys.isVisible = open
        if (open) {
            keys.showLetters()
            imm?.hideSoftInputFromWindow(input.windowToken, 0)
            input.requestFocus()
        } else {
            imm?.showSoftInput(input, 0)
        }
    }

    private fun labelOf(style: BubbleStyle) = when (style) {
        BubbleStyle.SPEECH -> R.string.bubble_speech
        BubbleStyle.THOUGHT -> R.string.bubble_thought
        BubbleStyle.SHOUT -> R.string.bubble_shout
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }

    private companion object {
        const val MAX_WORDS = 60
    }
}
