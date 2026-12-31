package pk.org.x.stickerport.ui.editor

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import androidx.annotation.FontRes
import androidx.annotation.StringRes
import androidx.core.content.res.ResourcesCompat
import pk.org.x.stickerport.R

/**
 * Fonts for words on stickers. Six are Android's own families; the rest come with the app (res/font,
 * SIL Open Font License or Apache 2.0), including the Urdu ones, because Android has no Nastaliq.
 */
enum class StickerFont(
    @StringRes val label: Int,
    private val family: String,
    private val style: Int,
    @FontRes private val fontRes: Int = 0,
    private val weight: Int = 0,
    /** Made for Urdu (and Arabic-script) words. */
    val isUrdu: Boolean = false
) {
    BOLD(R.string.font_bold, "sans-serif-black", Typeface.NORMAL),
    MEME(R.string.font_meme, "", Typeface.NORMAL, R.font.latin_anton),
    COMIC(R.string.font_comic, "", Typeface.NORMAL, R.font.latin_bangers),
    CARTOON(R.string.font_cartoon, "", Typeface.NORMAL, R.font.latin_luckiest),
    ROUNDED(R.string.font_rounded, "", Typeface.NORMAL, R.font.latin_fredoka, BOLD_WEIGHT),
    TALL(R.string.font_tall, "", Typeface.NORMAL, R.font.latin_bebas),
    SIGN(R.string.font_sign, "", Typeface.NORMAL, R.font.latin_bungee),
    MARKER(R.string.font_marker, "", Typeface.NORMAL, R.font.latin_marker),
    BRUSH(R.string.font_brush, "", Typeface.NORMAL, R.font.latin_pacifico),
    RETRO(R.string.font_retro, "", Typeface.NORMAL, R.font.latin_lobster),
    CLASSIC(R.string.font_classic, "serif", Typeface.BOLD),
    NARROW(R.string.font_narrow, "sans-serif-condensed", Typeface.BOLD),
    TYPEWRITER(R.string.font_typewriter, "monospace", Typeface.BOLD),
    PLAYFUL(R.string.font_playful, "casual", Typeface.BOLD),
    SCRIPT(R.string.font_script, "cursive", Typeface.BOLD),
    NASTALIQ(R.string.font_nastaliq, "", Typeface.NORMAL, R.font.urdu_nastaliq, BOLD_WEIGHT, isUrdu = true),
    GULZAR(R.string.font_gulzar, "", Typeface.NORMAL, R.font.urdu_gulzar, isUrdu = true),
    NASKH(R.string.font_naskh, "", Typeface.NORMAL, R.font.urdu_lateef, isUrdu = true),
    RUQAA(R.string.font_ruqaa, "", Typeface.NORMAL, R.font.urdu_ruqaa, isUrdu = true),
    KUFI(R.string.font_kufi, "", Typeface.NORMAL, R.font.urdu_kufi, BOLD_WEIGHT, isUrdu = true),
    HEAVY(R.string.font_heavy, "", Typeface.NORMAL, R.font.urdu_lalezar, isUrdu = true),
    LIVELY(R.string.font_lively, "", Typeface.NORMAL, R.font.urdu_marhey, BOLD_WEIGHT, isUrdu = true),
    HEADLINE(R.string.font_headline, "", Typeface.NORMAL, R.font.urdu_rakkas, isUrdu = true),
    PLAIN(R.string.font_plain, "", Typeface.NORMAL, R.font.urdu_vazirmatn, EXTRA_BOLD_WEIGHT, isUrdu = true);

    val typeface: Typeface
        get() = if (fontRes == 0) Typeface.create(family, style) else BundledFonts.get(fontRes, weight)

    companion object {
        /** Urdu, Arabic or Persian letters in [text]: the editor then moves to an Urdu font. */
        fun hasUrduLetters(text: String): Boolean = text.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.ARABIC }
    }
}

private const val EXTRA_BOLD_WEIGHT = 800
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
    TYPING(R.string.motion_typing),
    SLIDE(R.string.motion_slide),
    DROP(R.string.motion_drop),
    HEARTBEAT(R.string.motion_heartbeat),
    SWING(R.string.motion_swing),
    JELLY(R.string.motion_jelly),
    WAVE(R.string.motion_wave),
    SHAKE(R.string.motion_shake),
    FLIP(R.string.motion_flip),
    NEON(R.string.motion_neon),
    COLOURS(R.string.motion_colours)
}

/** The colours offered for words and outlines; any other comes from the colour picker. */
object StickerColors {
    const val GOLD = 0xFFF5C518.toInt()
    const val PAKISTAN_GREEN = 0xFF01411C.toInt()
    const val PINK = 0xFFFF5FA2.toInt()

    val all: List<Int> = listOf(
        Color.WHITE,
        Color.BLACK,
        Color.rgb(0xFF, 0xD6, 0x0A), // yellow
        GOLD,
        Color.rgb(0xFF, 0x8A, 0x00), // orange
        Color.rgb(0xFF, 0x3B, 0x30), // red
        PINK,
        Color.rgb(0x8B, 0x5C, 0xF6), // violet
        Color.rgb(0x2F, 0x80, 0xED), // blue
        Color.rgb(0x00, 0xBF, 0xA5), // teal
        Color.rgb(0x34, 0xC7, 0x59), // green
        PAKISTAN_GREEN
    )

    /** The colours the Colours motion runs through. */
    val rainbow: List<Int> = listOf(all[5], all[4], all[2], all[10], all[9], all[8], all[7], all[6])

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
    val motion: TextMotion = TextMotion.NONE,
    /** A frame around the words or the picture. */
    val frame: StickerFrame = StickerFrame.NONE,
    /** The colour of a card or round frame. */
    val frameColor: Int = StickerColors.PAKISTAN_GREEN
)

/** [this] with [name] on a line of its own under the words. */
fun StickerLook.withName(name: String): StickerLook =
    if (name.isBlank()) this else copy(caption = "${caption.trimEnd()}\n${name.trim()}")

/** Names typed for a text sticker: each one gets its own copy of the sticker. */
object StickerNames {
    /** As many as one pack holds. */
    const val MAX = 30
    private const val MAX_LENGTH = 24
    private val SEPARATORS = Regex("[,،\\n;]")

    /** The names in [typed], split at commas (English or Urdu), semicolons and new lines. */
    fun parse(typed: String): List<String> = typed.split(SEPARATORS)
        .map { it.trim().take(MAX_LENGTH).trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(MAX)
}
