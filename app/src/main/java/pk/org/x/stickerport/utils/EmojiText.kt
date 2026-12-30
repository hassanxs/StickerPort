package pk.org.x.stickerport.utils

import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.icu.text.BreakIterator

/** WhatsApp wants one to three emojis per sticker; it uses them to suggest stickers while people type. */
object EmojiText {
    const val MAX_EMOJIS = 3

    private const val REGIONAL_INDICATOR_FIRST = 0x1F1E6
    private const val REGIONAL_INDICATOR_LAST = 0x1F1FF
    private const val KEYCAP = 0x20E3
    private const val VARIATION_EMOJI = 0xFE0F

    /** The emojis in [text], whole (flags, skin tones, families), in order; other characters are dropped. */
    fun parse(text: String): List<String> {
        val breaks = BreakIterator.getCharacterInstance().apply { setText(text) }
        val found = mutableListOf<String>()
        var start = breaks.first()
        var end = breaks.next()
        while (end != BreakIterator.DONE) {
            val cluster = text.substring(start, end)
            if (isEmoji(cluster)) found += cluster
            start = end
            end = breaks.next()
        }
        return found
    }

    /** At most [MAX_EMOJIS] emojis from [text], as stored: comma-separated, the way WhatsApp reads them. */
    fun toStored(text: String): String = parse(text).take(MAX_EMOJIS).joinToString(",")

    /** Stored emojis back to what people see, without the commas. */
    fun fromStored(stored: String): String = stored.split(',').filter { it.isNotBlank() }.joinToString("")

    private fun isEmoji(cluster: String): Boolean {
        val points = cluster.codePoints().toArray()
        if (points.isEmpty()) return false
        val first = points[0]
        return UCharacter.hasBinaryProperty(first, UProperty.EXTENDED_PICTOGRAPHIC) ||
            first in REGIONAL_INDICATOR_FIRST..REGIONAL_INDICATOR_LAST ||
            KEYCAP in points ||
            (VARIATION_EMOJI in points && UCharacter.hasBinaryProperty(first, UProperty.EMOJI))
    }
}
