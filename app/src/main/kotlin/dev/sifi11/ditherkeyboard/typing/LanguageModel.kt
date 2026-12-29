package dev.sifi11.ditherkeyboard.typing

import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.math.exp

/**
 * How likely each word is after the two before it, from counts of real sentences. A word never seen
 * after both falls back to how often it follows the last one, then to how common it is. Words are
 * their positions in [Dictionary]. tools/build-model.py makes the file and describes it.
 */
class LanguageModel(data: ByteBuffer) {
    /** How many words it knows, which must be the dictionary's. */
    val size: Int
    private val alone: ByteArray
    private val left: ByteArray
    private val starts: IntArray
    private val follow: ShortArray
    private val chance: ByteArray
    private val contexts: IntArray
    private val left3: ByteArray
    private val starts3: IntArray
    private val follow3: ShortArray
    private val chance3: ByteArray
    /** Which words come up in the same sentence: for each, where those after it in the list start. Empty in a model from before there were any. */
    private val partners: IntArray
    private val partner: ShortArray
    private val bond: ByteArray

    init {
        require(data.int == MAGIC) { "Not a language model" }
        size = data.int
        val pairs = data.int
        val pairsOfWords = data.int
        val triples = data.int
        fun bytes(n: Int) = ByteArray(n).also { data.get(it) }
        fun ints(n: Int) = IntArray(n).also { data.asIntBuffer().get(it); data.position(data.position() + n * 4) }
        fun shorts(n: Int) = ShortArray(n).also { data.asShortBuffer().get(it); data.position(data.position() + n * 2) }
        alone = bytes(size)
        left = bytes(size + 1)
        starts = ints(size + 2)
        follow = shorts(pairs)
        chance = bytes(pairs)
        contexts = ints(pairsOfWords)
        left3 = bytes(pairsOfWords)
        starts3 = ints(pairsOfWords + 1)
        follow3 = shorts(triples)
        chance3 = bytes(triples)
        val together = if (data.hasRemaining()) data.int else 0
        partners = IntArray(if (together > 0) size + 1 else 0)
        if (together > 0) shorts(size).forEachIndexed { i, n -> partners[i + 1] = partners[i] + (n.toInt() and 0xffff) }
        partner = shorts(together)
        bond = bytes(together)
    }

    /** The word that stands for the start of a sentence. */
    val start get() = size

    fun alone(word: Int) = if (word in 0 until size) P[alone[word].toInt() and 255] else 0f

    /**
     * How likely [word] is after [first] and [second], any of which may be [UNKNOWN]. [extra] is how much
     * more common the word is for this user than for everyone.
     */
    fun chance(first: Int, second: Int, word: Int, extra: Float = 0f): Float {
        var share = 1f
        val context = context(first, second)
        if (context >= 0) {
            share = P[left3[context].toInt() and 255]
            val i = find(follow3, starts3[context], starts3[context + 1], word)
            if (i >= 0) return P[chance3[i].toInt() and 255] + share * extra
        }
        if (second in 0..size) {
            val i = find(follow, starts[second], starts[second + 1], word)
            val rest = P[left[second].toInt() and 255]
            if (i >= 0) return share * (P[chance[i].toInt() and 255] + rest * extra)
            share *= rest
        }
        return share * (alone(word) + extra)
    }

    /** Calls [each] with every word seen after [first] and [second], or after [second]. A word can come twice. */
    fun followers(first: Int, second: Int, each: (Int) -> Unit) {
        val context = context(first, second)
        if (context >= 0) for (i in starts3[context] until starts3[context + 1]) each(follow3[i].toInt() and 0xffff)
        if (second in 0..size) for (i in starts[second] until starts[second + 1]) each(follow[i].toInt() and 0xffff)
    }

    /** How much likelier [a] makes [b] anywhere in the same sentence, as a natural logarithm. 0 if it says nothing. */
    fun together(a: Int, b: Int): Float {
        val low = minOf(a, b)
        val high = maxOf(a, b)
        if (partners.isEmpty() || low < 0 || high >= size || low == high) return 0f
        val i = find(partner, partners[low], partners[low + 1], high)
        return if (i < 0) 0f else (bond[i].toInt() and 255) / BOND
    }

    private fun context(first: Int, second: Int): Int {
        if (first !in 0..size || second !in 0 until size) return -1
        val key = (first shl 16 or second) xor Int.MIN_VALUE
        var low = 0
        var high = contexts.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val at = contexts[mid] xor Int.MIN_VALUE
            if (at == key) return mid
            if (at < key) low = mid + 1 else high = mid - 1
        }
        return -1
    }

    private fun find(words: ShortArray, from: Int, to: Int, word: Int): Int {
        var low = from
        var high = to - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val at = words[mid].toInt() and 0xffff
            if (at == word) return mid
            if (at < word) low = mid + 1 else high = mid - 1
        }
        return -1
    }

    companion object {
        const val UNKNOWN = -1
        private const val MAGIC = 0x444B4C31
        private const val BOND = 28f
        /** What each stored byte stands for. */
        private val P = FloatArray(256) { exp(-it / 14f) }

        fun read(stream: InputStream) = LanguageModel(ByteBuffer.wrap(stream.use { it.readBytes() }))
    }
}
