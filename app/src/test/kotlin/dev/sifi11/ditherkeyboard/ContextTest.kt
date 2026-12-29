package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.typing.Context
import org.junit.Assert.assertEquals
import org.junit.Test

class ContextTest {
    @Test fun theSentenceSoFarIsOnlyThat() {
        assertEquals(listOf("the", "chef", "didn't", "taste"), Context.sentence("I left. the chef didn’t taste "))
        assertEquals(listOf("Two", "eggs"), Context.sentence("Shopping\nTwo or".dropLast(3) + " 12 eggs, "))
        assertEquals(emptyList<String>(), Context.sentence("All done! "))
        assertEquals(emptyList<String>(), Context.sentence(""))
    }

    @Test fun aLongSentenceKeepsItsLastWholeWords() {
        val text = ("word ".repeat(100) + "end ").takeLast(Context.SENTENCE_WINDOW)
        val words = Context.sentence(text)
        assertEquals(16, words.size)
        assertEquals("end", words.last())
        // One cut short at the start of the text doesn't count.
        assertEquals(listOf("b"), Context.sentence("x".repeat(Context.SENTENCE_WINDOW - 3) + " b "))
    }
}
