package app.sibau.engine

/** Light, rule-based cleanup of a transcript. */
object Tidy {
    private val FILLERS = Regex("""(?i)(^|[\s,])(?:um+|uh+|uhm+|erm+|er|ah+|hmm+|mm+)(?=[\s,.!?]|$)[,]?""")
    private val REPEAT = Regex("""(?i)\b(\w+)(?:\s+\1\b)+""")
    private val SPACES = Regex("""\s{2,}""")
    private val SPACE_PUNCT = Regex("""\s+([,.!?;:])""")
    private val DOUBLE_PUNCT = Regex("""([,.!?])\s*,""")

    fun apply(text: String, removeFillers: Boolean, dictionary: List<Pair<String, String>>): String {
        var s = text
        if (removeFillers) {
            s = FILLERS.replace(s) { m -> m.groupValues[1].let { if (it == ",") "," else it } }
            s = REPEAT.replace(s) { it.groupValues[1] }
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
