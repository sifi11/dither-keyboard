package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.typing.Editor
import dev.sifi11.ditherkeyboard.typing.Typist
import org.junit.Assert.assertEquals
import org.junit.Test

class TypistTest {
    /** A text field with the cursor at the end. */
    private class Fake(var text: String = "") : Editor {
        var composing = ""
        override fun compose(text: String) { composing = text }
        override fun commit(text: String) { composing = ""; this.text += text }
        override fun finish() { text += composing; composing = "" }
        override fun delete() { text = text.dropLast(1) }
        override fun removeBefore(count: Int) { text = text.dropLast(count) }
        override fun textBefore(count: Int) = (text + composing).takeLast(count)
        val shown get() = text + composing
    }

    private val field = Fake()
    private val kept = ArrayList<String>()
    private val typist = Typist(field).apply {
        composes = true
        correct = { mapOf("teh" to "the", "nd" to "and", "com" to "come")[it] }
        onKept = { kept += it }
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

    @Test fun plainFieldsGetPlainText() {
        typist.composes = false
        typist.autoPeriod = false
        keys("teh  ")
        assertEquals("teh  ", field.text)
    }
}
