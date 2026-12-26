package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.keys.Arrangement
import dev.sifi11.ditherkeyboard.keys.Geometry
import dev.sifi11.ditherkeyboard.typing.Context
import dev.sifi11.ditherkeyboard.typing.Dictionary
import dev.sifi11.ditherkeyboard.typing.LanguageModel
import dev.sifi11.ditherkeyboard.typing.Personal
import dev.sifi11.ditherkeyboard.typing.Slips
import dev.sifi11.ditherkeyboard.typing.Suggester
import dev.sifi11.ditherkeyboard.typing.Tap
import dev.sifi11.ditherkeyboard.typing.UserWords
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Against the word list and model the app ships. */
class SuggesterTest {
    private val suggester = Suggester(dictionary, slips, model)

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
        val words = UserWords()
        val own = Suggester(dictionary, slips, model, words)
        words.keep("teh", remember = true)
        assertNull(own.correction("Teh"))
    }

    @Test fun remembersAccentedWordsPutBack() {
        val words = UserWords()
        val own = Suggester(dictionary, slips, model, words)
        assertEquals("hello", own.correction("hélko"))
        words.keep("Hélko", remember = true)
        assertNull(own.correction("hélko"))
    }

    @Test fun aLoneIIsAlwaysCapital() {
        val words = UserWords()
        val own = Suggester(dictionary, slips, model, words)
        // Even after one was put back.
        words.keep("i", remember = true)
        assertEquals("I", own.correction("i"))
        assertEquals("I", own.correction("i", Context("you", "and")))
        assertNull(own.correction("I"))
    }

    @Test fun theWordsBeforeDecide() {
        assertEquals("very", suggester.correction("vety", Context("thank", "you")))
        assertEquals("it's", suggester.correction("its", Context("I", "think")))
        assertNull(suggester.correction("its", Context("on", "all")))
        assertNull(suggester.correction("well", Context("don't", "feel")))
    }

    @Test fun whereAKeyWasTouchedDecides() {
        // "hst": the s was hit on its left edge, towards a, or its right, towards d.
        fun hit(dx: Float) = listOf(Tap(0f, 0f), Tap(dx, 0f), Tap(0f, 0f))
        assertEquals("hat", suggester.correction("hst", taps = hit(-0.45f)))
        assertTrue(suggester.correction("hst", taps = hit(0.45f)) != "hat")
    }

    @Test fun findsAMissedSpace() {
        assertEquals("thank you", suggester.correction("thankyou"))
        assertEquals("Thank you", suggester.correction("Thankyou"))
        assertEquals("of the", suggester.correction("ofthe", Context("one", "side")) ?: suggester.suggest("ofthe").first { it.text != "ofthe" }.text)
    }

    @Test fun predictsTheNextWord() {
        assertTrue(suggester.predict(Context("How", "are")).contains("you"))
        assertTrue(suggester.predict(Context("thank", "you")).any { it == "for" || it == "very" || it == "so" })
        assertEquals(3, suggester.predict(Context(Context.START, "xqzvkj")).size)
    }

    @Test fun learnsWordsAndPhrases() {
        val personal = Personal()
        val own = Suggester(dictionary, slips, model, UserWords(personal = personal))
        val before = Context("is", "with")
        assertTrue(own.suggest("Kwameh").none { it.text != "Kwameh" && it.text.startsWith("Kwameh") })
        repeat(3) { personal.learn("Kwamehli", before) }
        // It is left alone, completed, predicted, and given for a slip.
        assertNull(own.correction("Kwamehli"))
        assertTrue(own.suggest("kwa", before).any { it.text == "Kwamehli" })
        assertTrue(own.predict(before).contains("Kwamehli"))
        assertEquals("Kwamehli", own.correction("Kwamrhli", before))
        personal.forget("Kwamehli")
        assertTrue(own.suggest("kwa", before).none { it.text == "Kwamehli" })
        assertTrue("Kwamehli" !in own.predict(before))
    }

    @Test fun takesAddedWords() {
        val words = UserWords()
        val own = Suggester(dictionary, slips, model, words)
        assertFalse(own.knows("zorblatt"))
        val before = own.correction("zorblqtt")
        listOf("Zorblatt", "GitHub", "Rust").forEach(words::add)
        assertTrue(own.knows("zorblatt"))
        assertTrue(own.suggest("zorb").any { it.text == "Zorblatt" })
        assertTrue(before != "Zorblatt")
        assertEquals("Zorblatt", own.correction("zorblqtt"))
        // They are left alone, but for their capitals.
        assertNull(own.correction("Zorblatt"))
        assertEquals("Zorblatt", own.correction("zorblatt"))
        assertEquals("GitHub", own.correction("Github"))
        // A plain word with the same letters stays plain.
        assertNull(own.correction("rust"))
        assertNull(own.correction("Rust"))
        listOf("Zorblatt", "GitHub", "Rust").forEach(words::removeAdded)
        assertTrue(own.suggest("zorb").none { it.text == "Zorblatt" })
    }

    @Test fun neverSuggestsUnratedWords() {
        assertTrue(listOf("shi", "fuc", "shot", "duck").flatMap { dictionary.search(it, slips, limit = 20) }.none { it.frequency == 0 })
    }

    @Test fun agreesWithAPlainSearch() {
        // The pruned walk must find what checking each word on its own finds.
        val some = dictionaryLines.filterIndexed { i, _ -> i % 40 == 0 }
        val small = Dictionary(some)
        for (typed in listOf("hous", "wprk", "abotu", "computr", "re", "strng", "dont")) {
            val pruned = small.search(typed, slips, limit = 1000).map { it.word to it.cost }.toSet()
            val plain = some.flatMap { Dictionary(listOf(it)).search(typed, slips) }.map { it.word to it.cost }.toSet()
            assertEquals(typed, plain, pruned)
        }
    }

    private companion object {
        val file = File("src/main/assets/words_en.txt")
        val dictionaryLines = file.readLines().map { it.substringBefore('\t') to it.substringAfter('\t').toInt() }
        val dictionary = Dictionary.read(file.bufferedReader())
        val model = LanguageModel.read(File("src/main/assets/model_en.bin").inputStream())
        val slips = Slips(Geometry.centres(Arrangement.QWERTY))
    }
}
