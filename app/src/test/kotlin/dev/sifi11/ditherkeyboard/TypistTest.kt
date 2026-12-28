package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.typing.Editor
import dev.sifi11.ditherkeyboard.typing.Tap
import dev.sifi11.ditherkeyboard.typing.Typist
import org.junit.Assert.assertEquals
import org.junit.Test

class TypistTest {
    /** A text field with the cursor between [text] and [rest]. */
    private class Fake(var text: String = "", var rest: String = "") : Editor {
        var composing = ""
        override fun compose(text: String) { composing = text }
        override fun commit(text: String) { composing = ""; this.text += text }
        override fun finish() { text += composing; composing = "" }
        override fun delete() { text = text.dropLast(1) }
        override fun removeBefore(count: Int) { text = text.dropLast(count) }
        override fun textBefore(count: Int) = (text + composing).takeLast(count)
        override fun removeAround(before: Int, after: Int) { text = text.dropLast(before); rest = rest.drop(after) }
        override fun textAfter(count: Int) = rest.take(count)
        val shown get() = text + composing + rest
    }

    private val field = Fake()
    private val kept = ArrayList<String>()
    private val words = ArrayList<String>()
    private var erased = 0
    private val typist = Typist(field).apply {
        composes = true
        correct = { mapOf("teh" to "the", "nd" to "and", "com" to "come")[it] }
        onKept = { kept += it }
        onWord = { words += it }
        onErase = { erased++ }
    }

    private fun keys(text: String) = text.forEach { if (it == ' ') typist.space() else typist.type(it.toString()) }

    @Test fun correctsAtTheSpaceBarAndPunctuation() {
        keys("teh teh, teh")
        assertEquals("the the, teh", field.shown)
    }

    @Test fun backspaceTakesACorrectionBack() {
        keys("teh ")
        typist.backspace()
        assertEquals("teh ", field.shown)
        assertEquals(listOf("teh"), kept)
        typist.backspace()
        assertEquals("teh", field.shown)
    }

    @Test fun swipedWordsSpaceThemselves() {
        typist.swipe("hello")
        typist.swipe("world")
        assertEquals("hello world", field.shown)
        keys(".")
        typist.swipe("teh")
        keys("a ")
        // A swiped word is never corrected, and a letter after it starts the next.
        assertEquals("hello world. teh a ", field.shown)
        assertEquals(listOf("hello", "world", "teh", "a"), words)
    }

    @Test fun swipingFinishesTheTypedWord() {
        keys("teh")
        typist.swipe("dog")
        keys("'s")
        assertEquals("the dog's", field.shown)
        keys(" (")
        typist.swipe("yes")
        assertEquals("the dog's (yes", field.shown)
    }

    @Test fun aSwipeGoesOnFromAnElidedWord() {
        typist.elides = { it == "l'" }
        keys("l'")
        typist.swipe("arbre")
        assertEquals("l'arbre", field.shown)
    }

    @Test fun backspaceTakesASwipeBackWhole() {
        typist.swipe("hello")
        typist.swipe("world")
        typist.backspace()
        assertEquals("hello ", field.shown)
        typist.swipe("there")
        typist.pick("three")
        assertEquals("hello three ", field.shown)
    }

    @Test fun tellsOfFinishedWords() {
        keys("teh cat, 2nd ")
        typist.pick("hello")
        keys("sat")
        typist.finish()
        assertEquals(listOf("the", "cat", "hello", "sat"), words)
        assertEquals(0, erased)
        typist.backspace()
        assertEquals(1, erased)
    }

    @Test fun tapsFollowTheLetters() {
        typist.type("a", Tap(0.1f, 0f))
        typist.type("b")
        typist.type("c", Tap(0.3f, 0f))
        typist.backspace()
        assertEquals(listOf(Tap(0.1f, 0f), null), typist.taps)
        typist.space()
        assertEquals(emptyList<Tap?>(), typist.taps)
    }

    @Test fun backspaceShortensTheWord() {
        keys("ab")
        typist.backspace()
        assertEquals("a", typist.word)
        typist.backspace()
        typist.backspace()
        assertEquals("", field.shown)
    }

    @Test fun twoSpacesMakeAFullStop() {
        keys("hi  ")
        assertEquals("hi. ", field.shown)
        keys(" ")
        assertEquals("hi.  ", field.shown)
    }

    @Test fun lettersJoinedToSomethingAreNotWords() {
        keys("2nd example.com ")
        assertEquals("2nd example.com ", field.shown)
    }

    @Test fun punctuationHugsAPickedWord() {
        keys("hel")
        typist.pick("hello")
        assertEquals("hello ", field.shown)
        keys(",")
        assertEquals("hello,", field.shown)
    }

    @Test fun apostrophesStayInTheWord() {
        keys("don't")
        assertEquals("don't", typist.word)
    }

    @Test fun replacesTheWordAroundTheCursor() {
        field.text = "say helo"
        field.rest = "o there"
        typist.replace(4, 1, "hello", space = false)
        assertEquals("say hello", field.text)
        assertEquals(" there", field.rest)
        assertEquals(listOf("hello"), words)
        // At the end of the text it is like any other suggestion: a space, which punctuation takes the place of.
        field.rest = ""
        typist.replace(5, 0, "hullo", space = true)
        keys(".")
        assertEquals("say hullo.", field.shown)
    }

    @Test fun lettersInFrontOfAWordMayBePartOfIt() {
        field.rest = "ello"
        keys("h")
        assertEquals(true, typist.joined)
        assertEquals("hello", field.shown)
        // Moving on leaves no word "h" to learn.
        typist.finish()
        assertEquals(emptyList<String>(), words)
        // A space makes it a word of its own, corrected as usual.
        field.text = ""
        field.rest = "cat"
        keys("teh ")
        assertEquals("the cat", field.shown)
        assertEquals(listOf("the"), words)
        assertEquals(false, typist.joined)
    }

    @Test fun plainFieldsGetPlainText() {
        typist.composes = false
        typist.autoPeriod = false
        keys("teh  ")
        assertEquals("teh  ", field.text)
    }
}
