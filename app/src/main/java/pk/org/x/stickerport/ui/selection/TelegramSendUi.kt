package pk.org.x.stickerport.ui.selection

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.local.entity.StickerEntity
import pk.org.x.stickerport.data.telegram.TelegramPack
import pk.org.x.stickerport.data.telegram.TelegramSendError
import pk.org.x.stickerport.data.telegram.TelegramSendException
import pk.org.x.stickerport.data.telegram.TelegramSender
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Send to Telegram: links the user's Telegram account once (a code from the bot), asks for the pack's
 * title, uploads the still stickers with a progress bar, and offers to open the new pack.
 */
class TelegramSendUi(private val fragment: Fragment, private val sender: TelegramSender, private val root: () -> View) {

    private val context get() = fragment.requireContext()
    private var dialog: AlertDialog? = null

    /** The saved pack being sent; its Telegram pack, if one was made, gets new stickers added. */
    private var packId = ""

    fun start(packId: String, packName: String, stickers: List<StickerEntity>) {
        this.packId = packId
        val still = stickers.filter { !it.isAnimated && it.status == STATUS_READY }
        val earlier = sender.packFor(packId)
        when {
            still.isEmpty() -> snack(context.getString(R.string.tg_send_no_still))
            sender.linkCode == null -> askForLink(packName, stickers)
            earlier != null -> askAddOrNew(earlier, packName, still, skipped = stickers.size - still.size)
            else -> askForTitle(packName, still, skipped = stickers.size - still.size)
        }
    }

    /** Sent before: add the stickers not in that Telegram pack yet, or make a new pack. */
    private fun askAddOrNew(pack: TelegramPack, packName: String, still: List<StickerEntity>, skipped: Int) {
        val fresh = still.filter { it.id !in pack.sent }
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.tg_pack_title)
            .setNeutralButton(R.string.tg_pack_new) { _, _ -> askForTitle(packName, still, skipped) }
            .setNegativeButton(R.string.action_cancel, null)
        if (fresh.isEmpty()) {
            builder.setMessage(context.getString(R.string.tg_pack_all_there, pack.title))
                .setPositiveButton(R.string.tg_open_pack) { _, _ -> open(pack.link) }
        } else {
            builder.setMessage(context.resources.getQuantityString(R.plurals.tg_pack_fresh, fresh.size, fresh.size, pack.title))
                .setPositiveButton(context.resources.getQuantityString(R.plurals.tg_pack_add, fresh.size, fresh.size)) { _, _ ->
                    upload(fresh.take(MAX_STICKERS), added = true) { progress -> sender.add(packId, fresh.take(MAX_STICKERS), progress) }
                }
        }
        show(builder.create())
    }

    /** Step 1, once: open the bot, tap Start, paste the code it sends. */
    private fun askForLink(packName: String, stickers: List<StickerEntity>, error: Int? = null) {
        val (field, input) = textField(R.string.tg_code_hint, "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        error?.let { field.error = context.getString(it) }
        field.endIconMode = TextInputLayout.END_ICON_CUSTOM
        field.setEndIconDrawable(R.drawable.ic_content_paste)
        field.endIconContentDescription = context.getString(R.string.cd_paste)
        field.setEndIconOnClickListener { clipboardText()?.let { input.setText(it.trim()) } }
        val steps = TextView(context).apply {
            setText(R.string.tg_link_steps)
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
        }
        val created = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.tg_link_title)
            .setView(form(steps, field))
            .setPositiveButton(R.string.tg_link_connect, null)
            .setNeutralButton(R.string.tg_link_open_bot, null)
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        created.setOnShowListener {
            created.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { openBot() }
            created.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val code = input.text?.toString().orEmpty()
                created.dismiss()
                link(code, packName, stickers)
            }
        }
        show(created)
    }

    private fun openBot() {
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val bot = runCatching { sender.botUsername() }.getOrNull()
            if (bot == null) {
                snack(context.getString(R.string.tg_send_offline))
                return@launch
            }
            val opened = runCatching {
                fragment.startActivity(Intent(Intent.ACTION_VIEW, "https://t.me/$bot?start=stickerport".toUri()))
            }.isSuccess
            if (!opened) snack(context.getString(R.string.tg_no_telegram))
        }
    }

    private fun link(code: String, packName: String, stickers: List<StickerEntity>) {
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            try {
                sender.link(code)
                start(packId, packName, stickers)
            } catch (e: TelegramSendException) {
                if (e.error == TelegramSendError.BAD_CODE) askForLink(packName, stickers, R.string.tg_bad_code) else fail(e)
            }
        }
    }

    /** Step 2: the pack's title on Telegram. */
    private fun askForTitle(packName: String, still: List<StickerEntity>, skipped: Int) {
        val (field, input) = textField(R.string.tg_title_hint, packName.take(MAX_TITLE), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
        val note = TextView(context).apply {
            text = if (skipped > 0) {
                context.resources.getQuantityString(R.plurals.tg_send_skipped, skipped, still.size, skipped)
            } else {
                context.resources.getQuantityString(R.plurals.tg_send_count, still.size, still.size)
            }
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
        }
        show(
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.tg_send_title)
                .setView(form(note, field))
                .setPositiveButton(R.string.tg_send) { _, _ ->
                    val title = input.text?.toString().orEmpty().trim().ifEmpty { packName }
                    val sending = still.take(MAX_STICKERS)
                    upload(sending, added = false) { progress -> sender.send(packId, title, sending, progress) }
                }
                .setNegativeButton(R.string.action_cancel, null)
                .setNeutralButton(R.string.tg_unlink) { _, _ -> sender.forgetLink() }
                .create()
        )
    }

    /** Step 3: uploads with a progress bar ([work] does the sending), then offers to open the pack. */
    private fun upload(still: List<StickerEntity>, added: Boolean, work: suspend ((Int, Int) -> Unit) -> TelegramPack) {
        val bar = LinearProgressIndicator(context).apply { max = still.size }
        val status = TextView(context).apply { text = context.getString(R.string.tg_sending, 0, still.size) }
        show(
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.tg_send_title)
                .setView(form(status, bar))
                .setCancelable(false)
                .create()
        )
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            try {
                val pack = work { done, total ->
                    fragment.activity?.runOnUiThread {
                        bar.setProgressCompat(done, true)
                        status.text = context.getString(R.string.tg_sending, done, total)
                    }
                }
                dismiss()
                showSent(pack.link, if (added) context.resources.getQuantityString(R.plurals.tg_added_message, still.size, still.size) else null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: TelegramSendException) {
                dismiss()
                if (e.error == TelegramSendError.BAD_CODE) sender.forgetLink()
                fail(e)
            }
        }
    }

    private fun showSent(link: String, message: String?) {
        show(
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.tg_sent_title)
                .setMessage(message ?: context.getString(R.string.tg_sent_message))
                .setPositiveButton(R.string.tg_open_pack) { _, _ -> open(link) }
                .setNeutralButton(R.string.tg_copy_link) { _, _ -> copyLink(link, R.string.tg_link_copied) }
                .setNegativeButton(R.string.action_close, null)
                .create()
        )
    }

    private fun open(link: String) {
        val opened = runCatching { fragment.startActivity(Intent(Intent.ACTION_VIEW, link.toUri())) }.isSuccess
        if (!opened) copyLink(link, R.string.tg_link_copied_no_app)
    }

    /** No Telegram or browser on the phone: the link still reaches the user through the clipboard. */
    private fun copyLink(link: String, message: Int) {
        context.getSystemService<ClipboardManager>()?.setPrimaryClip(ClipData.newPlainText(link, link))
        snack(context.getString(message))
    }

    private fun fail(e: TelegramSendException) {
        snack(
            when (e.error) {
                TelegramSendError.OFFLINE -> context.getString(R.string.tg_send_offline)
                TelegramSendError.BAD_CODE -> context.getString(R.string.tg_bad_code)
                TelegramSendError.REFUSED -> context.getString(R.string.tg_send_refused, e.message.orEmpty())
                TelegramSendError.GONE -> context.getString(R.string.tg_pack_gone)
            }
        )
    }

    private fun textField(hint: Int, value: String, type: Int): Pair<TextInputLayout, TextInputEditText> {
        val input = TextInputEditText(context).apply {
            setText(value)
            inputType = type
        }
        return TextInputLayout(context).apply {
            this.hint = context.getString(hint)
            addView(input)
        } to input
    }

    private fun form(vararg views: View): View {
        val pad = context.resources.getDimensionPixelSize(R.dimen.dialog_field_padding)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            views.forEach { addView(it) }
        }
    }

    private fun clipboardText(): String? =
        context.getSystemService<ClipboardManager>()?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
            ?.coerceToText(context)?.toString()

    private fun show(created: AlertDialog) {
        dialog?.dismiss()
        dialog = created
        created.show()
    }

    private fun snack(text: String) {
        Snackbar.make(root(), text, Snackbar.LENGTH_LONG).show()
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }

    private companion object {
        const val STATUS_READY = "READY"
        const val MAX_TITLE = 64
        const val MAX_STICKERS = 120
    }
}
