package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.typing.Context
import dev.sifi11.ditherkeyboard.typing.Personal
import dev.sifi11.ditherkeyboard.typing.UserWords
import dev.sifi11.ditherkeyboard.typing.WordStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserWordsTest {
    private class Store(override var added: String = "", override var kept: String = "") : WordStore

    private val store = Store()
    private val personal = Personal()
    private var saves = 0
    private val words = UserWords(store, personal) { saves++ }

    private fun kept(word: String) = word in words.lists.kept

    @Test fun onlyAddsWhatCanBeTyped() {
        assertEquals("Zorblatt", words.add(" Zorblatt "))
        assertEquals("y'all", words.add("y’all"))
        for (w in listOf("", "a", "two words", "mp3", "'tis", "x".repeat(25))) assertNull(w, words.add(w))
        assertEquals(listOf("y'all", "Zorblatt"), words.added)
    }

    @Test fun addsAWordOnceAsLastSpelled() {
        listOf("zed", "apple", "Apple").forEach(words::add)
        assertEquals(listOf("Apple", "zed"), words.added)
        words.removeAdded("APPLE")
        assertEquals(listOf("zed"), words.added)
    }

    @Test fun keepsAWordHoweverItIsWritten() {
        words.keep("Hélko", remember = true)
        words.keep("hélko", remember = true)
        assertEquals(1, words.keptCount)
        assertTrue(kept("helko"))
    }

    @Test fun readsWhatOlderVersionsSaved() {
        // They kept the accents.
        val old = UserWords(Store(added = "Priya\nzed", kept = "teh\nhélko"))
        assertEquals(setOf("teh", "helko"), old.lists.kept)
        assertEquals(mapOf("priya" to "Priya", "zed" to "zed"), old.lists.added)
        old.forget("hélko")
        assertEquals(setOf("teh"), old.lists.kept)
    }

    @Test fun addedWordsCountInEveryLanguageAndTheRestInTheirOwn() {
        // As Settings.store shares them out.
        val other = object : WordStore {
            override var added by store::added
            override var kept = ""
        }
        val russian = UserWords(other)
        words.add("Zorblat")
        assertTrue("zorblat" in russian.lists.added)
        russian.keep("мои", remember = true)
        assertFalse(kept("мои"))
        // Two words, not one with and without an accent.
        assertFalse("мой" in russian.lists.kept)
    }

    @Test fun savesNothingFromAPrivateField() {
        words.keep("teh", remember = false)
        assertTrue(kept("teh"))
        assertEquals("", store.kept)
        assertEquals(0, words.keptCount)
        words.settle()
        assertFalse(kept("teh"))
    }

    @Test fun learnsAWordOnceItStays() {
        words.finished("hello", Context())
        assertEquals(0, personal.count("hello"))
        words.finished("wrold", Context("", "hello"))
        assertEquals(1, personal.count("hello"))
        words.erased()
        words.settle()
        assertEquals(0, personal.count("wrold"))
        assertEquals(1, saves)
    }

    @Test fun learnsWhatWasPutBackInsteadOfTheCorrection() {
        words.finished("the", Context())
        words.putBack("teh", remember = true)
        words.settle()
        assertEquals(0, personal.count("the"))
        assertEquals(1, personal.count("teh"))
        assertTrue(kept("teh"))
    }

    @Test fun learnsTwoWordsOneAfterTheOther() {
        words.finished("thank you", Context())
        words.settle()
        assertEquals(setOf("you"), personal.followers(Context("", "thank")))
    }

    @Test fun forgetsAWordEverywhere() {
        words.add("Zorblat")
        words.keep("zorblat", remember = true)
        words.finished("zorblat", Context())
        words.settle()
        words.finished("zorblat", Context())
        words.forget("Zorblat")
        words.settle()
        assertEquals("", store.added)
        assertEquals("", store.kept)
        assertEquals(0, personal.count("zorblat"))
    }

    @Test fun clearingLeavesAddedWords() {
        words.add("Zorblat")
        words.keep("teh", remember = true)
        words.finished("hello", Context())
        words.settle()
        words.clearLearned()
        assertEquals(listOf("Zorblat"), words.added)
        assertEquals(0, words.keptCount)
        assertEquals(0, personal.size)
    }
}
