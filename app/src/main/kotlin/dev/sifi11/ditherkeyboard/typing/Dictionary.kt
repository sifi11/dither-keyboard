package dev.sifi11.ditherkeyboard.typing

import java.io.Reader
import java.text.Normalizer
import kotlin.math.min

/**
 * A language's words with how common they are (0..255), searched by a weighted edit distance.
 *
 * Words are kept sorted by their folded form, so neighbours share prefixes: the distance table is
 * only recomputed from the first letter that differs, and a whole run of words is skipped once their
 * shared prefix is already too far off.
 */
class Dictionary(words: List<Pair<String, Int>>) {
    private val words: Array<String>
    private val folded: Array<String>
    private val frequency: IntArray
    /** How many leading characters each folded word shares with the one before. */
    private val shared: IntArray

    init {
        val sorted = words.map { Triple(fold(it.first), it.first, it.second) }.sortedBy { it.first }
        this.words = Array(sorted.size) { sorted[it].second }
        folded = Array(sorted.size) { sorted[it].first }
        frequency = IntArray(sorted.size) { sorted[it].third }
        shared = IntArray(sorted.size) { if (it == 0) 0 else folded[it].commonPrefixWith(folded[it - 1]).length }
    }

    val size get() = words.size

    /** The word at [index], as the list writes it. */
    fun word(index: Int) = words[index]
    fun folded(index: Int) = folded[index]
    fun frequency(index: Int) = frequency[index]

    /** Where [word] is, by its exact spelling if the list has it, or else its most common one. -1 if it has neither. */
    fun index(word: String, spelling: Boolean = true): Int {
        val f = fold(word)
        var i = folded.binarySearch(f)
        if (i < 0) return -1
        while (i > 0 && folded[i - 1] == f) i--
        var best = i
        while (i < folded.size && folded[i] == f) {
            if (spelling && words[i] == word) return i
            if (frequency[i] > frequency[best]) best = i
            i++
        }
        return best
    }

    /** A dictionary word near what was typed, at [index] in the list. [cost] is how far off; [whole] is false when it only starts that way. */
    data class Match(val index: Int, val word: String, val frequency: Int, val cost: Float, val whole: Boolean, val score: Float)

    /** Every spelling whose folded form is exactly [typed]'s. */
    fun exact(typed: String): List<String> {
        val f = fold(typed)
        var i = folded.binarySearch(f)
        if (i < 0) return emptyList()
        while (i > 0 && folded[i - 1] == f) i--
        val out = ArrayList<String>()
        while (i < folded.size && folded[i] == f) out += words[i++]
        return out
    }

    /** The best [limit] words for [typed] going by spelling and how common they are, best first. */
    fun search(typed: String, slips: Slips, taps: List<Tap?> = emptyList(), limit: Int = 6): List<Match> {
        val t = fold(typed)
        val n = t.length
        if (n == 0 || n > MAX_LENGTH) return emptyList()
        val max = limitFor(n)
        val slip = slips.costs(t, taps, typed.lowercase())

        val rows = Array(MAX_LENGTH + 2) { FloatArray(n + 1) }
        for (j in 1..n) rows[0][j] = rows[0][j - 1] + extra(t, j - 1)
        // prefix[d]: the cheapest way all of [typed] matches the first 1..d letters, for completions.
        val prefix = FloatArray(MAX_LENGTH + 2) { Float.MAX_VALUE }
        // low[d]: the cheapest entry of rows[d].
        val low = FloatArray(MAX_LENGTH + 2)
        var valid = 0
        var dead = Int.MAX_VALUE
        val best = ArrayList<Match>(limit + 1)

        for (i in words.indices) {
            val common = shared[i]
            if (common >= dead) continue
            dead = Int.MAX_VALUE
            val w = folded[i]
            if (w.length > MAX_LENGTH) {
                valid = min(valid, common)
                continue
            }
            var d = min(common, valid)
            while (d < w.length) {
                val c = w[d]
                val row = rows[d + 1]
                val above = rows[d]
                row[0] = above[0] + missing(w, d)
                var lowest = row[0]
                for (j in 1..n) {
                    val k = t[j - 1]
                    var v = above[j - 1] + (if (k == c) 0f else slip(slip, j - 1, c)) + if (k != c && d == 0 && j == 1) FIRST else 0f
                    v = min(v, above[j] + missing(w, d))
                    v = min(v, row[j - 1] + extra(t, j - 1))
                    if (d > 0 && j > 1 && k == w[d - 1] && t[j - 2] == c && k != c) v = min(v, rows[d - 1][j - 2] + SWAP)
                    row[j] = v
                    if (v < lowest) lowest = v
                }
                // A swap reaches past the next row, so the row above still counts for one more letter.
                val reachable = min(lowest, low[d] + SWAP)
                d++
                low[d] = lowest
                prefix[d] = min(prefix[d - 1], row[n])
                if (reachable > max && prefix[d] > COMPLETION) {
                    dead = d
                    break
                }
            }
            valid = d
            if (dead != Int.MAX_VALUE || frequency[i] == 0) continue

            val whole = rows[w.length][n]
            val start = prefix[w.length]
            val left = w.length - n
            val common255 = frequency[i] / 255f
            val match = when {
                whole <= max -> Match(i, words[i], frequency[i], whole, true, common255 - whole * 0.9f)
                left > 0 && start <= COMPLETION -> Match(i, words[i], frequency[i], start, false, common255 - 0.12f - start * 1.2f - left * 0.015f)
                else -> continue
            }
            if (best.size < limit || match.score > best.last().score) {
                val at = best.indexOfFirst { it.score < match.score }.let { if (it < 0) best.size else it }
                best.add(at, match)
                if (best.size > limit) best.removeAt(limit)
            }
        }
        return best
    }

    companion object {
        const val MAX_LENGTH = 24
        private const val SWAP = 0.5f
        private const val FIRST = 0.3f
        private const val COMPLETION = 0.6f

        /** The most a word of [length] letters may be off by. */
        fun limitFor(length: Int) = when {
            length <= 1 -> 0.3f
            length <= 3 -> 0.7f
            length <= 6 -> 1.1f
            else -> 1.7f
        }

        /** The cost of a letter in the word that wasn't typed. Apostrophes are nearly free, and so is the second of a double. */
        private fun missing(w: String, i: Int) = if (w[i] == '\'') 0.15f else if (i > 0 && w[i - 1] == w[i]) 0.3f else 0.8f

        /** The cost of a typed letter the word doesn't have. */
        private fun extra(t: String, i: Int) = if (i > 0 && t[i - 1] == t[i]) 0.45f else 0.8f

        private fun slip(costs: FloatArray, at: Int, meant: Char): Float {
            val slot = Letters.slot(meant)
            return if (slot < 0) Slips.FAR else costs[at * Letters.SLOTS + slot]
        }

        private val marks = Regex("\\p{Mn}+")

        /** Lower case, without accents. "й" isn't an accented "и" but a letter of its own. The same as fold in tools/languages.py. */
        fun fold(word: String): String {
            val lower = word.lowercase().replace('’', '\'')
            if (lower.all { it.code < 128 }) return lower
            val single = lower.replace("ß", "ss").replace("œ", "oe").replace("æ", "ae")
            return Normalizer.normalize(single, Normalizer.Form.NFD).replace("и\u0306", "й").replace(marks, "")
        }

        /** Reads "word<TAB>frequency" lines, as tools/build-words.py writes them. */
        fun read(reader: Reader) = Dictionary(
            reader.useLines { lines ->
                lines.mapNotNull { line ->
                    val tab = line.indexOf('\t')
                    if (tab <= 0) null else line.substring(0, tab) to line.substring(tab + 1).toInt()
                }.toList()
            },
        )
    }
}
