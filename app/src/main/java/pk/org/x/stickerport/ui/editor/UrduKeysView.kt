package pk.org.x.stickerport.ui.editor

import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.color.MaterialColors
import pk.org.x.stickerport.R

/**
 * Urdu keys for the editor's word fields, so Urdu can be typed without an Urdu keyboard on the phone.
 * Letters in alphabet order on one page; numbers, signs and زیر زبر پیش on the other.
 */
class UrduKeysView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    /** The field the keys type into. */
    var target: EditText? = null

    /** The close key was tapped. */
    var onClose: (() -> Unit)? = null

    private var onNumbers = false

    init {
        orientation = VERTICAL
        val pad = dp(PAD_DP)
        setPadding(pad, pad, pad, pad)
        setBackgroundColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainerHighest))
        layoutDirection = LAYOUT_DIRECTION_RTL
        build()
    }

    /** Back to the letters page, as the keys open. */
    fun showLetters() {
        if (!onNumbers) return
        onNumbers = false
        build()
    }

    private fun build() {
        removeAllViews()
        (if (onNumbers) NUMBER_ROWS else LETTER_ROWS).forEach { row ->
            addRow(row.split(' ').map { key -> keyView(labelOf(key), 1f) { type(key) } })
        }
        addRow(
            listOf(
                keyView(context.getString(R.string.urdu_keys_close), WIDE) { onClose?.invoke() },
                keyView(if (onNumbers) LETTERS_LABEL else NUMBERS_LABEL, WIDE) {
                    onNumbers = !onNumbers
                    build()
                },
                keyView(context.getString(R.string.urdu_keys_space), SPACE) { type(" ") },
                keyView(BACKSPACE, WIDE) { deleteBack() }
            )
        )
    }

    private fun addRow(keys: List<TextView>) {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutDirection = LAYOUT_DIRECTION_RTL
        }
        keys.forEach { row.addView(it) }
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(KEY_HEIGHT_DP)))
    }

    private fun keyView(label: String, weight: Float, onTap: () -> Unit) = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (label.codePointCount(0, label.length) <= 2) LETTER_SP else LABEL_SP)
        setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
        background = ContextCompat.getDrawable(context, R.drawable.bg_urdu_key)
        contentDescription = label
        isClickable = true
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onTap()
        }
        val gap = dp(GAP_DP)
        layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, weight).apply { setMargins(gap, gap, gap, gap) }
    }

    /** زیر, زبر and the other marks sit on a dotted circle, as keyboards show them. */
    private fun labelOf(key: String) =
        if (Character.getType(key.codePointAt(0)) == Character.NON_SPACING_MARK.toInt()) "\u25CC$key" else key

    /** Puts [text] in place of the selection, or at the cursor. */
    private fun type(text: String) {
        val field = target ?: return
        val editable = field.text ?: return
        val start = field.selectionStart.coerceAtLeast(0)
        val end = field.selectionEnd.coerceAtLeast(0)
        editable.replace(minOf(start, end), maxOf(start, end), text)
    }

    /** Deletes the selection, or the character before the cursor. */
    private fun deleteBack() {
        val field = target ?: return
        val editable = field.text ?: return
        val start = minOf(field.selectionStart, field.selectionEnd).coerceAtLeast(0)
        val end = maxOf(field.selectionStart, field.selectionEnd).coerceAtLeast(0)
        when {
            start != end -> editable.delete(start, end)
            start > 0 -> editable.delete(Character.offsetByCodePoints(editable, start, -1), start)
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        val LETTER_ROWS = listOf(
            "ا آ ب پ ت ٹ ث ج چ",
            "ح خ د ڈ ذ ر ڑ ز ژ",
            "س ش ص ض ط ظ ع غ ف",
            "ق ک گ ل م ن ں و ہ",
            "ھ ء ی ے ئ ؤ ۔ ، ؟"
        )
        val NUMBER_ROWS = listOf(
            "۱ ۲ ۳ ۴ ۵ ۶ ۷ ۸ ۹",
            "۰ ! ٪ ( ) - : ؛ \"",
            "\u064E \u0650 \u064F \u0651 \u064B \u0654 \u0670 ' ﷺ",
            "1 2 3 4 5 6 7 8 9",
            "0 . , ? @ # & + ="
        )
        const val NUMBERS_LABEL = "۱۲۳"
        const val LETTERS_LABEL = "اب"
        const val BACKSPACE = "⌫"
        const val WIDE = 1.5f
        const val SPACE = 4.5f
        const val PAD_DP = 4
        const val GAP_DP = 2
        const val KEY_HEIGHT_DP = 46
        const val LETTER_SP = 22f
        const val LABEL_SP = 15f
    }
}
