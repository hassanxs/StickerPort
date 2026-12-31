package pk.org.x.stickerport.data.emoji

import pk.org.x.stickerport.utils.EmojiText

/**
 * Words to emojis: English, Roman Urdu and Urdu words people put on stickers, and the labels ML Kit
 * gives pictures. Small on purpose; a word that is not here simply suggests nothing.
 */
object EmojiWords {

    private const val MAX = 3

    private val WORDS: Map<String, String> = buildMap {
        fun add(emoji: String, vararg words: String) = words.forEach { put(it, emoji) }
        add("❤️", "love", "heart", "pyar", "pyaar", "mohabbat", "ishq", "jaan", "پیار", "محبت", "عشق", "جان", "دل")
        add("😂", "lol", "haha", "hahaha", "lmao", "funny", "hasi", "ہاہا", "ہنسی")
        add("😍", "cute", "beautiful", "pretty", "khoobsurat", "pyari", "پیاری", "خوبصورت")
        add("🤩", "wow", "amazing", "awesome", "kamal", "kamaal", "zabardast", "کمال", "زبردست", "واہ")
        add("👍", "ok", "okay", "yes", "haan", "han", "theek", "done", "ہاں", "ٹھیک")
        add("👎", "no", "nahi", "nahin", "نہیں")
        add("🙏", "thanks", "thank", "shukriya", "please", "sorry", "maaf", "شکریہ", "معاف", "مہربانی")
        add("👋", "hi", "hello", "hey", "bye", "salam", "salaam", "assalam", "سلام", "خداحافظ")
        add("😢", "sad", "cry", "udaas", "rona", "اداس", "رونا", "افسوس")
        add("😠", "angry", "mad", "gussa", "ghussa", "غصہ")
        add("😴", "sleep", "sleepy", "tired", "neend", "نیند", "تھکا")
        add("🎉", "congrats", "congratulations", "party", "mubarak", "mubarakbad", "مبارک", "مبارکباد")
        add("🎂", "birthday", "سالگرہ")
        add("🌙", "night", "eid", "ramzan", "ramadan", "chand", "رات", "عید", "رمضان", "چاند")
        add("☀️", "morning", "sun", "subah", "صبح", "سورج")
        add("🔥", "fire", "lit", "hot", "aag", "آگ")
        add("😎", "cool", "boss", "swag")
        add("🤔", "hmm", "think", "why", "kyun", "kyon", "کیوں", "سوچ")
        add("😱", "omg", "shock", "shocked", "uff", "اف")
        add("🍵", "chai", "tea", "چائے")
        add("🍔", "food", "hungry", "bhook", "khana", "کھانا", "بھوک")
        add("💯", "100", "perfect", "bilkul", "بالکل")
        add("🤲", "ameen", "amen", "dua", "آمین", "دعا")
        add("🇵🇰", "pakistan", "پاکستان")
        add("🏏", "cricket", "کرکٹ")
    }

    private val LABELS: Map<String, String> = buildMap {
        fun add(emoji: String, vararg labels: String) = labels.forEach { put(it.lowercase(), emoji) }
        add("😄", "Smile", "Fun", "Laugh")
        add("🐱", "Cat")
        add("🐶", "Dog")
        add("🐦", "Bird")
        add("🐟", "Fish")
        add("🐴", "Horse")
        add("🌸", "Flower", "Petal")
        add("🌳", "Tree", "Plant", "Garden")
        add("🎂", "Cake", "Birthday")
        add("🍕", "Pizza")
        add("🍔", "Food", "Hamburger", "Cheeseburger", "Fast food")
        add("☕", "Cup", "Coffee", "Tea")
        add("🍦", "Ice cream", "Dessert")
        add("🍬", "Candy", "Cookie")
        add("🚗", "Car", "Vehicle")
        add("🚲", "Bicycle")
        add("✈️", "Airplane", "Aircraft")
        add("🌅", "Sunset", "Sky")
        add("🌙", "Moon", "Night")
        add("⭐", "Star")
        add("🔥", "Fire", "Bonfire", "Flame")
        add("🎆", "Fireworks")
        add("🎈", "Balloon")
        add("🎉", "Party", "Event", "Celebration")
        add("💃", "Dance")
        add("🎸", "Guitar", "Musical instrument", "Music")
        add("👶", "Baby", "Child")
        add("😎", "Sunglasses", "Cool")
        add("🧔", "Beard", "Moustache")
        add("🎩", "Hat", "Cap")
        add("🦸", "Superhero")
        add("🧸", "Toy", "Stuffed toy", "Teddy bear")
        add("📱", "Mobile phone", "Phone")
        add("💻", "Computer", "Laptop")
        add("⚽", "Football", "Soccer", "Sports", "Ball")
        add("🏏", "Cricket")
        add("💪", "Muscle", "Sportswear")
        add("💍", "Jewellery", "Ring", "Wedding")
        add("🏖️", "Beach", "Sea", "Ocean")
        add("❄️", "Snow")
        add("💐", "Bouquet")
        add("❤️", "Love", "Heart")
    }

    /** Emojis for [text]: the emojis typed in it first, then those its words call up, at most three. */
    fun forWords(text: String): List<String> {
        val typed = EmojiText.parse(text)
        val words = text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        return (typed + words.mapNotNull { WORDS[it] }).distinct().take(MAX)
    }

    /** The emoji for an ML Kit label such as "Cat", or null. */
    fun forLabel(label: String): String? = LABELS[label.lowercase()]
}
