package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.keys.Arrangement
import dev.sifi11.ditherkeyboard.keys.Geometry
import dev.sifi11.ditherkeyboard.typing.Context
import dev.sifi11.ditherkeyboard.typing.Habits
import dev.sifi11.ditherkeyboard.typing.Hold
import dev.sifi11.ditherkeyboard.typing.Point
import dev.sifi11.ditherkeyboard.typing.Swipe
import dev.sifi11.ditherkeyboard.typing.Swiper
import dev.sifi11.ditherkeyboard.typing.UserWords
import java.io.StringReader
import java.io.StringWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitsTest {
    private val centres = Geometry.centres(Arrangement.QWERTY)
    private val swiper = Swiper(centres)
    private val hold = Hold("QWERTY")
    private var saves = 0
    private val habits = Habits { saves++ }
    private val words = UserWords(habits = habits, language = "en")

    /** A swipe along [word], [dx] keys to the right. */
    private fun swipe(word: String, vararg guesses: String, dx: Float = 0.2f) =
        Swipe(word.map { centres.getValue(it) }.map { Point(it.first + dx, it.second) }, guesses.toList().ifEmpty { listOf(word) }, hold, swiper)

    private fun learn(word: String, dx: Float = 0.2f, times: Int = 1) = repeat(times) { habits.learn(swipe(word, dx = dx).copy(word = word), "en") }
    private fun aim(c: Char) = habits.known(hold, "en").aim[c]?.x ?: 0f
    private fun shapes() = habits.known(hold, "en").shapes.keys

    @Test fun anAimBuildsUpAndStaysWithinHalfAKey() {
        learn("hello")
        assertTrue("${aim('h')}", aim('h') in 0.001f..0.1f)
        learn("hello", times = 60)
        assertEquals(0.2f, aim('h'), 0.03f)
        learn("hello", dx = 0.9f, times = 200)
        assertEquals(0.5f, aim('h'), 0.01f)
    }

    @Test fun aNewHabitReplacesAnOldOne() {
        learn("hello", dx = 0.3f, times = 100)
        learn("hello", dx = -0.3f, times = 100)
        assertTrue("${aim('h')}", aim('h') < -0.15f)
    }

    @Test fun aimIsSharedByLanguagesAndShapesAreNot() {
        learn("hello", times = 3)
        assertEquals(setOf("hello"), shapes())
        assertTrue(habits.known(hold, "fr").aim.isNotEmpty())
        assertTrue(habits.known(hold, "fr").shapes.isEmpty())
        assertTrue(habits.known(Hold("AZERTY"), "en").aim.isEmpty())
    }

    @Test fun learnsOnceTheWordIsLeftAlone() {
        words.swiped(swipe("hello"))
        words.finished("hello", Context())
        assertEquals(0, saves)
        words.finished("there", Context())
        assertEquals(1, saves)
    }

    @Test fun aPickedWordCountsForMore() {
        val picked = Habits()
        UserWords(habits = picked, language = "en").run {
            swiped(swipe("hello", "help", "hello"))
            finished("hello", Context())
            settle()
        }
        learn("hello")
        assertTrue(picked.known(hold, "en").aim.getValue('h').x > aim('h'))
    }

    @Test fun learnsNothingFromASwipeTakenBack() {
        // Before it is finished, after, by typing something else, and by replacing it.
        words.swiped(swipe("hello"))
        words.unswiped()
        words.finished("hello", Context())
        words.settle()
        words.swiped(swipe("hello"))
        words.finished("hello", Context())
        words.erased()
        words.settle()
        words.swiped(swipe("hello"))
        words.finished("goodbye", Context())
        words.settle()
        words.swiped(swipe("hello"))
        words.finished("hello", Context())
        words.replaced("hello")
        words.finished("help", Context())
        words.settle()
        assertTrue(habits.isEmpty)
    }

    @Test fun forgetsAWordAndEverything() {
        learn("hello", times = 3)
        learn("world", times = 3)
        words.forget("Hello")
        assertEquals(setOf("world"), shapes())
        habits.clear()
        assertTrue(habits.isEmpty)
        assertEquals(0f, aim('h'))
    }

    @Test fun isTheSameAfterSaving() {
        learn("hello", times = 5)
        val text = StringWriter().also(habits::write).toString()
        val read = Habits()
        read.read(StringReader("nonsense\n\na\tb\tc\td\te\tf\n$text"))
        val was = habits.known(hold, "en")
        val now = read.known(hold, "en")
        assertEquals(was.aim.keys, now.aim.keys)
        for ((c, p) in was.aim) assertEquals(p.x, now.aim.getValue(c).x, 0.01f)
        assertArrayEquals(was.shapes.getValue("hello"), now.shapes.getValue("hello"), 0.01f)
    }
}
