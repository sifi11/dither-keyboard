package dev.sifi11.ditherkeyboard.typing

/** A finished word the cursor is in or beside: the part [before] the cursor and the part [after] it. */
data class Touched(val before: String, val after: String) {
    val word get() = before + after

    companion object {
        /** Reads the word from the text on either side of the cursor, or null if there is none or it is part of something like an address. */
        fun of(before: String, after: String): Touched? {
            var head = before.takeLastWhile(::inWord)
            var tail = after.takeWhile(::inWord)
            if (head.length + tail.length > Dictionary.MAX_LENGTH) return null
            if (before.getOrNull(before.length - head.length - 1)?.let { it.isDigit() || it in "@#_/\\.&~$" } == true) return null
            val next = after.getOrNull(tail.length)
            if (next != null && (next.isDigit() || next in "@_/\\&~")) return null
            // A full stop or colon ends a sentence, unless more follows straight on ("example.com").
            if (next != null && next in ".:" && after.getOrNull(tail.length + 1)?.let { it.isLetterOrDigit() || it == '/' } == true) return null
            // Quotes around the word aren't part of it.
            val whole = head + tail
            val opening = whole.takeWhile(::quote).length
            val closing = whole.takeLastWhile(::quote).length
            if (opening > head.length || closing > tail.length) return null
            head = head.drop(opening)
            tail = tail.dropLast(closing)
            return if (head.isEmpty() && tail.isEmpty()) null else Touched(head, tail)
        }

        private fun quote(c: Char) = c == '\'' || c == '’'
        private fun inWord(c: Char) = c.isLetter() || quote(c) || c.category == CharCategory.NON_SPACING_MARK
    }
}
