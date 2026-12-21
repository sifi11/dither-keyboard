package dev.sifi11.ditherkeyboard.typing

import java.io.Reader
import java.io.Writer

/**
 * What the user types: how often they use each word, and which words they put after which. It leans
 * the language model towards them, and holds the words it doesn't have. When it is full every count is
 * halved, so old habits fade and one-offs go. Safe to use from any thread.
 */
class Personal {
    /** [form] is how the word was last written, for words the dictionary doesn't have. */
    private class Word(var form: String, var count: Int)
    private class Followers(var total: Int = 0, val counts: HashMap<String, Int> = HashMap()) {
        /** The more different words have come here, the likelier the next is another new one, so the more [everyone] counts. */
        fun chance(word: String, everyone: Float, trust: Float): Float {
            val others = trust + 2 * counts.size
            return ((counts[word] ?: 0) + others * everyone) / (total + others)
        }
    }

    private val words = HashMap<String, Word>()
    /** By the word before, or by both words before with a space between. */
    private val after = HashMap<String, Followers>()
    private var total = 0
    private var links = 0

    /** Goes up with every change. */
    var version = 0
        private set

    val size: Int @Synchronized get() = words.size

    /** The user wrote [form] after [context]. */
    @Synchronized fun learn(form: String, context: Context) {
        val word = Dictionary.fold(form)
        if (word.isEmpty() || word.length > Dictionary.MAX_LENGTH) return
        val known = words.getOrPut(word) { Word(form, 0) }
        // A capital at the start of a sentence says nothing about the word.
        if (context.second != Context.START || known.count == 0) known.form = if (context.second == Context.START) plain(form) else form
        known.count++
        total++
        link(one(context), word, 1)
        two(context)?.let { link(it, word, 1) }
        if (words.size > MAX_WORDS || links > MAX_LINKS) fade()
        version++
    }

    /** Forgets [form], wherever it came. */
    @Synchronized fun forget(form: String) {
        val word = Dictionary.fold(form)
        total -= words.remove(word)?.count ?: 0
        val kept = after.entries.iterator()
        while (kept.hasNext()) {
            val (key, next) = kept.next()
            if (word in key.split(' ')) {
                links -= next.counts.size
                kept.remove()
                continue
            }
            val gone = next.counts.remove(word) ?: continue
            links--
            next.total -= gone
            if (next.counts.isEmpty()) kept.remove()
        }
        version++
    }

    @Synchronized fun clear() {
        words.clear()
        after.clear()
        total = 0
        links = 0
        version++
    }

    @Synchronized fun count(word: String) = words[Dictionary.fold(word)]?.count ?: 0

    /** How common [folded] is for the user, given how common it is for everyone. */
    @Synchronized fun alone(folded: String, everyone: Float): Float =
        ((words[folded]?.count ?: 0) + WORD_TRUST * everyone) / (total + WORD_TRUST)

    /** How likely the user is to put [folded] after [context], given how likely everyone is to. */
    @Synchronized fun chance(folded: String, context: Context, everyone: Float): Float {
        var p = everyone
        after[one(context)]?.let { p = it.chance(folded, p, PAIR_TRUST) }
        two(context)?.let { after[it] }?.let { p = it.chance(folded, p, TRIPLE_TRUST) }
        return p
    }

    /** The words the user has put after [context], folded. */
    @Synchronized fun followers(context: Context): Set<String> =
        after[one(context)]?.counts?.keys.orEmpty() + two(context)?.let { after[it] }?.counts?.keys.orEmpty()

    /** How the user writes [folded], once they have used it [KNOWN] times. */
    @Synchronized fun form(folded: String): String? = words[folded]?.takeIf { it.count >= KNOWN }?.form

    /** The words used [KNOWN] times that [has] doesn't know, as the user writes them. */
    @Synchronized fun own(has: (String) -> Boolean): List<String> =
        words.entries.filter { it.value.count >= KNOWN && !has(it.key) }.map { it.value.form }

    @Synchronized fun write(to: Writer) {
        for ((_, w) in words) to.write("${w.form}\t${w.count}\n")
        for ((key, next) in after) for ((word, n) in next.counts) to.write("$key\t$word\t$n\n")
    }

    /** Adds what [write] wrote. Lines that make no sense are skipped. */
    @Synchronized fun read(from: Reader) {
        from.forEachLine { line ->
            val parts = line.split('\t')
            val n = parts.last().toIntOrNull()?.takeIf { it > 0 } ?: return@forEachLine
            when (parts.size) {
                2 -> if (parts[0].isNotEmpty()) {
                    words.getOrPut(Dictionary.fold(parts[0])) { Word(parts[0], 0) }.count += n
                    total += n
                }
                3 -> link(parts[0], parts[1], n)
            }
        }
        version++
    }

    private fun link(key: String, word: String, n: Int) {
        val next = after.getOrPut(key) { Followers() }
        if (word !in next.counts) links++
        next.counts[word] = (next.counts[word] ?: 0) + n
        next.total += n
    }

    private fun fade() {
        words.values.forEach { it.count /= 2 }
        words.values.removeAll { it.count == 0 }
        total = words.values.sumOf { it.count }
        after.values.forEach { next ->
            next.counts.entries.forEach { it.setValue(it.value / 2) }
            next.counts.values.removeAll { it == 0 }
            next.total = next.counts.values.sum()
        }
        after.values.removeAll { it.counts.isEmpty() }
        links = after.values.sumOf { it.counts.size }
    }

    private fun one(context: Context) = Dictionary.fold(context.second)
    /** Null at the start of a sentence, where there is only one thing before. */
    private fun two(context: Context) =
        if (context.second == Context.START) null else Dictionary.fold(context.first) + " " + Dictionary.fold(context.second)

    /** Without the capital a sentence starts with. */
    private fun plain(form: String) = if (form.drop(1) == form.drop(1).lowercase()) form.lowercase() else form

    companion object {
        /** Used this often, a word is one of the user's own and no longer a slip. */
        const val KNOWN = 2
        private const val MAX_WORDS = 6000
        private const val MAX_LINKS = 40_000
        /** How many of the user's words it takes to count as much as everyone's. */
        private const val WORD_TRUST = 3000f
        private const val PAIR_TRUST = 10f
        private const val TRIPLE_TRUST = 2f
    }
}
