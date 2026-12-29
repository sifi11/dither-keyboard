package dev.sifi11.ditherkeyboard.typing

/** The two words before the one being typed. Either can be [START] of a sentence, or a [NUMBER]. */
data class Context(val first: String = START, val second: String = START) {
    /** The context of the word after [word]. */
    fun then(word: String) = Context(second, word)

    companion object {
        const val START = ""
        const val NUMBER = "0"
        /** How much text before the cursor is enough to find both words. */
        const val WINDOW = 64

        private val token = Regex("[\\p{L}\\p{M}]+(?:'[\\p{L}\\p{M}]+)*|\\d+|[.!?\\n]+")

        /** How much text before the cursor is enough to find the sentence so far, and how many of its last words count. */
        const val SENTENCE_WINDOW = 400
        private const val SENTENCE = 16

        /** The words of the sentence so far, at the end of [text], which is the last [SENTENCE_WINDOW] characters or fewer if there are no more. */
        fun sentence(text: String): List<String> {
            val tokens = token.findAll(text.replace('’', '\'')).map { it.value }.toList()
            // The first word may have been cut short.
            return (if (text.length >= SENTENCE_WINDOW) tokens.drop(1) else tokens).takeLastWhile { it[0] !in ".!?\n" }.filter { !it[0].isDigit() }.takeLast(SENTENCE)
        }

        /** Reads the context from [text], the last [WINDOW] characters before the word, or fewer if there are no more. */
        fun of(text: String): Context {
            var tokens = token.findAll(text.replace('’', '\'')).map {
                when {
                    it.value[0] in ".!?\n" -> START
                    it.value[0].isDigit() -> NUMBER
                    else -> it.value
                }
            }.toList()
            // The first word may have been cut short.
            if (text.length >= WINDOW) tokens = tokens.drop(1)
            val second = tokens.lastOrNull() ?: START
            val first = if (second == START) START else tokens.getOrNull(tokens.size - 2) ?: START
            return Context(first, second)
        }
    }
}
