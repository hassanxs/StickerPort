package pk.org.x.stickerport.data.urdu

/**
 * Roman Urdu to Urdu script: "yaar kamal ho gaya" becomes "یار کمال ہو گیا". Words in
 * [RomanUrduWords] come out exactly; others are spelled out by rules, which get common words close
 * and leave the rest for the Urdu keys to fix.
 */
object RomanUrdu {

    private val words: Map<String, String> by lazy {
        buildMap {
            RomanUrduWords.LIST.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
                val parts = line.split(' ')
                val urdu = parts.first().replace('_', ' ')
                parts.drop(1).forEach { roman -> putIfAbsent(roman.lowercase(), urdu) }
            }
        }
    }

    private val LATIN_WORD = Regex("[A-Za-z]+")
    private val PUNCTUATION = mapOf('?' to '؟', ',' to '،', ';' to '؛')

    /** True when most Latin words in [text] are Roman Urdu, and at least one could not be English. */
    fun looksRomanUrdu(text: String): Boolean {
        val found = LATIN_WORD.findAll(text).map { it.value.lowercase() }.toList()
        if (found.isEmpty()) return false
        val known = found.filter { it in words }
        val telling = known.count { it !in RomanUrduWords.ENGLISH_TOO }
        return telling >= 1 && known.size * 2 >= found.size
    }

    /** [text] with every Latin word in Urdu script, and ? , ; as ؟ ، ؛. Everything else stays. */
    fun convert(text: String): String {
        val urdu = LATIN_WORD.replace(text) { match ->
            val word = match.value.lowercase()
            words[word] ?: spell(word)
        }
        return urdu.map { PUNCTUATION[it] ?: it }.joinToString("")
    }

    /** Spells a Latin word in Urdu letters by rule: long vowels are written, short ones mostly left out. */
    internal fun spell(word: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < word.length) {
            val pair = word.substring(i, minOf(i + 2, word.length))
            val used = when {
                pair.length == 2 && pair in VOWELS -> 2.also { out.append(vowel(pair, i == 0, i + 2 >= word.length, out)) }
                pair.length == 2 && pair in DIGRAPHS -> 2.also { out.append(DIGRAPHS.getValue(pair)) }
                pair.length == 2 && pair[0] == pair[1] && pair[0] in CONSONANTS -> 2.also { out.append(CONSONANTS.getValue(pair[0])) }
                else -> 1.also { out.append(letter(word[i], i == 0, i + 1 >= word.length, out)) }
            }
            i += used
        }
        return out.toString()
    }

    private fun letter(c: Char, atStart: Boolean, atEnd: Boolean, out: StringBuilder): String = when {
        c.toString() in VOWELS -> vowel(c.toString(), atStart, atEnd, out)
        c == 'n' && atEnd && out.isNotEmpty() && out.last() in LONG_VOWELS -> "ں"
        else -> CONSONANTS[c]?.toString() ?: c.toString()
    }

    private fun vowel(key: String, atStart: Boolean, atEnd: Boolean, out: StringBuilder): String {
        val spelling = VOWELS.getValue(key)
        val letters = when {
            atStart -> spelling.start
            atEnd -> spelling.end
            else -> spelling.middle
        }
        // "yeh" is یہ, not ییہ: a vowel the letter before already sounds is not written again
        val sounded = letters.length == 1 && out.lastOrNull() == letters[0]
        return if (sounded) "" else letters
    }

    /** How a vowel is written at the start of a word, inside it and at its end. */
    private data class Spelling(val start: String, val middle: String, val end: String)

    private val VOWELS = mapOf(
        "aa" to Spelling("آ", "ا", "ا"),
        "ai" to Spelling("اے", "ی", "ے"),
        "ay" to Spelling("اے", "ی", "ے"),
        "au" to Spelling("او", "و", "و"),
        "aw" to Spelling("او", "و", "و"),
        "ee" to Spelling("ای", "ی", "ی"),
        "ii" to Spelling("ای", "ی", "ی"),
        "ei" to Spelling("ای", "ی", "ی"),
        "oo" to Spelling("او", "و", "و"),
        "uu" to Spelling("او", "و", "و"),
        "a" to Spelling("ا", "", "ا"),
        "i" to Spelling("ا", "", "ی"),
        "u" to Spelling("ا", "", "و"),
        "e" to Spelling("ا", "ی", "ے"),
        "o" to Spelling("او", "و", "و")
    )

    private val LONG_VOWELS = setOf('ا', 'ی', 'و', 'ے')

    private val DIGRAPHS = mapOf(
        "kh" to "خ", "gh" to "غ", "sh" to "ش", "ch" to "چ", "zh" to "ژ",
        "th" to "تھ", "ph" to "پھ", "bh" to "بھ", "dh" to "دھ", "jh" to "جھ"
    )

    private val CONSONANTS = mapOf(
        'b' to 'ب', 'p' to 'پ', 't' to 'ت', 'j' to 'ج', 'd' to 'د', 'r' to 'ر', 'z' to 'ز', 's' to 'س',
        'f' to 'ف', 'q' to 'ق', 'k' to 'ک', 'g' to 'گ', 'l' to 'ل', 'm' to 'م', 'n' to 'ن', 'h' to 'ہ', 'w' to 'و',
        'v' to 'و', 'y' to 'ی', 'c' to 'ک', 'x' to 'ک'
    )
}
