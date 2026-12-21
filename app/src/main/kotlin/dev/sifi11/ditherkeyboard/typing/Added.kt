package dev.sifi11.ditherkeyboard.typing

/** Words the user adds to the dictionary by hand. */
object Added {
    /** [text] as a word that can be added, or null if it couldn't be typed as one: letters and apostrophes, starting with a letter. */
    fun word(text: String): String? = text.trim().replace('’', '\'')
        .takeIf { w -> w.length in 2..Dictionary.MAX_LENGTH && w.first().isLetter() && w.all { it.isLetter() || it == '\'' } }

    /** [words] with [word] in it once, spelled this way, in alphabetical order. */
    fun with(words: List<String>, word: String) = (without(words, word) + word).sortedBy(Dictionary::fold)

    /** [words] without [word], however it is written. */
    fun without(words: List<String>, word: String): List<String> {
        val folded = Dictionary.fold(word)
        return words.filter { Dictionary.fold(it) != folded }
    }
}
