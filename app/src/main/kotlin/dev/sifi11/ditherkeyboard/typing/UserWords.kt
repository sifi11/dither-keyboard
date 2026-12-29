package dev.sifi11.ditherkeyboard.typing

/** Where the word lists of [UserWords] are saved, each as words joined by newlines. */
interface WordStore {
    var added: String
    var kept: String
}

/**
 * Everything the user has taught the keyboard about words: those they added by hand, those they put
 * back after a correction, and what [personal] learned from their typing. [onLearned] hears when the
 * last of these has changed and needs saving; the lists go to [store] at once. How they swipe goes to
 * [habits], which every language shares; the shapes of words are kept there under [language].
 *
 * However a word is written, with or without capitals and accents, it is the same word here.
 * Changed from the main thread, read from any.
 */
class UserWords(
    private val store: WordStore = Unsaved(),
    val personal: Personal = Personal(),
    private val habits: Habits = Habits(),
    private val language: String = "",
    private val onLearned: () -> Unit = {},
) {
    /** The lists as they are looked up, by folded form. Never changes: a change to either list makes a new one. */
    class Lists internal constructor(
        internal val savedAdded: String,
        internal val savedKept: String,
        internal val passing: Set<String>,
    ) {
        /** The added words, as the user writes them. */
        val added: Map<String, String> = split(savedAdded).associateBy(Dictionary::fold)
        /** The words to leave uncorrected. */
        val kept: Set<String> = split(savedKept).mapTo(HashSet(), Dictionary::fold) + passing
    }

    @Volatile private var last: Lists? = null
    /** Words put back in a private field, which are never saved. */
    @Volatile private var passing = emptySet<String>()
    /** The last word finished. It is learned once the next one is, in case it is deleted first. */
    private var finished: Pair<String, Context>? = null
    /** The last swipe, until its word is finished, and then the one [finished] came from. */
    private var swipe: Swipe? = null
    private var swiped: Swipe? = null

    val lists: Lists
        get() {
            val added = store.added
            val kept = store.kept
            val passing = passing
            last?.let { if (it.savedAdded == added && it.savedKept == kept && it.passing === passing) return it }
            return Lists(added, kept, passing).also { last = it }
        }

    /** The words added by hand, in alphabetical order. */
    val added: List<String> get() = split(store.added)
    /** How many words are saved as put back after a correction. */
    val keptCount: Int get() = split(store.kept).size

    /**
     * Adds [text] to the dictionary, spelled this way, and returns the word it was added as. Null if it
     * couldn't be typed as a word: letters and apostrophes, starting with a letter.
     */
    fun add(text: String): String? {
        val word = text.trim().replace('’', '\'')
        if (word.length !in 2..Dictionary.MAX_LENGTH || !word.first().isLetter() || !word.all { it.isLetter() || it == '\'' }) return null
        store.added = join((without(store.added, word) + word).sortedBy(Dictionary::fold))
        return word
    }

    /** Takes [word] out of the added ones. What was learned about it stays. */
    fun removeAdded(word: String) { store.added = join(without(store.added, word)) }

    /** The user says [word] is right as it stands. Without [remember], only until [settle]. */
    fun keep(word: String, remember: Boolean) {
        if (remember) store.kept = join((without(store.kept, word) + Dictionary.fold(word)).takeLast(MAX_KEPT))
        else passing = passing + Dictionary.fold(word)
    }

    /** The user took back a correction, so [word] is there in place of the last one finished. */
    fun putBack(word: String, remember: Boolean) {
        finished = finished?.copy(first = word)
        keep(word, remember)
    }

    /** The user swiped a word, which is in progress now. */
    fun swiped(swipe: Swipe) { this.swipe = swipe }

    /** The swiped word was taken back, or is being typed on. */
    fun unswiped() { swipe = null }

    /** How the user swipes on [hold]. */
    fun habits(hold: Hold) = habits.known(hold, language)

    /** The user finished [text], a word or two, after [context]. */
    fun finished(text: String, context: Context) {
        learnFinished()
        // Anything else was typed after the swipe was taken back or added to.
        swiped = swipe?.takeIf { text in it.guesses }?.copy(word = text)
        swipe = null
        val words = text.split(' ')
        var before = context
        for (word in words.dropLast(1)) {
            learn(word, before)
            before = before.then(word)
        }
        finished = words.last() to before
    }

    /** The last word finished is being deleted. */
    fun erased() {
        finished = null
        swiped = null
    }

    /** The user put another word in place of [word], so if that was swiped, it was read wrong. */
    fun replaced(word: String) { if (swiped?.word == word) swiped = null }

    /** The user is done with the field: the last word stays, and nothing is remembered from a private one. */
    fun settle() {
        learnFinished()
        swipe = null
        passing = emptySet()
    }

    /** Forgets [word] wherever it is: added, put back or learned. */
    fun forget(word: String) {
        finished = null
        swiped = null
        swipe = null
        personal.forget(word)
        habits.forget(language, word)
        onLearned()
        store.added = join(without(store.added, word))
        store.kept = join(without(store.kept, word))
        passing = passing - Dictionary.fold(word)
    }

    /** Forgets everything but the words added by hand, and [habits], which aren't only this language's. */
    fun clearLearned() {
        finished = null
        swiped = null
        swipe = null
        personal.clear()
        onLearned()
        store.kept = ""
        passing = emptySet()
    }

    private fun learnFinished() {
        finished?.let { (word, context) -> learn(word, context) }
        finished = null
        swiped?.let { habits.learn(it, language) }
        swiped = null
    }

    private fun learn(word: String, context: Context) {
        personal.learn(word, context)
        onLearned()
    }

    /** Keeps the lists only for as long as it is around. */
    private class Unsaved : WordStore {
        override var added = ""
        override var kept = ""
    }

    private companion object {
        const val MAX_KEPT = 500

        fun split(saved: String) = saved.split('\n').filter { it.isNotEmpty() }
        fun join(words: List<String>) = words.joinToString("\n")
        fun without(saved: String, word: String): List<String> {
            val folded = Dictionary.fold(word)
            return split(saved).filter { Dictionary.fold(it) != folded }
        }
    }
}
