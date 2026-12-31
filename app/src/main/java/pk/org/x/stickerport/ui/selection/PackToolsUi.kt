package pk.org.x.stickerport.ui.selection

import android.net.Uri
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.local.entity.StickerEntity
import pk.org.x.stickerport.data.local.entity.StickerPackEntity
import pk.org.x.stickerport.data.repository.PackChoice
import pk.org.x.stickerport.ui.common.navigateSafely
import pk.org.x.stickerport.ui.editor.StickerEditorFragment
import pk.org.x.stickerport.utils.EmojiText
import kotlinx.coroutines.launch
import java.io.File

/**
 * The pack screen's dialogs for its tools: the pack menu, a sticker's options, choosing another
 * pack, and the messages the tools send back.
 */
class PackToolsUi(
    private val fragment: Fragment,
    private val tools: PackToolsViewModel,
    private val root: () -> View,
    private val onEmojis: (StickerEntity) -> Unit,
    private val onRemove: (Long) -> Unit,
    private val onReload: () -> Unit
) {
    /** What "Send to Telegram" in the pack menu does. */
    var onSendToTelegram: (() -> Unit)? = null
    var onSuggestEmojis: (() -> Unit)? = null

    private val context get() = fragment.requireContext()
    private var dialog: AlertDialog? = null

    fun showPackMenu(anchor: View) {
        val menu = PopupMenu(context, anchor)
        menu.menu.add(0, MENU_RENAME, 0, R.string.pack_menu_rename)
        if (tools.state.value.isTelegramPack) menu.menu.add(0, MENU_TELEGRAM, 1, R.string.pack_menu_check_telegram)
        menu.menu.add(0, MENU_MERGE, 2, R.string.pack_menu_merge)
        menu.menu.add(0, MENU_SEND_TELEGRAM, 3, R.string.pack_menu_send_telegram)
        menu.menu.add(0, MENU_EMOJIS, 4, R.string.pack_menu_suggest_emojis)
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_RENAME -> showRename()
                MENU_SEND_TELEGRAM -> onSendToTelegram?.invoke()
                MENU_EMOJIS -> onSuggestEmojis?.invoke()
                MENU_TELEGRAM -> tools.checkTelegram()
                MENU_MERGE -> chooseTarget(R.string.pack_merge_choose) { confirmMerge(it) }
            }
            true
        }
        menu.show()
    }

    /** Emojis, editing the picture (still stickers), copying, moving and removing. */
    fun showStickerOptions(sticker: StickerEntity) {
        val actions = buildList {
            add(context.getString(R.string.sticker_options_emojis, EmojiText.fromStored(sticker.emojis)) to { onEmojis(sticker) })
            add(context.getString(R.string.sticker_options_edit_picture) to { editPicture(sticker) })
            add(context.getString(R.string.sticker_options_cover) to { tools.setCover(sticker) })
            add(context.getString(R.string.sticker_options_copy) to {
                chooseTarget(R.string.pack_copy_choose) { tools.copy(sticker, it) }
            })
            add(context.getString(R.string.sticker_options_move) to {
                chooseTarget(R.string.pack_move_choose) { tools.move(sticker, it) }
            })
            add(context.getString(R.string.sticker_options_remove) to { onRemove(sticker.id) })
        }
        show(MaterialAlertDialogBuilder(context).setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() })
    }

    /** New stickers from the phone's pictures, or a sticker of words. */
    fun showAddOptions(pickMedia: () -> Unit) {
        val items = arrayOf(context.getString(R.string.pack_add_media), context.getString(R.string.pack_add_text))
        show(
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.selection_add_stickers)
                .setItems(items) { _, which ->
                    if (which == 0) {
                        pickMedia()
                    } else {
                        fragment.navigateSafely(R.id.action_stickerSelectionFragment_to_stickerEditorFragment, StickerEditorFragment.makeText(TAG_ADD))
                    }
                }
        )
    }

    /** Name and author of the pack, in one dialog. */
    private fun showRename() {
        val current = tools.state.value
        val name = field(R.string.export_pack_name, current.name)
        val author = field(R.string.export_author, current.author)
        val pad = context.resources.getDimensionPixelSize(R.dimen.dialog_field_padding)
        val form = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(name.first)
            addView(author.first)
        }
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.pack_rename_title)
            .setView(form)
            .setPositiveButton(R.string.action_save, null)
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val newName = name.second.text?.toString().orEmpty().trim()
                val newAuthor = author.second.text?.toString().orEmpty().trim()
                name.first.error = if (newName.isEmpty()) context.getString(R.string.export_name_required) else null
                author.first.error = if (newAuthor.isEmpty()) context.getString(R.string.export_author_required) else null
                if (newName.isNotEmpty() && newAuthor.isNotEmpty()) {
                    tools.rename(newName, newAuthor)
                    dialog.dismiss()
                }
            }
        }
        this.dialog?.dismiss()
        this.dialog = dialog
        dialog.show()
    }

    private fun field(hint: Int, value: String): Pair<TextInputLayout, TextInputEditText> {
        val input = TextInputEditText(context).apply {
            setText(value)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            filters = arrayOf(InputFilter.LengthFilter(MAX_NAME))
        }
        val layout = TextInputLayout(context).apply {
            this.hint = context.getString(hint)
            addView(input)
        }
        return layout to input
    }

    private fun editPicture(sticker: StickerEntity) {
        fragment.navigateSafely(
            R.id.action_stickerSelectionFragment_to_stickerEditorFragment,
            StickerEditorFragment.editPicture(Uri.fromFile(File(sticker.imageFile)), TAG_REPLACE + sticker.id, moving = sticker.isAnimated)
        )
    }

    private fun chooseTarget(title: Int, onPick: (StickerPackEntity) -> Unit) {
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val packs = tools.targets()
            if (packs.isEmpty()) {
                snack(context.getString(R.string.pack_no_other_packs))
                return@launch
            }
            show(
                MaterialAlertDialogBuilder(context)
                    .setTitle(title)
                    .setItems(packs.map { choiceLabel(context, it) }.toTypedArray()) { _, which -> onPick(packs[which].pack) }
                    .setNegativeButton(R.string.action_cancel, null)
            )
        }
    }

    private fun confirmMerge(target: StickerPackEntity) {
        show(
            MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.pack_merge_title, target.name))
                .setMessage(R.string.pack_merge_message)
                .setPositiveButton(R.string.pack_merge_confirm) { _, _ -> tools.merge(target) }
                .setNegativeButton(R.string.action_cancel, null)
        )
    }

    fun handleEvent(event: PackToolsEvent) {
        messageOf(event)?.let {
            snack(it)
            return
        }
        when (event) {
            PackToolsEvent.Changed -> onReload()
            is PackToolsEvent.Merged -> openMergedPack(event)
            is PackToolsEvent.TelegramNew -> confirmTelegramUpdate(event)
            is PackToolsEvent.TelegramStarted -> fragment.navigateSafely(
                R.id.action_stickerSelectionFragment_to_downloadConversionFragment,
                Bundle().apply {
                    putString("packName", fragment.requireArguments().getString("packName"))
                    putString("packTitle", event.title)
                    putBoolean("convertAll", true)
                }
            )
            else -> Unit
        }
    }

    /** The short message an event shows, or null for events that do more. */
    private fun messageOf(event: PackToolsEvent): String? = when (event) {
        is PackToolsEvent.Copied -> context.getString(R.string.pack_copied, event.target)
        is PackToolsEvent.Moved -> context.getString(R.string.pack_moved, event.target)
        PackToolsEvent.PictureReplaced -> context.getString(R.string.pack_picture_replaced)
        PackToolsEvent.Renamed -> context.getString(R.string.pack_renamed)
        PackToolsEvent.CoverChanged -> context.getString(R.string.pack_cover_changed)
        PackToolsEvent.Failed -> context.getString(R.string.pack_change_failed)
        PackToolsEvent.TelegramUpToDate -> context.getString(R.string.pack_telegram_up_to_date)
        PackToolsEvent.TelegramFailed -> context.getString(R.string.pack_telegram_failed)
        PackToolsEvent.ConversionBusy -> context.getString(R.string.pack_telegram_busy)
        else -> null
    }

    private fun confirmTelegramUpdate(event: PackToolsEvent.TelegramNew) {
        show(
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.pack_telegram_new_title)
                .setMessage(context.resources.getQuantityString(R.plurals.pack_telegram_new_message, event.count, event.count))
                .setPositiveButton(R.string.pack_telegram_add) { _, _ -> tools.startTelegramUpdate(event.title) }
                .setNegativeButton(R.string.action_cancel, null)
        )
    }

    /** The merged pack is gone, so the screen moves to the pack that now holds its stickers. */
    private fun openMergedPack(event: PackToolsEvent.Merged) {
        android.widget.Toast.makeText(
            context,
            context.resources.getQuantityString(R.plurals.pack_merged, event.count, event.count, event.target),
            android.widget.Toast.LENGTH_LONG
        ).show()
        fragment.navigateSafely(
            R.id.action_stickerSelectionFragment_self,
            Bundle().apply { putString("packName", event.targetId) }
        )
    }

    private fun show(builder: MaterialAlertDialogBuilder) {
        dialog?.dismiss()
        dialog = builder.show()
    }

    private fun snack(text: String) {
        Snackbar.make(root(), text, Snackbar.LENGTH_LONG).show()
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }

    companion object {
        /** "Name · 12 stickers", so packs of the same name can be told apart. */
        fun choiceLabel(context: android.content.Context, choice: PackChoice): String =
            context.resources.getQuantityString(R.plurals.pack_choice, choice.stickers, choice.pack.name, choice.stickers)

        const val TAG_REPLACE = "replace:"
        const val TAG_ADD = "add"
        private const val MENU_TELEGRAM = 1
        private const val MENU_RENAME = 3
        private const val MENU_SEND_TELEGRAM = 4
        private const val MENU_EMOJIS = 5
        private const val MAX_NAME = 128
        private const val MENU_MERGE = 2
    }
}
