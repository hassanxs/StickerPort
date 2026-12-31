package pk.org.x.stickerport.ui.editor

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A sticker's look without its words: font, colours, outline, frame and motion, kept to use again. */
data class SavedStyle(
    val name: String,
    val font: StickerFont,
    val textColor: Int,
    val outline: Boolean,
    val outlineColor: Int,
    val motion: TextMotion,
    val frame: StickerFrame,
    val frameColor: Int
) {
    /**
     * [look] in this style, keeping its words. The font changes only when it suits the words' script,
     * so an Urdu style keeps English words readable and the other way round.
     */
    fun applyTo(look: StickerLook): StickerLook {
        val words = look.caption + look.topCaption
        val fontFits = words.isBlank() || font.isUrdu == StickerFont.hasUrduLetters(words)
        return look.copy(
            font = if (fontFits) font else look.font,
            textColor = textColor,
            outline = outline,
            outlineColor = outlineColor,
            motion = motion,
            frame = frame,
            frameColor = frameColor
        )
    }

    fun toJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("font", font.name)
        .put("textColor", textColor)
        .put("outline", outline)
        .put("outlineColor", outlineColor)
        .put("motion", motion.name)
        .put("frame", frame.name)
        .put("frameColor", frameColor)

    companion object {
        fun of(name: String, look: StickerLook) = SavedStyle(
            name, look.font, look.textColor, look.outline, look.outlineColor, look.motion, look.frame, look.frameColor
        )

        /** Null when [json] is not a style this version knows (a font or frame that went away, say). */
        fun fromJson(json: JSONObject): SavedStyle? = try {
            SavedStyle(
                name = json.getString("name"),
                font = StickerFont.valueOf(json.getString("font")),
                textColor = json.getInt("textColor"),
                outline = json.getBoolean("outline"),
                outlineColor = json.getInt("outlineColor"),
                motion = TextMotion.valueOf(json.getString("motion")),
                frame = StickerFrame.valueOf(json.getString("frame")),
                frameColor = json.getInt("frameColor")
            )
        } catch (_: JSONException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

/** The styles the user saved, newest last, kept on the phone. */
class SavedStyles(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(): List<SavedStyle> {
        val array = try {
            JSONArray(prefs.getString(KEY, null) ?: return emptyList())
        } catch (_: JSONException) {
            return emptyList()
        }
        return (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(SavedStyle::fromJson) }
    }

    val isFull: Boolean get() = all().size >= MAX

    /** Keeps [style]; one with the same name is replaced. False when there is no room. */
    fun add(style: SavedStyle): Boolean {
        val others = all().filterNot { it.name == style.name }
        if (others.size >= MAX) return false
        write(others + style)
        return true
    }

    fun remove(name: String) = write(all().filterNot { it.name == name })

    private fun write(styles: List<SavedStyle>) {
        val array = JSONArray().apply { styles.forEach { put(it.toJson()) } }
        prefs.edit { putString(KEY, array.toString()) }
    }

    companion object {
        const val MAX = 12
        private const val PREFS = "sticker_styles"
        private const val KEY = "styles"
    }
}
