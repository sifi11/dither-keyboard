package dev.sifi11.ditherkeyboard.typing

/** Tells where sentences start, for the many fields that don't ask Android for capitals themselves. */
object Sentences {
    /** How much text before the cursor is enough to tell. */
    const val WINDOW = 64

    /**
     * Whether a letter after [before] starts a sentence. The start of the field only counts in [prose]:
     * a short field may be for a user name or a search, but whatever follows a full stop is a sentence.
     */
    fun start(before: String, prose: Boolean): Boolean {
        val text = before.trimEnd { it in OPENING }
        if (text.isBlank()) return prose
        val gap = text.takeLastWhile { it.isWhitespace() }
        if (gap.isEmpty()) return false
        if ('\n' in gap) return true
        val ended = text.dropLast(gap.length).trimEnd { it in CLOSING }
        return when (ended.lastOrNull()) {
            '!', '?' -> true
            // Not after "e.g." or "...".
            '.' -> '.' !in ended.dropLast(1).takeLastWhile { it.isLetter() || it == '.' }
            else -> false
        }
    }

    private const val OPENING = "\"'“‘([{¿¡"
    private const val CLOSING = "\"'”’)]}"
}
