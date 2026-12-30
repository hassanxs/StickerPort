package pk.org.x.stickerport.ui.editor

import android.graphics.Color
import android.graphics.Typeface
import androidx.annotation.StringRes
import pk.org.x.stickerport.R

/** Fonts for words on stickers: Android's own families, so nothing has to be downloaded. */
enum class StickerFont(@StringRes val label: Int, private val family: String, private val style: Int) {
    BOLD(R.string.font_bold, "sans-serif-black", Typeface.NORMAL),
    CLASSIC(R.string.font_classic, "serif", Typeface.BOLD),
    NARROW(R.string.font_narrow, "sans-serif-condensed", Typeface.BOLD),
    TYPEWRITER(R.string.font_typewriter, "monospace", Typeface.BOLD),
    PLAYFUL(R.string.font_playful, "casual", Typeface.BOLD),
    SCRIPT(R.string.font_script, "cursive", Typeface.BOLD);

    val typeface: Typeface get() = Typeface.create(family, style)
}

/** How the words of a text sticker move; anything but [NONE] makes an animated sticker. */
enum class TextMotion(@StringRes val label: Int) {
    NONE(R.string.motion_none),
    BOUNCE(R.string.motion_bounce),
    WIGGLE(R.string.motion_wiggle),
    POP(R.string.motion_pop),
    COLOURS(R.string.motion_colours)
}

/** The colours offered for words and outlines. */
object StickerColors {
    val all: List<Int> = listOf(
        Color.WHITE,
        Color.BLACK,
        Color.rgb(0xFF, 0xD6, 0x0A), // yellow
        Color.rgb(0xFF, 0x3B, 0x30), // red
        Color.rgb(0xFF, 0x5F, 0xA2), // pink
        Color.rgb(0x8B, 0x5C, 0xF6), // violet
        Color.rgb(0x2F, 0x80, 0xED), // blue
        Color.rgb(0x34, 0xC7, 0x59) // green
    )

    private const val DARK_EDGE = 0xFF231A4A.toInt()
    private const val LIGHT_THRESHOLD = 0.5f

    /** The edge drawn around words: dark around light colours, white around dark ones. */
    fun edgeFor(color: Int): Int = if (Color.luminance(color) > LIGHT_THRESHOLD) DARK_EDGE else Color.WHITE
}

/** What the editor puts on a sticker besides the picture. */
data class StickerLook(
    val outline: Boolean = false,
    val outlineColor: Int = Color.WHITE,
    val caption: String = "",
    val captionOnTop: Boolean = false,
    /** The top line of meme text on a picture; [caption] is then the bottom line. */
    val topCaption: String = "",
    val font: StickerFont = StickerFont.BOLD,
    val textColor: Int = Color.WHITE,
    val motion: TextMotion = TextMotion.NONE
)
