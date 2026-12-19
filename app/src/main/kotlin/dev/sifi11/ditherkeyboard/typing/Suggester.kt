package dev.sifi11.ditherkeyboard.typing

/** A word on the strip. [fix] marks the one the space bar will put in. */
data class Suggestion(val text: String, val fix: Boolean = false)

/** Turns dictionary matches into what the strip shows and what autocorrect does. */
class Suggester(private val dictionary: Dictionary, private val neighbours: Set<Pair<Char, Char>>) {
    /** Words the user put back after a correction, in lower case. They are left alone from then on. */
    var kept: Set<String> = emptySet()

    /** The word to replace [typed] with, or null to leave it. */
    fun correction(typed: String): String? = if (fixed(typed)) null else correct(typed, dictionary.search(typed, neighbours))

    fun suggest(typed: String): List<Suggestion> {
        if (typed.isEmpty()) return emptyList()
        val matches = dictionary.search(typed, neighbours)
        val fix = if (fixed(typed)) null else correct(typed, matches)
        val out = LinkedHashMap<String, Suggestion>()
        out[typed] = Suggestion(typed)
        if (fix != null) out[fix] = Suggestion(fix, fix = true)
        for (m in matches) {
            val word = cased(typed, m.word)
            if (out.size < 3 && word !in out) out[word] = Suggestion(word)
        }
        return out.values.toList()
    }

    private fun fixed(typed: String) = typed.lowercase() in kept || typed.length > Dictionary.MAX_LENGTH

    private fun correct(typed: String, matches: List<Dictionary.Match>): String? {
        val known = dictionary.exact(typed)
        if (known.isNotEmpty()) {
            // A real word stays, unless it is only ever written with a capital or an accent ("i", "monday").
            if (known.any { it.equals(typed, ignoreCase = true) && (it == it.lowercase() || typed != typed.lowercase()) }) return null
            return cased(typed, known.first()).takeIf { it != typed }
        }
        // Mixed case such as "iPhone" or "GitHub" is deliberate.
        if (typed.drop(1).any { it.isUpperCase() } && typed != typed.uppercase()) return null
        if (typed.length < 2) return null
        val best = matches.firstOrNull { it.whole } ?: return null
        if (best.frequency < 70) return null
        return cased(typed, best.word).takeIf { it != typed }
    }

    companion object {
        /** [word] capitalised the way [typed] is. */
        fun cased(typed: String, word: String): String = when {
            typed.length > 1 && typed.any { it.isLetter() } && typed == typed.uppercase() -> word.uppercase()
            typed.firstOrNull()?.isUpperCase() == true -> word.replaceFirstChar { it.uppercase() }
            else -> word
        }
    }
}
