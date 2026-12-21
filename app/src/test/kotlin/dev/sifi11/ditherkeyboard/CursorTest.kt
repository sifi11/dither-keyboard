package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.typing.Sentences
import dev.sifi11.ditherkeyboard.typing.Touched
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the keyboard makes of the text around the cursor. */
class CursorTest {
    /** The word touched in [text], where `|` is the cursor. */
    private fun touched(text: String) = Touched.of(text.substringBefore('|'), text.substringAfter('|'))

    @Test fun findsTheWordFromAnywhereInIt() {
        assertEquals(Touched("", "hello"), touched("say |hello there"))
        assertEquals(Touched("hel", "lo"), touched("say hel|lo there"))
        assertEquals(Touched("hello", ""), touched("say hello| there"))
        assertEquals(Touched("hello", ""), touched("hello|"))
        assertEquals(Touched("hel", "lo"), touched("hel|lo. There"))
        assertEquals(Touched("do", "n't"), touched("I do|n't"))
    }

    @Test fun quotesAreNotTheWord() {
        assertEquals(Touched("hel", "lo"), touched("'hel|lo'"))
        assertNull(touched("|'hello'"))
        assertNull(touched("'hello'|"))
    }

    @Test fun leavesOtherThingsAlone() {
        for (text in listOf("|", "a | b", "2n|d", "@na|me", "exam|ple.com", "example.co|m", "me|@example.com", "ab|2", "http|://x", "a".repeat(20) + "|" + "a".repeat(20))) {
            assertNull(text, touched(text))
        }
    }

    @Test fun sentencesStartWithACapital() {
        for (text in listOf("", "  ", "Hi. ", "Hi! ", "Really? ", "Hi.\n", "one\n", "He said. \"", "(Yes.) ", "\"Yes.\" ")) assertTrue(text, Sentences.start(text, prose = true))
        for (text in listOf("Hi", "Hi ", "Hi.", "Hi, ", "e.g. ", "wait... ", "it's '")) assertFalse(text, Sentences.start(text, prose = true))
    }

    @Test fun shortFieldsMayNotStartWithASentence() {
        assertFalse(Sentences.start("", prose = false))
        assertTrue(Sentences.start("Hi. ", prose = false))
    }
}
