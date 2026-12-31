package pk.org.x.stickerport.ui.editor

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipDrawable
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import pk.org.x.stickerport.R
import pk.org.x.stickerport.databinding.DialogNameBinding
import pk.org.x.stickerport.databinding.FragmentStickerEditorBinding

/**
 * The saved styles row of the Text tab: the first chip saves the sticker's look as a style, the others
 * put a saved style on the sticker. Holding a style offers to delete it.
 */
class StyleChips(private val binding: FragmentStickerEditorBinding, private val viewModel: StickerEditorViewModel) {

    private val context = binding.root.context
    private val store = SavedStyles(context)
    private val group = binding.panelText.chipsStyles

    init {
        rebuild()
    }

    private fun rebuild() {
        group.removeAllViews()
        group.addView(
            chip(context.getString(R.string.styles_save)).apply {
                setChipIconResource(R.drawable.ic_palette)
                isChipIconVisible = true
                setOnClickListener { askName() }
            }
        )
        store.all().forEach { style ->
            group.addView(
                chip(style.name).apply {
                    typeface = style.font.typeface
                    chipIcon = dot(style)
                    isChipIconVisible = true
                    contentDescription = context.getString(R.string.styles_use, style.name)
                    setOnClickListener { viewModel.updateLook { style.applyTo(it) } }
                    setOnLongClickListener {
                        askDelete(style)
                        true
                    }
                }
            )
        }
    }

    private fun chip(label: String) = Chip(context).apply {
        setChipDrawable(ChipDrawable.createFromAttributes(context, null, 0, com.google.android.material.R.style.Widget_Material3_Chip_Assist))
        text = label
    }

    /** A dot of the style's word colour, ringed in its edge colour so white and black both show. */
    private fun dot(style: SavedStyle) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(style.textColor)
        setStroke(DOT_RING_PX, StickerColors.edgeFor(style.textColor))
    }

    private fun askName() {
        if (store.isFull) {
            snack(context.getString(R.string.styles_full, SavedStyles.MAX))
            return
        }
        val dialog = DialogNameBinding.inflate(LayoutInflater.from(context))
        dialog.layoutName.hint = context.getString(R.string.styles_name_hint)
        dialog.etName.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        dialog.etName.maxLines = 1
        dialog.etName.setText(context.getString(R.string.styles_default_name, store.all().size + 1))
        dialog.etName.selectAll()
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.styles_save_title)
            .setMessage(R.string.styles_save_message)
            .setView(dialog.root)
            .setPositiveButton(R.string.styles_save_button) { _, _ ->
                val name = dialog.etName.text?.toString().orEmpty().trim().take(NAME_LENGTH)
                    .ifEmpty { context.getString(R.string.styles_default_name, store.all().size + 1) }
                store.add(SavedStyle.of(name, viewModel.state.value.look))
                rebuild()
                snack(context.getString(R.string.styles_saved, name))
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
        dialog.etName.requestFocus()
    }

    private fun askDelete(style: SavedStyle) {
        MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.styles_delete_title, style.name))
            .setPositiveButton(R.string.styles_delete) { _, _ ->
                store.remove(style.name)
                rebuild()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun snack(message: String) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).setAnchorView(binding.panel).show()
    }

    private companion object {
        const val DOT_RING_PX = 3
        const val NAME_LENGTH = 24
    }
}
