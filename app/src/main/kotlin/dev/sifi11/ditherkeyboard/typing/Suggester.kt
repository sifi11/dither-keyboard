package dev.sifi11.ditherkeyboard.typing

import kotlin.math.ln

/** A word on the strip. [fix] marks the one the space bar will put in. */
data class Suggestion(val text: String, val fix: Boolean = false)

/**
 * Decides what the strip shows and what autocorrect does. Every word that could have been meant is
 * scored by how likely it is here, after the words before it and going by what the user types, against
 * how far it is from what was typed.
 */
class Suggester(
    private val dictionary: Dictionary,
    private val slips: Slips,
    private val model: LanguageModel? = null,
    private val words: UserWords = UserWords(),
    private val weights: Weights = Weights(),
    val swiper: Swiper? = null,
    /** The letters hit when the space bar was meant. */
    private val aboveSpace: String = "cvbnm",
    /** What can come before an apostrophe and leave a word of its own after it ("l'arbre"), folded. */
    private val elisions: Set<String> = emptySet(),
) {
    /** Balances the evidence, in natural logarithms of probability. Tuned on simulated typing of text the model was not built from. */
    data class Weights(
        /** How much one unit of [Dictionary.Match.cost] counts against a word. */
        val cost: Float = 7f,
        /** The score of an unknown word being meant as it stands, for a short one and for each further letter. */
        val unknown: Float = -13f,
        val letter: Float = -0.7f,
        /** How much better another word must be to replace a real one, and one that only lacks its apostrophe. */
        val known: Float = 7f,
        val apostrophe: Float = 4f,
        /** How much a word counts for less when it isn't finished, or is two words run together. */
        val unfinished: Float = 1f,
        val split: Float = 5f,
        /** How much a word counts for less for each accent typed that it doesn't have. */
        val accent: Float = 2f,
        /** How much one unit of [Swiper.Match.cost] counts against a word. */
        val swipe: Float = 60f,
        /** How much it counts for a swiped word that the rest of the sentence makes it likelier. Some of that is in the words right before it already. */
        val together: Float = 0.5f,
        /** The most the rest of the sentence can count for a swiped word. */
        val sentence: Float = 3f,
        /** A swipe this near a word's shape is a clear one for it, and a word this much further off doesn't go before it, whatever the sentence. */
        val clear: Float = 0.015f,
        val apart: Float = 0.1f,
    )

    private val personal = words.personal

    private class Swiped(val word: String, val cost: Float, val alone: Float, val score: Float)
    private class Scored(val word: String, val cost: Float, val whole: Boolean, val score: Float)

    /** What was last looked up, so the space bar doesn't repeat the search the strip just did. */
    private class Answer(val typed: String, val taps: List<Tap?>, val context: Context, val version: Int, val lists: UserWords.Lists, val words: List<Scored>, val fix: String?)
    @Volatile private var last: Answer? = null

    /** The user's own words that aren't in the dictionary, ready to search. */
    private class Own(val version: Int, val lists: UserWords.Lists?, val words: Dictionary)
    @Volatile private var own = Own(-1, null, Dictionary(emptyList()))

    private val popular by lazy {
        (0 until dictionary.size).filter { dictionary.frequency(it) > 0 }.sortedByDescending { model?.alone(it) ?: dictionary.frequency(it).toFloat() }.take(40)
    }

    init {
        require(model == null || model.size == dictionary.size) { "The model was built from another word list" }
    }

    /** The word to replace [typed] with, or null to leave it. */
    fun correction(typed: String, context: Context = Context(), taps: List<Tap?> = emptyList()): String? {
        if (typed.isEmpty()) return null
        val start = elided(typed)
        if (start == 0) return answer(typed, context, taps).fix
        return answer(typed.drop(start), context.then(typed.take(start - 1)), taps.drop(start)).fix?.let { typed.take(start) + it }
    }

    /** How much of [typed] is an elided word and its apostrophe, if it goes on after that and isn't a word as a whole. */
    private fun elided(typed: String): Int {
        val at = typed.indexOfFirst { it == '\'' || it == '’' }
        if (at < 1 || at == typed.lastIndex || Dictionary.fold(typed.take(at)) !in elisions) return 0
        val known = dictionary.exact(typed).isNotEmpty() || Dictionary.fold(typed).let { it in words.lists.kept || form(it) != null }
        return if (known) 0 else at + 1
    }

    /** Whether [word] is one, to everyone or to the user. */
    fun knows(word: String): Boolean {
        val i = dictionary.index(word)
        return i >= 0 && dictionary.frequency(i) > 0 || form(Dictionary.fold(word)) != null
    }

    /** What to show while [typed] is being typed. */
    fun suggest(typed: String, context: Context = Context(), taps: List<Tap?> = emptyList()): List<Suggestion> {
        if (typed.isEmpty()) return emptyList()
        val start = elided(typed)
        if (start > 0) return suggest(typed.drop(start), context.then(typed.take(start - 1)), taps.drop(start)).map { it.copy(text = typed.take(start) + it.text) }
        val answer = answer(typed, context, taps)
        val out = LinkedHashMap<String, Suggestion>()
        out[typed] = Suggestion(typed)
        answer.fix?.let { out[it] = Suggestion(it, fix = true) }
        for (m in answer.words) {
            val word = cased(typed, m.word)
            if (out.size < SHOWN && word !in out) out[word] = Suggestion(word)
        }
        return out.values.toList()
    }

    /** The words a swipe along [path] could have been, likeliest first. [sentence] is the sentence so far, and [hold] the keys it was made on. */
    fun swipe(path: List<Point>, context: Context = Context(), sentence: List<String> = emptyList(), hold: Hold? = null): List<String> {
        val swiper = swiper ?: return emptyList()
        val before = Before(context)
        val habits = hold?.let(words::habits) ?: Habits.Known.NONE
        val said = if (model == null) IntArray(0) else sentence.mapIndexed { i, word -> dictionary.index(word, spelling = i > 0) }.filter { it >= 0 }.distinct().toIntArray()
        fun fits(i: Int): Float {
            var sum = 0f
            for (word in said) sum += model?.together(word, i) ?: 0f
            return (sum * weights.together).coerceAtMost(weights.sentence)
        }
        val found = HashMap<String, Swiped>()
        fun offer(word: String, cost: Float, alone: Float, fit: Float) {
            val score = fit - weights.swipe * cost
            if (score > (found[word]?.score ?: Float.NEGATIVE_INFINITY)) found[word] = Swiped(word, cost, alone, score)
        }
        for (m in swiper.match(dictionary, path, SWIPED, habits)) offer(dictionary.word(m.index), m.cost, before.alone(m.index), ln(before.chance(m.index)) + fits(m.index))
        val own = own()
        // The user's own words are common enough for them.
        for (m in swiper.match(own, path, SHOWN, habits)) offer(own.word(m.index), m.cost, 1f, ln(before.chance(own.folded(m.index))))
        val ranked = found.values.sortedByDescending { it.score }
        val clear = ranked.firstOrNull { it.cost <= weights.clear && it.alone >= USUAL }
        val behind = if (clear == null) emptyList() else ranked.takeWhile { it !== clear }.filter { it.cost > clear.cost + weights.apart }
        val order = if (behind.isEmpty()) ranked else ranked.takeWhile { it !== clear } - behind.toSet() + clear!! + behind + ranked.dropWhile { it !== clear }.drop(1)
        return order.take(SHOWN).map { it.word }
    }

    /** The words most likely to come next. */
    fun predict(context: Context): List<String> {
        val before = Before(context)
        val scores = HashMap<String, Pair<String, Float>>()
        fun offer(folded: String, word: String, p: Float) {
            if (p > (scores[folded]?.second ?: 0f)) scores[folded] = word to p
        }
        val seen = HashSet<Int>()
        val each = { i: Int -> if (seen.add(i)) offer(dictionary.folded(i), dictionary.word(i), before.chance(i)) }
        model?.followers(before.first, before.second, each)
        popular.forEach(each)
        for (folded in personal.followers(context)) {
            val i = dictionary.index(folded)
            if (i >= 0) {
                if (dictionary.frequency(i) > 0) each(i)
            } else {
                form(folded)?.let { offer(folded, it, before.chance(folded)) }
            }
        }
        return scores.values.sortedByDescending { it.second }.take(SHOWN).map { it.first }
    }

    /** Knows how likely words are after [context]. */
    private inner class Before(private val context: Context) {
        val first = number(context.first, starts = false)
        val second = number(context.second, starts = context.first == Context.START)

        private fun everyone(i: Int) = model?.alone(i) ?: (dictionary.frequency(i) / 255f).let { it * it * it * it * 0.02f }

        /** How common a word is for the user, wherever it comes. */
        fun alone(i: Int) = personal.alone(dictionary.folded(i), everyone(i)).coerceAtLeast(LEAST)

        fun chance(i: Int): Float {
            val everyone = everyone(i)
            val folded = dictionary.folded(i)
            val extra = personal.alone(folded, everyone) - everyone
            val p = model?.chance(first, second, i, extra) ?: (everyone + extra)
            return personal.chance(folded, context, p).coerceAtLeast(LEAST)
        }

        /** The same for a word of the user's own. */
        fun chance(folded: String): Float {
            val extra = personal.alone(folded, if (folded in words.lists.added) ADDED else 0f)
            return personal.chance(folded, context, model?.chance(first, second, LanguageModel.UNKNOWN, extra) ?: extra).coerceAtLeast(LEAST)
        }

        private fun number(word: String, starts: Boolean): Int = when (word) {
            Context.START -> model?.start ?: LanguageModel.UNKNOWN
            Context.NUMBER -> LanguageModel.UNKNOWN
            // The first word of a sentence has a capital whatever it is.
            else -> dictionary.index(word, spelling = !starts)
        }
    }

    private fun answer(typed: String, context: Context, taps: List<Tap?>): Answer {
        val version = personal.version
        val lists = words.lists
        last?.let { if (it.typed == typed && it.context == context && it.taps == taps && it.version == version && it.lists === lists) return it }
        val before = Before(context)
        val ranked = rank(typed, before, taps)
        // Taking back one "I" is no reason to leave every later "i" small.
        val leave = typed != "i" && Dictionary.fold(typed) in lists.kept || typed.length > Dictionary.MAX_LENGTH
        return Answer(typed, taps, context, version, lists, ranked, if (leave) null else correct(typed, before, ranked, lists)).also { last = it }
    }

    private fun rank(typed: String, before: Before, taps: List<Tap?>): List<Scored> {
        val folded = Dictionary.fold(typed)
        val found = HashMap<String, Scored>()
        fun offer(word: String, cost: Float, whole: Boolean, score: Float) {
            val s = score - weights.cost * cost - if (whole) 0f else weights.unfinished
            val old = found[word]
            if (old == null || s > old.score) found[word] = Scored(word, cost, whole, s)
        }
        // An accent takes a deliberate touch, so a word without it is less likely meant.
        val accents = typed.lowercase().filter { Dictionary.fold(it.toString()) != it.toString() }
        for (m in dictionary.search(typed, slips, taps, SEARCHED)) {
            val lost = if (accents.isEmpty()) 0 else m.word.lowercase().let { word -> accents.count { it !in word } }
            offer(m.word, m.cost, m.whole, ln(before.chance(m.index)) - weights.accent * lost)
        }
        // Words that fit here but aren't common enough to have come up.
        model?.followers(before.first, before.second) { i ->
            if (dictionary.folded(i).startsWith(folded)) offer(dictionary.word(i), 0f, dictionary.folded(i).length == folded.length, ln(before.chance(i)))
        }
        for (m in own().search(typed, slips, taps, SHOWN)) offer(m.word, m.cost, m.whole, ln(before.chance(Dictionary.fold(m.word))))
        if (dictionary.index(typed) < 0) split(folded, before, ::offer)
        return found.values.sortedByDescending { it.score }
    }

    /** Two words with the space missed, or hit as the letter above it. */
    private fun split(typed: String, before: Before, offer: (String, Float, Boolean, Float) -> Unit) {
        val model = model ?: return
        if (typed.length !in 4..Dictionary.MAX_LENGTH) return
        for (at in 1 until typed.length) {
            for (skip in 0..1) {
                if (skip == 1 && (typed[at] !in aboveSpace || at + 1 == typed.length)) continue
                val left = part(typed.substring(0, at))
                val right = part(typed.substring(at + skip))
                if (left < 0 || right < 0) continue
                val score = ln(before.chance(left)) + ln(model.chance(before.second, left, right).coerceAtLeast(LEAST))
                offer(dictionary.word(left) + " " + dictionary.word(right), 0f, true, score - weights.split)
            }
        }
    }

    private fun part(word: String): Int {
        val i = dictionary.index(word)
        return if (i >= 0 && dictionary.frequency(i) >= COMMON) i else -1
    }

    private fun correct(typed: String, before: Before, ranked: List<Scored>, lists: UserWords.Lists): String? {
        // Mixed case such as "iPhone" or "GitHub" is deliberate.
        if (typed.drop(1).any { it.isUpperCase() } && typed != typed.uppercase()) return null
        lists.added[Dictionary.fold(typed)]?.let { form ->
            // An added word only gets its capitals, and not even those if it is also a plain word ("Rust").
            val plain = typed.lowercase()
            return cased(typed, form).takeIf { it != typed && typed.drop(1) == plain.drop(1) && plain !in dictionary.exact(typed) }
        }
        val best = ranked.firstOrNull { it.whole && !it.word.equals(typed, ignoreCase = true) }
        val known = dictionary.exact(typed)
        if (known.isNotEmpty()) {
            // A real word gives way to one that fits much better: "well" to "we'll", hardly ever to another word.
            val score = known.maxOf { ln(before.chance(dictionary.index(it))) }
            if (best != null && typed.length > 1) {
                val margin = if (best.word.length > typed.length && best.word.replace("'", "").equals(typed, ignoreCase = true)) weights.apostrophe else weights.known
                if (best.score > score + margin) return cased(typed, best.word)
            }
            // Otherwise it stays, unless it is only ever written with a capital or an accent ("i", "monday").
            if (known.any { it.equals(typed, ignoreCase = true) && (it == it.lowercase() || typed != typed.lowercase()) }) return null
            return cased(typed, known.maxBy { before.chance(dictionary.index(it)) }).takeIf { it != typed }
        }
        val folded = Dictionary.fold(typed)
        form(folded)?.let { return cased(typed, it).takeIf { form -> form != typed && typed == typed.lowercase() } }
        if (typed.length < 2 || best == null) return null
        return if (best.score > weights.unknown + weights.letter * typed.length) cased(typed, best.word) else null
    }

    private fun own(): Dictionary {
        val version = personal.version
        val lists = words.lists
        val ready = own
        if (ready.version == version && ready.lists === lists) return ready.words
        val list = personal.own { it in lists.added || dictionary.index(it) >= 0 } + lists.added.values
        return Dictionary(list.map { it to OWN }).also { own = Own(version, lists, it) }
    }

    /** How the user writes [folded], if it is a word of theirs. */
    private fun form(folded: String) = words.lists.added[folded] ?: personal.form(folded)

    companion object {
        private const val SHOWN = 3
        /** How many words near the typed one are worth weighing. */
        private const val SEARCHED = 40
        /** How many words near a swipe are. */
        private const val SWIPED = 60
        /** How common both halves of a split must be, and how common the user's own words count as in a search. */
        private const val COMMON = 100
        private const val OWN = 150
        /** How likely an added word is before it has been used: about as likely as one used twice. */
        private const val ADDED = 5e-4f
        private const val LEAST = 1e-9f
        /** How common a word must be for a clear swipe to settle it. Rarer ones are hardly ever meant. */
        private const val USUAL = 2e-6f

        /** [word] capitalised the way [typed] is. */
        fun cased(typed: String, word: String): String = when {
            typed.length > 1 && typed.any { it.isLetter() } && typed == typed.uppercase() -> word.uppercase()
            typed.firstOrNull()?.isUpperCase() == true -> word.replaceFirstChar { it.uppercase() }
            else -> word
        }
    }
}
