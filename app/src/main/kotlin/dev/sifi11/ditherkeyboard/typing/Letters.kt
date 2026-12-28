package dev.sifi11.ditherkeyboard.typing

/** Numbers the letters folded words are made of, for tables with a place for each: ASCII, then Russian. */
internal object Letters {
    const val SLOTS = 128 + 32

    /** Where [c] goes, or -1 for a letter that has no place. */
    fun slot(c: Char) = when (c) {
        in '\u0000'..'\u007f' -> c.code
        in 'а'..'я' -> 128 + (c - 'а')
        else -> -1
    }
}
