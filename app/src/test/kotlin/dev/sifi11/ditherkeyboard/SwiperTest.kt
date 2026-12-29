package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.keys.Arrangement
import dev.sifi11.ditherkeyboard.keys.Geometry
import dev.sifi11.ditherkeyboard.keys.Layouts
import dev.sifi11.ditherkeyboard.keys.Page
import dev.sifi11.ditherkeyboard.typing.Context
import dev.sifi11.ditherkeyboard.typing.Dictionary
import dev.sifi11.ditherkeyboard.typing.Habits
import dev.sifi11.ditherkeyboard.typing.Hold
import dev.sifi11.ditherkeyboard.typing.LanguageModel
import dev.sifi11.ditherkeyboard.typing.Personal
import dev.sifi11.ditherkeyboard.typing.Point
import dev.sifi11.ditherkeyboard.typing.Slips
import dev.sifi11.ditherkeyboard.typing.Suggester
import dev.sifi11.ditherkeyboard.typing.Swipe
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

    private fun suggester(arrangement: Arrangement = Arrangement.QWERTY, personal: Personal = Personal(), habits: Habits = Habits()): Suggester {
        val centres = Geometry.centres(arrangement)
        return Suggester(dictionary, Slips(centres), model, UserWords(personal = personal, habits = habits), swiper = Swiper(centres))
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

    @Test fun theSentenceSettlesCloseCalls() {
        val swiper = suggester()
        // Halfway between "wine" and "wind", with the same words right before.
        val between = path("wine").zip(path("wind")).map { (a, b) -> Point((a.x + b.x) / 2, (a.y + b.y) / 2) }
        fun read(text: String) = swiper.swipe(between, Context("of", "the"), Context.sentence(text)).first()
        assertEquals("wind", read("because of the "))
        assertEquals("wine", read("They drank a bottle of the "))
        // A clear swipe is what it is, whatever the sentence is about.
        assertEquals("hello", swiper.swipe(path("hello"), Context("asked", "for"), Context.sentence("She was in trouble and asked for ")).first())
    }

    @Test fun followsTheUsersAim() {
        val habits = Habits()
        val swiper = suggester(habits = habits)
        val words = listOf("have", "some", "time", "like", "your", "water", "should", "never")
        // Half a key up and to the left, most of these are read as something else.
        val before = words.count { swiper.swipe(path(it, off = -50f), hold = HOLD).firstOrNull() == it }
        for (w in listOf("something", "people", "because", "world", "keyboard", "think", "problem", "friend", "just", "question")) {
            repeat(3) { habits.learn(Swipe(path(w, off = -50f), listOf(w), HOLD, swiper.swiper!!, w), "en") }
        }
        val after = words.count { swiper.swipe(path(it, off = -50f), hold = HOLD).firstOrNull() == it }
        assertTrue("$before, then $after of ${words.size}", after > before && after >= words.size - 1)
        // Clean swipes are still read, and other ways of holding the phone are other habits.
        for (w in words) assertEquals(w, swiper.swipe(path(w), hold = HOLD).first())
        assertTrue(habits.known(Hold("QWERTY", wide = true), "en").aim.isEmpty())
    }

    @Test fun followsTheShapeAWordIsGiven() {
        val habits = Habits()
        val swiper = suggester(habits = habits)
        // "the" by way of both ends of the bottom row, which is nothing like a line from T to H to E.
        val round = path("tzmhe")
        fun reads() = "the" in swiper.swipe(round, hold = HOLD)
        assertTrue(!reads())
        repeat(2) { habits.learn(Swipe(round, listOf("then", "the"), HOLD, swiper.swiper!!, "the"), "") }
        assertTrue("two swipes are no habit", habits.known(HOLD, "").shapes.isEmpty())
        habits.learn(Swipe(round, listOf("then", "the"), HOLD, swiper.swiper!!, "the"), "")
        assertTrue(reads())
        assertEquals("the", swiper.swipe(path("the"), hold = HOLD).first())
    }

    @Test fun aTouchIsNotASwipe() {
        assertTrue(suggester().swipe(listOf(Point(1f, 1f))).isEmpty())
        assertTrue(suggester().swipe(listOf(Point(1f, 1f), Point(1.1f, 1f))).isEmpty())
    }

    private companion object {
        val HOLD = Hold("QWERTY")
        val assets = File("src/main/assets")
        val dictionary = Dictionary.read(File(assets, "words_en.txt").bufferedReader())
        val model = LanguageModel.read(File(assets, "model_en.bin").inputStream())
    }
}
