package pk.org.x.stickerport.ui.selection

import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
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
    private val context get() = fragment.requireContext()
    private var dialog: AlertDialog? = null

    fun showPackMenu(anchor: View) {
        val menu = PopupMenu(context, anchor)
        if (tools.state.value.isTelegramPack) menu.menu.add(0, MENU_TELEGRAM, 0, R.string.pack_menu_check_telegram)
        menu.menu.add(0, MENU_MERGE, 1, R.string.pack_menu_merge)
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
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
            if (!sticker.isAnimated) add(context.getString(R.string.sticker_options_edit_picture) to { editPicture(sticker) })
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

    private fun editPicture(sticker: StickerEntity) {
        fragment.navigateSafely(
            R.id.action_stickerSelectionFragment_to_stickerEditorFragment,
            StickerEditorFragment.editPicture(Uri.fromFile(File(sticker.imageFile)), TAG_REPLACE + sticker.id)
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
        when (event) {
            PackToolsEvent.Changed -> onReload()
            is PackToolsEvent.Copied -> snack(context.getString(R.string.pack_copied, event.target))
            is PackToolsEvent.Moved -> snack(context.getString(R.string.pack_moved, event.target))
            is PackToolsEvent.Merged -> openMergedPack(event)
            PackToolsEvent.PictureReplaced -> snack(context.getString(R.string.pack_picture_replaced))
            PackToolsEvent.Failed -> snack(context.getString(R.string.pack_change_failed))
            is PackToolsEvent.TelegramNew -> confirmTelegramUpdate(event)
            PackToolsEvent.TelegramUpToDate -> snack(context.getString(R.string.pack_telegram_up_to_date))
            PackToolsEvent.TelegramFailed -> snack(context.getString(R.string.pack_telegram_failed))
            PackToolsEvent.ConversionBusy -> snack(context.getString(R.string.pack_telegram_busy))
            is PackToolsEvent.TelegramStarted -> fragment.navigateSafely(
                R.id.action_stickerSelectionFragment_to_downloadConversionFragment,
                Bundle().apply {
                    putString("packName", fragment.requireArguments().getString("packName"))
                    putString("packTitle", event.title)
                    putBoolean("convertAll", true)
                }
            )
        }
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
        private const val MENU_MERGE = 2
    }
}
