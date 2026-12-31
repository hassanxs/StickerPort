package pk.org.x.stickerport.ui.editor

import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.core.content.getSystemService
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.urdu.RomanUrdu
import pk.org.x.stickerport.databinding.FragmentStickerEditorBinding

/**
 * Urdu typing in the Text tab: the "اردو" chip swaps the phone's keyboard for the editor's Urdu keys,
 * and words typed in Roman Urdu get a chip that turns them into Urdu script.
 */
class UrduTyping(private val binding: FragmentStickerEditorBinding) {

    private val panel = binding.panelText
    private val fields: List<EditText> = listOf(panel.etText, panel.etTopText)
    private val keys = binding.urduKeys

    /** The field the converter chip is for: the one last typed in or focused. */
    private var current: EditText = panel.etText

    init {
        keys.target = panel.etText
        keys.onClose = { setOpen(false) }
        // only a tap changes anything: setOpen updates the chip itself, after the keys
        panel.chipUrduKeys.setOnCheckedChangeListener { _, checked -> if (checked != isOpen) setOpen(checked) }
        fields.forEach { field ->
            field.setOnFocusChangeListener { _, focused ->
                if (focused) {
                    current = field
                    keys.target = field
                    updateConverter()
                }
            }
            field.doAfterTextChanged { if (field == current) updateConverter() }
        }
        panel.chipRomanUrdu.setOnClickListener {
            val field = current
            val urdu = RomanUrdu.convert(field.text?.toString().orEmpty())
            field.setText(urdu)
            field.setSelection(field.length())
        }
    }

    val isOpen: Boolean get() = keys.isVisible

    /** Closes the Urdu keys; true when they were open, so Back does nothing else. */
    fun close(): Boolean {
        if (!isOpen) return false
        setOpen(false, showKeyboard = false)
        return true
    }

    /** Leaving the Text tab closes the keys. */
    fun onTool(tool: EditorTool) {
        if (tool != EditorTool.TEXT) close()
    }

    /** [showKeyboard]: closing with the chip brings the phone's keyboard back; closing with Back does not. */
    private fun setOpen(open: Boolean, showKeyboard: Boolean = true) {
        val imm = binding.root.context.getSystemService<InputMethodManager>()
        fields.forEach { it.showSoftInputOnFocus = !open }
        keys.isVisible = open
        panel.chipUrduKeys.isChecked = open
        binding.tabs.isVisible = !open
        val field = if (current.isShown) current else panel.etText
        if (open) {
            keys.showLetters()
            imm?.hideSoftInputFromWindow(field.windowToken, 0)
            field.requestFocus()
            keys.target = field
        } else if (showKeyboard && field.hasFocus()) {
            imm?.showSoftInput(field, 0)
        }
    }

    private fun updateConverter() {
        val text = current.text?.toString().orEmpty()
        val show = RomanUrdu.looksRomanUrdu(text)
        panel.chipRomanUrdu.isVisible = show
        if (show) {
            val urdu = RomanUrdu.convert(text)
            val context = binding.root.context
            panel.chipRomanUrdu.text = context.getString(R.string.roman_urdu_chip, urdu)
            panel.chipRomanUrdu.contentDescription = context.getString(R.string.cd_roman_urdu, urdu)
        }
    }
}
