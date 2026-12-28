package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.keys.Arrangement
import dev.sifi11.ditherkeyboard.keys.Geometry
import dev.sifi11.ditherkeyboard.keys.Layouts
import dev.sifi11.ditherkeyboard.keys.Page
import dev.sifi11.ditherkeyboard.typing.Context
import dev.sifi11.ditherkeyboard.typing.Dictionary
import dev.sifi11.ditherkeyboard.typing.LanguageModel
import dev.sifi11.ditherkeyboard.typing.Personal
import dev.sifi11.ditherkeyboard.typing.Point
import dev.sifi11.ditherkeyboard.typing.Slips
import dev.sifi11.ditherkeyboard.typing.Suggester
import dev.sifi11.ditherkeyboard.typing.Swiper
import dev.sifi11.ditherkeyboard.typing.UserWords
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Swipes over the real layouts, against the word list and model the app ships. */
class SwiperTest {
    /** A finger going straight from key to key of [word] on a phone-sized keyboard, [off] pixels low and to the right. */
    private fun path(word: String, arrangement: Arrangement = Arrangement.QWERTY, numberRow: Boolean = false, off: Float = 0f): List<Point> {
        val keys = Geometry.place(Layouts.rows(Page.Letters, arrangement, numberRow), 1080f, 150f)
        val stops = word.map { c -> keys.first { it.key.label == c.toString() }.let { it.centerX + off to (it.top + it.bottom) / 2 + off } }
        return (listOf(stops.first()) + stops.zipWithNext().flatMap { (a, b) -> (1..8).map { (a.first + (b.first - a.first) * it / 8) to (a.second + (b.second - a.second) * it / 8) } })
            .map { Geometry.point(keys, it.first, it.second)!! }
    }

    private fun suggester(arrangement: Arrangement = Arrangement.QWERTY, personal: Personal = Personal()): Suggester {
        val centres = Geometry.centres(arrangement)
        return Suggester(dictionary, Slips(centres), model, UserWords(personal = personal), swiper = Swiper(centres))
    }

    @Test fun readsWords() {
        val swiper = suggester()
        for (w in listOf("we", "the", "world", "keyboard", "something", "because", "people")) {
            assertEquals(w, swiper.swipe(path(w)).first())
            assertEquals(w, swiper.swipe(path(w, off = 25f)).first())
        }
    }

    @Test fun readsEveryLayout() {
        for (a in Arrangement.entries - Arrangement.RUSSIAN) for (row in listOf(false, true)) assertEquals("$a", "keyboard", suggester(a).swipe(path("keyboard", a, row)).first())
    }

    @Test fun theWordsBeforeDecide() {
        val swiper = suggester()
        // Both leave the same mark.
        assertEquals("to", swiper.swipe(path("to"), Context("I", "want")).first())
        assertEquals("don't", swiper.swipe(path("dont"), Context(Context.START, "I")).first())
    }

    @Test fun whereTheFingerLiftsCounts() {
        // "help" is far likelier here, but ends a key further along.
        assertEquals("hello", suggester().swipe(path("hello"), Context(Context.START, "The")).first())
        assertEquals("help", suggester().swipe(path("help"), Context(Context.START, "The")).first())
    }

    @Test fun readsTheUsersOwnWords() {
        val personal = Personal()
        repeat(3) { personal.learn("zorblat", Context()) }
        assertTrue("zorblat" in suggester(personal = personal).swipe(path("zorblat")))
    }

    @Test fun aTouchIsNotASwipe() {
        assertTrue(suggester().swipe(listOf(Point(1f, 1f))).isEmpty())
        assertTrue(suggester().swipe(listOf(Point(1f, 1f), Point(1.1f, 1f))).isEmpty())
    }

    private companion object {
        val assets = File("src/main/assets")
        val dictionary = Dictionary.read(File(assets, "words_en.txt").bufferedReader())
        val model = LanguageModel.read(File(assets, "model_en.bin").inputStream())
    }
}
