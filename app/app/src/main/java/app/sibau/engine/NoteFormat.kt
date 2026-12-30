package app.sibau.engine

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** How notes look once they leave Sibau: Markdown, plain text or a spreadsheet (CSV). */
object NoteFormat {
    class Item(val title: String, val text: String, val created: Long)

    val names = listOf("Markdown", "Text", "CSV")
    const val CSV = 2

    fun extension(format: Int) = listOf("md", "txt", "csv")[format]
    fun mime(format: Int) = listOf("text/markdown", "text/plain", "text/csv")[format]

    private val UNSAFE = Regex("""[\\/:*?"<>|#^\[\]\p{Cntrl}]+""")
    private fun date(pattern: String, t: Long) = SimpleDateFormat(pattern, Locale.US).format(Date(t))

    /** One file per note (Markdown or text). The time keeps names unique and stable between exports. */
    fun fileName(n: Item, format: Int): String {
        val title = n.title.replace(UNSAFE, " ").trim().trim('.').take(60).trim().ifBlank { "Voice note" }
        return "$title (${date("yyyy-MM-dd HH.mm.ss", n.created)}).${extension(format)}"
    }

    fun single(n: Item, format: Int): String =
        if (format == 0) "---\ncreated: ${date("yyyy-MM-dd'T'HH:mm:ss", n.created)}\nsource: Sibau\n---\n\n${n.text}\n"
        else "${n.title}\n${date("d MMM yyyy, HH:mm", n.created)}\n\n${n.text}\n"

    /** Every note in one file. */
    fun all(notes: List<Item>, format: Int): String = when (format) {
        0 -> notes.joinToString("\n---\n\n") { "# ${it.title}\n${date("d MMM yyyy, HH:mm", it.created)}\n\n${it.text}\n" }
        1 -> notes.joinToString("\n----------\n\n") { single(it, 1) }
        // the byte order mark makes Excel read accents and other scripts correctly
        else -> "\uFEFFDate,Name,Note\r\n" + notes.joinToString("") {
            listOf(date("yyyy-MM-dd HH:mm:ss", it.created), it.title, it.text).joinToString(",") { c -> cell(c) } + "\r\n"
        }
    }

    private fun cell(value: String): String {
        // a leading = + - @ would be run as a formula by spreadsheet apps
        val safe = if (value.isNotEmpty() && value[0] in "=+-@") "'$value" else value
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }
}
