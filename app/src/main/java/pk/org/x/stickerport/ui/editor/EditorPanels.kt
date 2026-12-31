package pk.org.x.stickerport.ui.editor

import androidx.core.view.isVisible
import android.util.TypedValue
import android.widget.HorizontalScrollView
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipDrawable
import pk.org.x.stickerport.R
import pk.org.x.stickerport.databinding.FragmentStickerEditorBinding
import pk.org.x.stickerport.ui.common.stackForLargeText

/** Connects the editor's four tab panels to its view model, and shows the state in them. */
class EditorPanels(private val binding: FragmentStickerEditorBinding, private val viewModel: StickerEditorViewModel) {

    private val textSwatches = ColorSwatches(binding.panelText.swatchesText) { color ->
        viewModel.updateLook { it.copy(textColor = color) }
    }
    private val outlineSwatches = ColorSwatches(binding.panelOutline.swatchesOutline) { color ->
        viewModel.updateLook { it.copy(outlineColor = color, outline = true) }
    }
    private val frameSwatches = ColorSwatches(binding.panelText.swatchesFrame) { color ->
        viewModel.updateLook { it.copy(frameColor = color) }
    }
    private val fontChips = mutableMapOf<StickerFont, Chip>()

    /** The font last tapped for Urdu words (true) and for English ones (false). */
    private val pickedFor = mutableMapOf<Boolean, StickerFont>()
    private val frameChips = mutableMapOf<StickerFrame, Chip>()
    private val motionChips = mutableMapOf<TextMotion, Chip>()
    private val draw = DrawPanel(binding, viewModel)
    private val urdu = UrduTyping(binding)
    private var showingText: String? = null
    private var showingTopText: String? = null

    init {
        // Large text: rows of buttons go one under another instead of cutting their words off.
        binding.panelCrop.turnButtons.stackForLargeText()
        binding.panelDraw.groupEmoji.stackForLargeText()
        bindCrop()
        bindBackground()
        bindText()
        bindNames()
        StyleChips(binding, viewModel)
        binding.panelOutline.switchOutline.setOnClickListener {
            viewModel.updateLook { it.copy(outline = binding.panelOutline.switchOutline.isChecked) }
        }
    }

    private fun bindCrop() {
        binding.panelCrop.btnRotate.setOnClickListener { viewModel.rotate() }
        binding.panelCrop.btnFlip.setOnClickListener { viewModel.flip() }
    }

    private fun bindBackground() {
        val panel = binding.panelBackground
        panel.btnAutoRemove.setOnClickListener { viewModel.removeBackground() }
        panel.btnUndo.setOnClickListener { viewModel.undo() }
        panel.btnStartOver.setOnClickListener { viewModel.startOver() }
        panel.toggleBrush.addOnButtonCheckedListener { _, id, checked ->
            if (checked) viewModel.setErasing(id == panel.btnErase.id)
        }
        val density = binding.root.resources.displayMetrics.density
        binding.brushView.brushPx = panel.sliderBrush.value * density
        panel.sliderBrush.addOnChangeListener { _, value, _ -> binding.brushView.brushPx = value * density }
    }

    private fun bindText() {
        val panel = binding.panelText
        panel.etText.doAfterTextChanged { text ->
            val value = text?.toString().orEmpty()
            if (value != showingText) {
                showingText = value
                viewModel.updateLook { urduAware(it.copy(caption = value), value) }
            }
        }
        panel.etTopText.doAfterTextChanged { text ->
            val value = text?.toString().orEmpty()
            if (value != showingTopText) {
                showingTopText = value
                viewModel.updateLook { urduAware(it.copy(topCaption = value), value) }
            }
        }
        StickerFont.entries.forEach { font ->
            val chip = choiceChip(font.label) {
                pickedFor[font.isUrdu] = font
                viewModel.updateLook { it.copy(font = font) }
            }.apply {
                typeface = font.typeface
                // Urdu letters sit small in a Latin-sized chip
                if (font.isUrdu) setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize * URDU_LABEL_SCALE)
            }
            fontChips[font] = chip
            panel.chipsFont.addView(chip)
        }
        TextMotion.entries.forEach { motion ->
            val chip = choiceChip(motion.label) { viewModel.updateLook { it.copy(motion = motion) } }
            motionChips[motion] = chip
            panel.chipsMotion.addView(chip)
        }
        StickerFrame.entries.forEach { frame ->
            val chip = choiceChip(frame.label) { viewModel.updateLook { it.copy(frame = frame) } }
            frameChips[frame] = chip
            panel.chipsFrame.addView(chip)
        }
        panel.togglePlace.addOnButtonCheckedListener { _, id, checked ->
            if (checked) viewModel.updateLook { it.copy(captionOnTop = id == panel.btnPlaceTop.id) }
        }
    }

    /**
     * Words in the other script move to a font made for it: the one last tapped for that script, else
     * Nastaliq for Urdu and Bold for English. [typed] is what was just typed, so empty fields change nothing.
     */
    private fun urduAware(look: StickerLook, typed: String): StickerLook {
        if (typed.isBlank()) return look
        val urdu = StickerFont.hasUrduLetters(look.caption + look.topCaption)
        if (look.font.isUrdu == urdu) return look
        return look.copy(font = pickedFor[urdu] ?: if (urdu) StickerFont.NASTALIQ else StickerFont.BOLD)
    }

    /** Puts a ready-made occasion sticker, with [names] under its words, in place of the words being made. */
    fun useOccasion(occasion: Occasion, names: List<String>) {
        binding.panelText.etText.clearFocus()
        viewModel.setNames(names, occasion.look())
    }

    /** Names under the words of a text sticker; with several, Done makes one sticker for each. */
    private fun bindNames() {
        val chip = binding.panelText.chipNames
        chip.setOnClickListener {
            NamesDialog.show(
                chip.context, R.string.names_title, R.string.names_message, viewModel.state.value.names,
                yes = R.string.names_use, no = R.string.action_cancel
            ) { viewModel.setNames(it) }
        }
        chip.setOnCloseIconClickListener { viewModel.setNames(emptyList()) }
    }

    private fun renderNames(names: List<String>) {
        val chip = binding.panelText.chipNames
        val resources = chip.resources
        chip.text = when (names.size) {
            0 -> resources.getString(R.string.names_chip)
            1 -> names.first()
            else -> resources.getQuantityString(R.plurals.names_chip_many, names.size, names.size, names.first())
        }
        chip.isCloseIconVisible = names.isNotEmpty()
        chip.closeIconContentDescription = resources.getString(R.string.names_clear)
    }

    private fun choiceChip(label: Int, onPick: () -> Unit) = Chip(binding.root.context).apply {
        setChipDrawable(ChipDrawable.createFromAttributes(context, null, 0, com.google.android.material.R.style.Widget_Material3_Chip_Filter))
        text = context.getString(label)
        isCheckable = true
        setOnClickListener { onPick() }
    }

    fun dismiss() = draw.dismiss()

    /** Closes the Urdu keys if open; true when it did, so Back stops there. */
    fun closeUrduKeys(): Boolean = urdu.close()

    fun render(state: EditorState) {
        draw.render(state)
        urdu.onTool(state.tool)
        binding.panelCrop.root.isVisible = state.tool == EditorTool.CROP
        binding.panelBackground.root.isVisible = state.tool == EditorTool.BACKGROUND
        binding.panelText.root.isVisible = state.tool == EditorTool.TEXT
        binding.panelOutline.root.isVisible = state.tool == EditorTool.OUTLINE

        val background = binding.panelBackground
        background.btnAutoRemove.isEnabled = !state.cutting
        background.progressCutout.isVisible = state.cutting
        background.btnUndo.isEnabled = state.canUndo
        background.btnStartOver.isEnabled = state.removedSome
        background.toggleBrush.check(if (state.erasing) background.btnErase.id else background.btnRestore.id)
        binding.brushView.erasing = state.erasing

        renderText(state)
        binding.panelOutline.switchOutline.isChecked = state.look.outline
        outlineSwatches.select(if (state.look.outline) state.look.outlineColor else NONE)
    }

    private fun renderText(state: EditorState) {
        val panel = binding.panelText
        val look = state.look
        if (showingText == null || showingText != look.caption && !panel.etText.hasFocus()) {
            showingText = look.caption
            // setting the same words again costs a spell-check pass for nothing
            if (panel.etText.text?.toString() != look.caption) panel.etText.setText(look.caption)
        }
        renderFonts(look)
        motionChips.forEach { (motion, chip) -> chip.isChecked = motion == look.motion }
        panel.scrollMotion.isVisible = state.textOnly
        renderFrame(state)
        textSwatches.select(look.textColor)
        // Pictures get meme text: a top line and a bottom line. Words-only stickers have one field.
        panel.togglePlace.isVisible = false
        panel.layoutTopText.isVisible = !state.textOnly
        panel.layoutText.hint = binding.root.context.getString(if (state.textOnly) R.string.editor_text_hint else R.string.editor_bottom_text)
        if (showingTopText == null || showingTopText != look.topCaption && !panel.etTopText.hasFocus()) {
            showingTopText = look.topCaption
            if (panel.etTopText.text?.toString() != look.topCaption) panel.etTopText.setText(look.topCaption)
        }
    }

    private fun renderFonts(look: StickerLook) {
        // only the fonts made for the words' script; Urdu fonts for Urdu words, the rest for English
        val urdu = StickerFont.hasUrduLetters(look.caption + look.topCaption)
        fontChips.forEach { (font, chip) ->
            chip.isVisible = font.isUrdu == urdu || font == look.font
            // a font picked for you (Urdu words) scrolls into view
            if (font == look.font && !chip.isChecked) {
                val row = binding.panelText.chipsFont.parent as? HorizontalScrollView
                chip.post { row?.smoothScrollTo(chip.left - chip.width / 2, 0) }
            }
            chip.isChecked = font == look.font
        }
    }

    private fun renderFrame(state: EditorState) {
        val panel = binding.panelText
        val look = state.look
        panel.rowTextOnly.isVisible = state.textOnly
        if (state.textOnly) renderNames(state.names)
        frameChips.forEach { (frame, chip) -> chip.isChecked = frame == look.frame }
        panel.scrollFrameColor.isVisible = look.frame.shape != FrameShape.NONE
        frameSwatches.select(look.frameColor)
    }

    private companion object {
        const val NONE = 0
        const val URDU_LABEL_SCALE = 1.3f
    }
}
