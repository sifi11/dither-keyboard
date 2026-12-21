package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.typing.Context
import dev.sifi11.ditherkeyboard.typing.Personal
import java.io.StringReader
import java.io.StringWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalTest {
    private val start = Context()

    @Test fun readsTheContext() {
        assertEquals(Context("see", "you"), Context.of("I will see you "))
        assertEquals(Context("", "Hello"), Context.of("Right. Hello, "))
        assertEquals(Context(), Context.of("Right.  "))
        assertEquals(Context(), Context.of(""))
        assertEquals(Context("0", "o'clock"), Context.of("at 10 o’clock "))
        // A word cut off by the window isn't a word.
        assertEquals(Context("", "b"), Context.of("a".repeat(Context.WINDOW - 3) + " b "))
    }

    @Test fun aWordIsKnownTheSecondTime() {
        val p = Personal()
        p.learn("Priya", Context("is", "called"))
        assertNull(p.form("priya"))
        // The capital of a sentence's first word isn't the word's.
        p.learn("Priya", start)
        assertEquals("Priya", p.form("priya"))
        repeat(2) { p.learn("Yeet", start) }
        assertEquals("yeet", p.form("yeet"))
    }

    @Test fun habitsRaiseTheOdds() {
        val p = Personal()
        val before = Context("on", "my")
        repeat(5) { p.learn("way", before) }
        assertTrue(p.chance("way", before, 0.01f) > 0.3f)
        assertTrue(p.chance("mind", before, 0.01f) < 0.01f)
        assertEquals(0.01f, p.chance("way", Context("a", "long"), 0.01f), 0f)
    }

    @Test fun survivesBeingSaved() {
        val p = Personal()
        p.learn("Hello", start)
        repeat(2) { p.learn("Priya", Context("", "Hello")) }
        val text = StringWriter().also(p::write).toString()
        val back = Personal().apply { read(StringReader(text + "nonsense\n\tx\t-4\n")) }
        assertEquals(text.lines().sorted(), StringWriter().also(back::write).toString().lines().sorted())
        assertEquals("Priya", back.form("priya"))
        assertEquals(setOf("priya"), back.followers(Context("", "Hello")))
    }

    @Test fun forgetsAWordEverywhere() {
        val p = Personal()
        p.learn("secret", start)
        p.learn("word", Context("", "secret"))
        p.learn("secret", Context("secret", "word"))
        p.forget("Secret")
        assertTrue("secret" !in StringWriter().also(p::write).toString())
        assertEquals(1, p.count("word"))
    }

    @Test fun oldHabitsFadeWhenFull() {
        val p = Personal()
        repeat(8) { p.learn("often", start) }
        for (i in 0..6000) p.learn("w" + i.toString().map { 'a' + (it - '0') }.joinToString(""), start)
        assertEquals(4, p.count("often"))
        assertTrue(p.size < 100)
    }
}
