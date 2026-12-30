package pk.org.x.stickerport.ui.editor

import android.view.Gravity
import android.widget.GridLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import pk.org.x.stickerport.R
import pk.org.x.stickerport.databinding.FragmentStickerEditorBinding

/** The Draw tab: pen colour and width, adding and deleting emojis, undo. */
class DrawPanel(private val binding: FragmentStickerEditorBinding, private val viewModel: StickerEditorViewModel) {

    private val panel = binding.panelDraw
    private val surface = binding.decorateView
    private lateinit var swatches: ColorSwatches
    private var dialog: AlertDialog? = null

    init {
        swatches = ColorSwatches(panel.swatchesPen) { color ->
            surface.penColor = color
            swatches.select(color)
        }
        swatches.select(surface.penColor)
        surface.onChanged = { viewModel.setDecorations(it) }
        surface.onSelectionChanged = { selected ->
            panel.btnDeleteEmoji.isEnabled = selected
            panel.btnEditBubble.isEnabled = selected && surface.selectedItem is Decoration.Bubble
        }
        panel.toggleDraw.addOnButtonCheckedListener { _, id, checked ->
            if (checked) {
                showMode(
                    when (id) {
                        panel.btnEmoji.id -> Mode.EMOJI
                        panel.btnBubble.id -> Mode.BUBBLE
                        else -> Mode.PEN
                    }
                )
            }
        }
        panel.sliderPen.addOnChangeListener { _, value, _ -> surface.penWidth = value }
        panel.btnAddEmoji.setOnClickListener { if (mode == Mode.BUBBLE) bubbleDialog.show(null) else pickEmoji() }
        panel.btnEditBubble.setOnClickListener { (surface.selectedItem as? Decoration.Bubble)?.let { bubbleDialog.show(it) } }
        panel.btnDeleteEmoji.setOnClickListener { surface.deleteSelected() }
        panel.btnDrawUndo.setOnClickListener {
            viewModel.setDecorations(viewModel.state.value.decorations.dropLast(1))
        }
    }

    private enum class Mode { PEN, EMOJI, BUBBLE }

    private var mode = Mode.PEN

    private val bubbleDialog = BubbleDialog(binding.root.context) { old, text, style ->
        if (old == null) {
            surface.add(Decoration.Bubble(text, style, DecorateView.CENTER, DecorateView.CENTER, DecorateView.BUBBLE_SIZE, 0f))
        } else {
            surface.replaceSelected(old.copy(text = text, style = style))
        }
    }

    private fun showMode(mode: Mode) {
        this.mode = mode
        surface.penMode = mode == Mode.PEN
        panel.groupPen.isVisible = mode == Mode.PEN
        panel.groupEmoji.isVisible = mode != Mode.PEN
        panel.btnEditBubble.isVisible = mode == Mode.BUBBLE
        panel.btnAddEmoji.setText(if (mode == Mode.BUBBLE) R.string.editor_add else R.string.editor_add_emoji)
        panel.txtDrawHint.setText(
            when (mode) {
                Mode.PEN -> R.string.editor_draw_hint
                Mode.EMOJI -> R.string.editor_emoji_hint
                Mode.BUBBLE -> R.string.editor_bubble_hint
            }
        )
    }

    fun render(state: EditorState) {
        panel.root.isVisible = state.tool == EditorTool.DRAW
        panel.btnDrawUndo.isEnabled = state.decorations.isNotEmpty()
        surface.setItems(state.decorations)
        surface.setBase(state.base)
    }

    /** A grid of emojis; the one tapped goes in the middle of the sticker. */
    private fun pickEmoji() {
        val context = binding.root.context
        val density = context.resources.displayMetrics.density
        val grid = GridLayout(context).apply {
            columnCount = COLUMNS
            useDefaultMargins = false
            val pad = (PAD_DP * density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        EMOJIS.forEach { emoji ->
            grid.addView(TextView(context).apply {
                text = emoji
                textSize = EMOJI_SP
                gravity = Gravity.CENTER
                minWidth = (CELL_DP * density).toInt()
                minHeight = (CELL_DP * density).toInt()
                isClickable = true
                isFocusable = true
                setBackgroundResource(android.R.drawable.list_selector_background)
                setOnClickListener {
                    surface.add(Decoration.Emoji(emoji, DecorateView.CENTER, DecorateView.CENTER, DecorateView.EMOJI_SIZE, 0f))
                    dialog?.dismiss()
                }
            })
        }
        dialog?.dismiss()
        dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.editor_add_emoji)
            .setView(ScrollView(context).apply { addView(grid) })
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
        bubbleDialog.dismiss()
    }

    private companion object {
        const val COLUMNS = 6
        const val EMOJI_SP = 28f
        const val CELL_DP = 46f
        const val PAD_DP = 12f
        val EMOJIS = listOf(
            "❤️", "😂", "😍", "😎", "🥳", "😭", "🔥", "✨", "⭐", "💯", "👍", "🙏",
            "👑", "🎉", "💬", "💭", "💥", "💤", "😡", "🤣", "😘", "🤔", "🙄", "😱",
            "💀", "👀", "🌸", "🌈", "☀️", "🌙", "🍕", "☕", "🎂", "🎁", "🐱", "🐶"
        )
    }
}
