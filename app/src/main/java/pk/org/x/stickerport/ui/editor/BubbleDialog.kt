package pk.org.x.stickerport.ui.editor

import android.content.Context
import android.text.InputFilter
import android.text.InputType
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipDrawable
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import pk.org.x.stickerport.R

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
        val form = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(field)
            addView(chips)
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
