package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.keys.Arrangement
import dev.sifi11.ditherkeyboard.keys.Geometry
import dev.sifi11.ditherkeyboard.typing.Dictionary
import dev.sifi11.ditherkeyboard.typing.Suggester
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Against the word list the app ships. */
class SuggesterTest {
    private val suggester = Suggester(dictionary, Geometry.neighbours(Arrangement.QWERTY))

    @Test fun fixesCommonSlips() {
        val slips = mapOf(
            "teh" to "the", "adn" to "and", "helo" to "hello", "dont" to "don't", "thier" to "their", "recieve" to "receive",
            "becuase" to "because", "tomorow" to "tomorrow", "definately" to "definitely", "keybiard" to "keyboard", "i" to "I", "monday" to "Monday",
        )
        assertEquals(slips, slips.mapValues { suggester.correction(it.key) })
    }

    @Test fun leavesRealWordsAlone() {
        for (w in listOf("the", "hello", "a", "I", "in", "cat", "its", "The", "HELLO", "will", "us")) assertNull(w, suggester.correction(w))
    }

    @Test fun leavesDeliberateCaseAndNonsenseAlone() {
        for (w in listOf("iPhone", "GitHub", "xqzvkj", "b")) assertNull(w, suggester.correction(w))
    }

    @Test fun followsTheTypedCase() {
        assertEquals("The", suggester.correction("Teh"))
        assertEquals("THE", suggester.correction("TEH"))
    }

    @Test fun completesWords() {
        assertTrue(suggester.suggest("tomor").any { it.text == "tomorrow" })
        assertTrue(suggester.suggest("keyb").any { it.text == "keyboard" })
        assertEquals("keyb", suggester.suggest("keyb").first().text)
    }

    @Test fun remembersWhatWasPutBack() {
        val own = Suggester(dictionary, emptySet())
        own.kept = setOf("teh")
        assertNull(own.correction("Teh"))
    }

    @Test fun neverSuggestsUnratedWords() {
        assertTrue(listOf("shi", "fuc", "shot", "duck").flatMap { dictionary.search(it, emptySet(), 20) }.none { it.frequency == 0 })
    }

    @Test fun agreesWithAPlainSearch() {
        // The pruned walk must find what checking each word on its own finds.
        val some = dictionaryLines.filterIndexed { i, _ -> i % 40 == 0 }
        val small = Dictionary(some)
        val near = Geometry.neighbours(Arrangement.QWERTY)
        for (typed in listOf("hous", "wprk", "abotu", "computr", "re", "strng", "dont")) {
            val pruned = small.search(typed, near, 1000).map { it.word to it.cost }.toSet()
            val plain = some.flatMap { Dictionary(listOf(it)).search(typed, near) }.map { it.word to it.cost }.toSet()
            assertEquals(typed, plain, pruned)
        }
    }

    private companion object {
        val file = File("src/main/assets/words_en.txt")
        val dictionaryLines = file.readLines().map { it.substringBefore('\t') to it.substringAfter('\t').toInt() }
        val dictionary = Dictionary.read(file.bufferedReader())
    }
}
