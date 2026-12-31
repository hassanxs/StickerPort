package pk.org.x.stickerport.ui.editor

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import androidx.annotation.FontRes
import androidx.annotation.StringRes
import androidx.core.content.res.ResourcesCompat
import pk.org.x.stickerport.R

/**
 * Fonts for words on stickers. The Latin ones are Android's own families; the Urdu ones come with the
 * app (res/font, SIL Open Font License), because Android has no Nastaliq of its own.
 */
enum class StickerFont(
    @StringRes val label: Int,
    private val family: String,
    private val style: Int,
    @FontRes private val fontRes: Int = 0,
    private val weight: Int = 0
) {
    BOLD(R.string.font_bold, "sans-serif-black", Typeface.NORMAL),
    CLASSIC(R.string.font_classic, "serif", Typeface.BOLD),
    NARROW(R.string.font_narrow, "sans-serif-condensed", Typeface.BOLD),
    TYPEWRITER(R.string.font_typewriter, "monospace", Typeface.BOLD),
    PLAYFUL(R.string.font_playful, "casual", Typeface.BOLD),
    SCRIPT(R.string.font_script, "cursive", Typeface.BOLD),
    NASTALIQ(R.string.font_nastaliq, "", Typeface.NORMAL, R.font.urdu_nastaliq, BOLD_WEIGHT),
    GULZAR(R.string.font_gulzar, "", Typeface.NORMAL, R.font.urdu_gulzar),
    NASKH(R.string.font_naskh, "", Typeface.NORMAL, R.font.urdu_lateef);

    /** Made for Urdu (and Arabic-script) words. */
    val isUrdu: Boolean get() = fontRes != 0

    val typeface: Typeface
        get() = if (fontRes == 0) Typeface.create(family, style) else BundledFonts.get(fontRes, weight)

    companion object {
        /** Urdu, Arabic or Persian letters in [text]: the editor then moves to an Urdu font. */
        fun hasUrduLetters(text: String): Boolean = text.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.ARABIC }
    }
}

private const val BOLD_WEIGHT = 700

/** The fonts that ship with the app, loaded once; [init] runs when the app starts. */
object BundledFonts {
    private var context: Context? = null
    private val loaded = mutableMapOf<Int, Typeface>()

    fun init(context: Context) {
        this.context = context.applicationContext
    }

    @Synchronized
    fun get(@FontRes res: Int, weight: Int): Typeface = loaded.getOrPut(res * 1000 + weight) {
        val base = context?.let { ResourcesCompat.getFont(it, res) } ?: Typeface.DEFAULT
        if (weight > 0) Typeface.create(base, weight, false) else base
    }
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
