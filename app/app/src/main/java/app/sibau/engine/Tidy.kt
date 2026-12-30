package app.sibau.engine

/** Light, rule-based cleanup of a transcript. */
object Tidy {
    // "um" is a word in Portuguese and German, "er" is one in German, "mm" means millimetres
    private val ENGLISH_FILLERS = Regex("""(?i)(^|[\s,])(?:um+|uh+|uhm+|erm+|ah+|hmm+|mmm+)(?=[\s,.!?]|$)[,]?""")
    private val OTHER_FILLERS = Regex("""(?i)(^|[\s,])(?:uhm*|erm+|hmm+|mmm+)(?=[\s,.!?]|$)[,]?""")
    // letters only, so phone numbers and codes keep their repeated digits
    private val REPEAT = Regex("""(?i)\b(\p{L}+)(?:\s+\1\b)+""")
    private val KEEP_REPEATS = setOf("zero", "oh", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
        "had", "that", "very", "no", "bye")
    private val SPACES = Regex("""\s{2,}""")
    private val SPACE_PUNCT = Regex("""\s+([,.!?;:])""")
    private val DOUBLE_PUNCT = Regex("""([,.!?])\s*,""")

    fun apply(text: String, removeFillers: Boolean, dictionary: List<Pair<String, String>>, language: String = "en"): String {
        var s = text
        if (removeFillers) {
            val fillers = if (language == "en") ENGLISH_FILLERS else OTHER_FILLERS
            s = fillers.replace(s) { m -> m.groupValues[1] }
            if (language == "en") s = REPEAT.replace(s) { m -> if (m.groupValues[1].lowercase() in KEEP_REPEATS) m.value else m.groupValues[1] }
        }
        for ((heard, out) in dictionary) {
            if (heard.isBlank()) continue
            val words = heard.trim().split(Regex("\\s+")).joinToString("""[\s\-]*""") { Regex.escape(it) }
            s = Regex("""(?i)(?<![\w])$words(?![\w])""").replace(s, Regex.escapeReplacement(out))
        }
        s = SPACE_PUNCT.replace(s, "$1")
        s = DOUBLE_PUNCT.replace(s, "$1")
        s = SPACES.replace(s, " ").trim().trimStart(',', ' ')
        if (s.isNotEmpty()) s = s[0].uppercaseChar() + s.substring(1)
        return s
    }

    /** The name a note gets until you give it one: its first few words. */
    fun title(note: String): String {
        val w = note.split(Regex("\\s+")).filter { it.isNotBlank() }.take(5)
        return w.joinToString(" ").trimEnd('.', ',', ';', ':', '!', '?').ifBlank { "Voice note" }
    }
}
