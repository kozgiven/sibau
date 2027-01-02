package app.sibau

import android.os.SystemClock
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo

/** Finds the text box on screen, and works out whether it still holds what Sibau typed. */
object BoxFinder {
    /** Some apps draw their own boxes and only say that text can be set. */
    fun takesText(n: AccessibilityNodeInfo) = n.isEditable || (n.isFocused && n.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT })

    /**
     * The box with the cursor under [root]. With the [keyboard] open there must be a box in use, so if none
     * says it has the cursor and there is only one, it's that one.
     */
    fun find(root: AccessibilityNodeInfo, keyboard: Boolean): AccessibilityNodeInfo? {
        val until = SystemClock.uptimeMillis() + 400   // a huge page must not hold up the recording
        val queue = ArrayDeque(listOf(root))
        var only: AccessibilityNodeInfo? = null
        var boxes = 0; var seen = 0
        while (queue.isNotEmpty() && seen++ < 3000 && SystemClock.uptimeMillis() < until) {
            val n = queue.removeFirst()
            if (takesText(n)) {
                if (n.isFocused) return n
                if (n.isVisibleToUser) { boxes++; only = n }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.addLast(it) }
        }
        return only.takeIf { keyboard && boxes == 1 && queue.isEmpty() }
    }

    /** False for passwords and for things that aren't text boxes. */
    fun plainText(type: Int): Boolean {
        val v = type and InputType.TYPE_MASK_VARIATION
        return when (type and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> v != InputType.TYPE_TEXT_VARIATION_PASSWORD && v != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD &&
                v != InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> v != InputType.TYPE_NUMBER_VARIATION_PASSWORD
            InputType.TYPE_NULL -> false
            else -> true
        }
    }

    enum class Box { OURS, BEHIND, CHANGED }
    /** [now] is what the box says; [last] is what we put there and [earlier] what it held before that. */
    fun state(now: String, last: String, earlier: String) = if (same(now, last)) Box.OURS else if (same(now, earlier)) Box.BEHIND else Box.CHANGED

    /** Web pages change spaces and add invisible marks; that isn't you editing. */
    fun same(a: String, b: String) = bare(a) == bare(b)
    private fun bare(s: String) = s.filterNot { it.isWhitespace() || it == '\u200B' || it == '\uFEFF' || it == '\u00A0' }

    /** [now] with our [words] swapped for [text]; null unless they are in there exactly once. */
    fun swap(now: String, words: String, text: String): String? {
        val w = words.trim()
        val at = now.indexOf(w)
        if (w.isEmpty() || at < 0 || now.indexOf(w, at + 1) >= 0) return null
        return now.replaceRange(at, at + w.length, text.trim())
    }
}
