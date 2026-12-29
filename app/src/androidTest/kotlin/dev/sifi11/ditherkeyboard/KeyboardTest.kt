package dev.sifi11.ditherkeyboard

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import design.dither.theme.DitherPalette
import design.dither.theme.ThemeMode
import dev.sifi11.ditherkeyboard.data.TerminalRow
import dev.sifi11.ditherkeyboard.keys.Language
import dev.sifi11.ditherkeyboard.launcher.Look
import java.io.File
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

/** Turns the real keyboard on, types on it by touch, and takes the pictures in docs/images. */
@RunWith(AndroidJUnit4::class)
class KeyboardTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val app = instrumentation.targetContext
    private val settings get() = DitherKeyboardApp.instance.settings

    /** Says what was on screen when a test failed. */
    @get:Rule val report = object : TestWatcher() {
        override fun failed(e: Throwable, description: Description) {
            val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
            device.takeScreenshot(File(dir, "failed-${description.methodName}.png"))
            device.dumpWindowHierarchy(File(dir, "failed-${description.methodName}.xml"))
            File(dir, "failed-${description.methodName}.log").writeText(device.executeShellCommand("logcat -d -t 1500"))
        }
    }

    @Before fun open() {
        // A launcher on the device would bring its own look.
        disconnect()
        val ime = "${app.packageName}/dev.sifi11.ditherkeyboard.ime.DitherKeyboardService"
        // A slow emulator's own launcher can hang, and its "isn't responding" dialog would cover the app.
        device.executeShellCommand("settings put global hide_error_dialogs 1")
        device.executeShellCommand("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
        device.executeShellCommand("ime enable $ime")
        device.executeShellCommand("ime set $ime")
        set { settings.mode = "DARK"; settings.palette = "SLATE"; settings.terminalRow = TerminalRow.Auto.name; settings.numberRow = false; settings.commaByPeriod = false; settings.roundKeys = false; settings.dictation = false; settings.added = ""; settings.autocorrect = true; settings.predictions = true; settings.learns = true; settings.swipe = true; Language.entries.forEach { settings.turn(it, it == Language.English) }; settings.use(Language.English); settings.arrange(Language.Russian, Language.Russian.layouts.first())
            DitherKeyboardApp.instance.run { forgetLearned(); packs.remove(Language.Russian) }
        }
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        field().click()
        key("Space")
    }

    @Test fun typesCorrectsAndTakesItBack() {
        type("teh")
        // The word list loads on first use; the strip marks the fix once it has.
        assertNotNull("no suggestion", look(By.text("The")))
        shot("typing")
        tap("Space")
        expect("The ")
        tap("Delete")
        expect("Teh ")
        tap("Delete")
        type("e")
        tap("Space")
        tap("Space")
        expect("Tehe. ")
    }

    @Test fun swipesWords() {
        type("teh")
        // Swipes are read once the word list has loaded.
        assertNotNull("no suggestion", look(By.text("The")))
        tap("Space")
        swipe("hello")
        expect("The hello")
        swipe("world", shot = "swipe")
        expect("The hello world")
        tap("Delete")
        expect("The hello ")
        // With swiping off, sliding only moves to another key.
        set { settings.swipe = false }
        device.pressBack()
        // "hello" was left alone, so once the keyboard goes away it has been learned from. It can be forgotten too.
        val swiping = DitherKeyboardApp.instance.swiping
        val end = System.currentTimeMillis() + WAIT
        while (!swiping.known && System.currentTimeMillis() < end) Thread.sleep(50)
        assertTrue("nothing was learned from swiping", swiping.known)
        set { DitherKeyboardApp.instance.forgetLearned() }
        assertTrue("it wasn't forgotten", !swiping.known)
        field().click()
        slide("w", "r")
        expect("The hello r")
    }

    @Test fun predictsAndLearns() {
        type("thank")
        tap("Space")
        // "you" follows "thank" for nearly everyone.
        tapText("you")
        expect("Thank you ")
        assertNotNull("no next words", look(By.desc("Tools")))
        shot("next")
        // A word nobody else uses is the user's own after the second time, and comes up from its start.
        repeat(2) {
            type("zorblat")
            tap("Space")
        }
        expect("Thank you zorblat zorblat ")
        type("a")
        tap("Space")
        type("zorb")
        assertNotNull("the word wasn't learned", look(By.text("zorblat")))
        shot("learned")
        // Holding it forgets it.
        val at = look(By.text("zorblat"))!!.visibleCenter
        device.swipe(at.x, at.y, at.x, at.y, 200)
        assertTrue("the word wasn't forgotten", gone(By.text("zorblat")))
    }

    @Test fun mendsTheWordUnderTheCursor() {
        // Left wrong on purpose, then gone back to.
        set { settings.autocorrect = false }
        type("definately")
        tap("Space")
        expect("Definately ")
        // At its end.
        tap("Delete")
        expect("Definately")
        assertNotNull("nothing at the end of the word", look(By.text("Definitely")))
        assertNotNull("the tools are out of reach", look(By.desc("Tools")))
        // In the middle of it: a letter goes in where the cursor is, and the word is still replaced whole.
        cursorLeft(4)
        type("t")
        expect("Definattely")
        shot("mend")
        tapText("Definitely")
        expect("Definitely ")
        // In front of it, with more text after: no space is added.
        type("definately")
        tap("Space")
        type("so")
        expect("Definitely definately so")
        cursorLeft(13)
        tapText("definitely")
        expect("Definitely definitely so")
    }

    @Test fun typesWhereTheCursorWent() {
        // The word was still being typed when the cursor moved into it.
        type("so")
        cursorLeft(1)
        type("x")
        expect("Sxo")
    }

    @Test fun addsWordsToTheDictionary() {
        device.pressBack()
        assertTrue("the keyboard is still there", gone(By.desc("Space")))
        tapText("Your words")
        look(By.desc("Word to add"))!!.click()
        key("Space")
        type("zorblat")
        tapText("Add")
        assertNotNull("nothing says it was added", look(By.text("Added zorblat")))
        assertEquals("zorblat", settings.added)
        device.pressBack()
        assertTrue("the keyboard is still there", gone(By.desc("Space")))
        assertNotNull("the word isn't listed", look(By.desc("Remove zorblat")))
        shot("dictionary")
        device.pressBack()
        look(By.desc("Try the keyboard"))!!.click()
        key("Space")
        type("zorb")
        tapText("Zorblat")
        expect("Zorblat ")
    }

    @Test fun startsSentencesWithACapital() {
        type("hi")
        tap("Space")
        tap("Space")
        type("yes")
        expect("Hi. Yes")
    }

    @Test fun symbolsHoldsAndCursor() {
        // Holding a key offers its alternates; the digit comes first.
        hold("W")
        expect("2")
        tap("Symbols")
        tap("@")
        tap("Letters")
        type("ab")
        expect("2@ab")
        // Dragging the space bar moves the cursor.
        val space = key("Space").visibleBounds
        device.swipe(space.centerX(), space.centerY(), space.left + 8, space.centerY(), 40)
        type("x")
        val text = field().text
        assertTrue(text, text.length == 5 && !text.endsWith("x"))
    }

    @Test fun commaMovesNextToThePeriod() {
        assertTrue(center(",").x < center("Space").x)
        set { settings.commaByPeriod = true }
        val end = System.currentTimeMillis() + WAIT
        while (center(",").x < center("Space").x) {
            assertTrue("the comma never moved", System.currentTimeMillis() < end)
            Thread.sleep(50)
        }
        type("hi")
        tap(",")
        expect("Hi,")
        shot("comma")
    }

    @Test fun keysStayRoundUnderTheFinger() {
        // Just inside the corner of a key: bare at rest, and filled once the key squares off.
        val square = corner("Symbols", "square")
        assertTrue("the key didn't square off", square.first.corner != square.second.corner)
        set { settings.roundKeys = true }
        device.waitForIdle()
        // The first press turned the page, so the key in its place is a new one, with nothing left to dissolve.
        val round = corner("Letters", "round", square.first)
        assertEquals("the key changed shape", round.first.corner, round.second.corner)
    }

    @Test fun ctrlWorksInTheTerminalRow() {
        set { settings.terminalRow = TerminalRow.Always.name }
        type("abc")
        tap("Ctrl")
        type("a")
        tap("Delete")
        assertTrue(look(By.text("Try it here")) != null)
        shot("terminal")
    }

    @Test fun micReplacesHide() {
        val corner = key("Hide keyboard").visibleBounds
        val hide = pixels(corner)
        set { settings.dictation = true }
        key("Dictate")
        assertTrue("the hide button is still there", device.wait(Until.gone(By.desc("Hide keyboard")), WAIT))
        // Screen readers hear about the mic a moment before it is drawn.
        val end = System.currentTimeMillis() + WAIT
        while (pixels(corner).contentEquals(hide)) {
            assertTrue("the mic was never drawn", System.currentTimeMillis() < end)
            Thread.sleep(50)
        }
        shot("mic")
    }

    @Test fun micListensInTheKeyboard() {
        device.executeShellCommand("pm grant ${app.packageName} android.permission.RECORD_AUDIO")
        set { settings.dictation = true }
        tap("Dictate")
        // The strip turns over to dictation, whether this emulator can recognise speech or only says it can't.
        assertTrue("the strip never showed dictation", gone(By.desc("Paste")))
        field()
        shot("listening")
        // Typing ends it, and the word typed goes in as usual.
        type("a")
        tap("Space")
        tap("Tools")
        assertNotNull("the tools didn't come back", look(By.desc("Paste")))
        assertNotNull(look(By.desc("Dictate")))
        assertTrue(field().text, field().text.trimEnd().endsWith("a", ignoreCase = true))
    }

    @Test fun typesInTwoLanguages() {
        // One language: emoji have their key, and there is no globe.
        key("Emoji")
        assertTrue(device.findObject(By.desc("Next language")) == null)
        set { settings.turn(Language.Russian, true) }
        reopen()
        type("hi")
        tap("Space")
        tap("Next language")
        // A layout works without its pack.
        type("мир")
        shot("russian")
        expect("Hi мир")
        tap("Space")
        // Holding the globe lists the languages.
        hold("Next language")
        assertNotNull("no list of languages", look(By.text("Русский")))
        shot("languages")
        tapText("English")
        type("yes")
        expect("Hi мир yes")
        // Holding the comma brings the emoji, whose key the globe took.
        hold(",")
        assertNotNull("no emoji", look(By.desc("Smileys")))
        tap("Letters")
        assertEquals(Language.English, settings.language)
        // Each language learns its own words.
        val app = DitherKeyboardApp.instance
        var known = false
        set { known = app.words(Language.English).personal.count("мир") > 0 }
        assertTrue("English learned a Russian word", !known)
    }

    /** With a pack, if tools/build-packs.py has made one to push here before the test. */
    @Test fun suggestsInRussian() {
        val pack = File("/data/local/tmp/ru.ditherpack")
        assumeTrue("No pack to test with", device.executeShellCommand("ls $pack").trim() == pack.path)
        val copy = File(app.cacheDir, "ru.ditherpack")
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("cat $pack")).use { from -> copy.outputStream().use(from::copyTo) }
        assertEquals("the pack was refused", Language.Russian, copy.inputStream().use(DitherKeyboardApp.instance.packs::install))
        set { settings.turn(Language.Russian, true); settings.use(Language.Russian) }
        reopen()
        type("еще")
        assertNotNull("no suggestion", look(By.text("Ещё")))
        shot("russian-suggestions")
        tap("Space")
        expect("Ещё ")
        swipe("привет")
        expect("Ещё привет")
    }

    @Test fun settingsAreInCategories() {
        device.pressBack()
        assertTrue("the keyboard is still there", gone(By.desc("Space")))
        for (page in listOf("Look", "Keys", "Typing", "Your words", "About")) {
            tapText(page)
            assertTrue("$page didn't open", gone(By.desc("Try the keyboard")))
            shot("settings-${page.lowercase().replace(' ', '-')}")
            device.pressBack()
            assertNotNull("$page didn't go back", look(By.desc("Try the keyboard")))
        }
        tapText("Languages")
        assertNotNull(look(By.text("More languages")))
        shot("settings-languages")
        tapText("Russian")
        assertNotNull("no way to get the pack", look(By.text("Choose the file")))
        tapText("Type in Russian")
        waitFor("Russian to be on") { Language.Russian in settings.languages }
        shot("settings-russian")
        device.pressBack()
        assertNotNull("back skipped the languages", look(By.desc("Move Russian up")))
        tap("Move Russian up")
        waitFor("Russian to be first") { settings.languages.first() == Language.Russian }
    }

    @Test fun pictures() {
        type("hello")
        shot("dark")
        tap("Space")
        tap("Emoji")
        assertNotNull(look(By.desc("Smileys")))
        shot("emoji")
        tap("Letters")
        set { settings.mode = "LIGHT"; settings.palette = "MOSS"; settings.numberRow = true }
        key("1")
        shot("light")
        device.pressBack()
        device.wait(Until.gone(By.desc("Space")), WAIT)
        shot("settings")
    }

    @Test fun wearsTheLaunchersLook() {
        connect()
        // The launcher's look wins, and a change there shows up here.
        waitFor("the launcher's look") { settings.look == Look(DitherPalette.MOSS, ThemeMode.LIGHT, 1f) }
        launcher("theme", Bundle().apply { putString("palette", "ROSE"); putString("mode", "DARK"); putFloat("dither", 0.5f) })
        waitFor("the launcher's change") { settings.look == Look(DitherPalette.ROSE, ThemeMode.DARK, 0.5f) }
        shot("matched")
        // A change here reaches the launcher.
        set { DitherKeyboardApp.instance.link.push(Look(DitherPalette.DUNE, ThemeMode.BLACK, 1f)) }
        waitFor("the change to reach the launcher") { launcher("state").getString("palette") == "DUNE" }
        // Not matching brings back the keyboard's own look.
        set { settings.matchLauncher = false }
        assertEquals(Look(DitherPalette.SLATE, ThemeMode.DARK, 1f), settings.look)
    }

    @Test fun asksAndInsertsTheAnswer() {
        connect()
        waitFor("the link") { DitherKeyboardApp.instance.link.linked }
        type("hi")
        // The strip offers the next word once this one is finished; the tools are a tap away.
        tap("Space")
        tap("Tools")
        tap("Select all")
        tapText("Ask Dither")
        assertNotNull("not working on it", look(By.text("Working…")))
        assertNotNull("no answer", look(By.text("Insert")))
        shot("answer")
        tapText("Insert")
        expect("Answer to Hi ")
    }

    @After fun disconnect() = set {
        val link = DitherKeyboardApp.instance.link
        link.forget()
        link.candidates = emptyList()
        link.refresh()
        settings.launcherLook = null
        settings.matchLauncher = true
    }

    /** Points the keyboard at [FakeLauncher], in this test's own package. */
    private fun connect() = set {
        val link = DitherKeyboardApp.instance.link
        link.candidates = listOf(instrumentation.context.packageName)
        link.refresh()
    }

    private fun launcher(method: String, extras: Bundle? = null): Bundle =
        app.contentResolver.call(Uri.parse("content://${instrumentation.context.packageName}.link"), method, null, extras)!!

    private fun waitFor(what: String, met: () -> Boolean) {
        val end = System.currentTimeMillis() + WAIT
        while (!met()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Waited too long for $what; the look is ${settings.look}")
            Thread.sleep(50)
        }
    }

    /** Brings the keyboard up afresh, as it reads its languages when it opens. */
    private fun reopen() {
        device.pressBack()
        assertTrue("the keyboard is still there", gone(By.desc("Space")))
        field().click()
        key("Space")
    }

    /** Moves the cursor [by] letters, with the arrows in the terminal row. */
    private fun cursorLeft(by: Int) {
        set { settings.terminalRow = TerminalRow.Always.name }
        repeat(by) { tap("Left") }
        set { settings.terminalRow = TerminalRow.Never.name }
        assertTrue("the terminal row is still there", gone(By.desc("Left")))
    }

    private fun tapText(text: String) {
        val at = (look(By.text(text)) ?: throw AssertionError("\"$text\" isn't on screen")).visibleCenter
        device.click(at.x, at.y)
        device.waitForIdle()
    }

    private fun set(change: () -> Unit) = instrumentation.runOnMainSync(change)

    private fun field(): UiObject2 = look(By.clazz("android.widget.EditText")) ?: throw AssertionError("The text field isn't on screen")
    private fun find(desc: String): UiObject2 = look(By.desc(desc)) ?: throw AssertionError("\"$desc\" isn't on screen")

    /** Waits for [what], reading the screen afresh each time rather than from the test's cache. */
    private fun look(what: BySelector): UiObject2? {
        val end = System.currentTimeMillis() + WAIT
        while (true) {
            instrumentation.uiAutomation.clearCache()
            device.findObject(what)?.let { return it }
            if (System.currentTimeMillis() > end) return null
            Thread.sleep(50)
        }
    }
    private fun key(desc: String) = find(desc)

    /** The middle of the key called [desc]. Looks again if it is drawn anew between being found and being measured. */
    private fun center(desc: String): Point {
        val end = System.currentTimeMillis() + WAIT
        while (true) {
            try {
                return key(desc).visibleCenter
            } catch (e: StaleObjectException) {
                if (System.currentTimeMillis() > end) throw e
            }
        }
    }

    /** Waits for [what] to leave the screen, reading it afresh each time. */
    private fun gone(what: BySelector): Boolean {
        val end = System.currentTimeMillis() + WAIT
        while (true) {
            instrumentation.uiAutomation.clearCache()
            if (device.findObject(what) == null) return true
            if (System.currentTimeMillis() > end) return false
            Thread.sleep(50)
        }
    }

    private fun tap(desc: String) {
        val at = center(desc)
        device.click(at.x, at.y)
        device.waitForIdle()
    }

    /** The colours of a key's cap: just inside its [corner], and on its [face], clear of the letter. */
    private data class Cap(val corner: Int, val face: Int)

    /**
     * How [desc]'s cap looks at rest and with a finger on it. It has to be a wide key at the left edge: Compose reports
     * narrow ones at the size of a touch target, not where they are drawn. Screen readers hear about a key a moment
     * before it is drawn, so pass how it should look at [rest], if known, to wait for that.
     */
    private fun corner(desc: String, shot: String, rest: Cap? = null): Pair<Cap, Cap> {
        val key = key(desc).visibleBounds
        val dp = app.resources.displayMetrics.density
        fun colour(x: Float, y: Float) = pixels(Rect(x.toInt(), y.toInt(), x.toInt() + 1, y.toInt() + 1)).single()
        // The cap starts 2.5 by 3.5 dp into the cell. The first is outside its corner when round, inside when square;
        // the second only changes when the key lights up.
        fun cap() = Cap(colour(key.left + 4.5f * dp, key.top + 5.5f * dp), colour(key.exactCenterX(), key.top + 8f * dp))
        val drawn = System.currentTimeMillis() + WAIT
        var before = cap()
        while (rest != null && before != rest) {
            assertTrue("$desc was never drawn at rest", System.currentTimeMillis() < drawn)
            Thread.sleep(50)
            before = cap()
        }
        val since = SystemClock.uptimeMillis()
        fun touch(action: Int) {
            val event = MotionEvent.obtain(since, SystemClock.uptimeMillis(), action, key.exactCenterX(), key.exactCenterY(), 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            instrumentation.uiAutomation.injectInputEvent(event, true)
            event.recycle()
        }
        touch(MotionEvent.ACTION_DOWN)
        try {
            val end = System.currentTimeMillis() + WAIT
            while (cap().face == before.face) {
                assertTrue("$desc never lit up", System.currentTimeMillis() < end)
                Thread.sleep(50)
            }
            shot(shot)
            return before to cap()
        } finally {
            touch(MotionEvent.ACTION_UP)
        }
    }

    private fun hold(desc: String) {
        val at = center(desc)
        device.swipe(at.x, at.y, at.x, at.y, 150)
        device.waitForIdle()
    }

    /** Taps each letter, upper or lower case as the keys show them. */
    private fun type(text: String) = text.forEach { c ->
        val key = look(By.desc(java.util.regex.Pattern.compile("[$c${c.uppercase()}]"))) ?: throw AssertionError("no key for $c")
        val at = key.visibleCenter
        device.click(at.x, at.y)
        device.waitForIdle()
    }

    /**
     * Slides from one key straight to another. The touches are sent together, without waiting for each to be handled:
     * on a slow emulator the first key would otherwise count as held.
     */
    private fun slide(from: String, to: String) {
        val start = center(from)
        val end = center(to)
        val since = SystemClock.uptimeMillis()
        for ((action, at) in listOf(MotionEvent.ACTION_DOWN to start, MotionEvent.ACTION_MOVE to end, MotionEvent.ACTION_UP to end)) {
            val event = MotionEvent.obtain(since, SystemClock.uptimeMillis(), action, at.x.toFloat(), at.y.toFloat(), 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            instrumentation.uiAutomation.injectInputEvent(event, false)
            event.recycle()
        }
        device.waitForIdle()
    }

    /** Slides a finger over the letters of [word], taking a picture on the way if [shot] names one. */
    private fun swipe(word: String, shot: String? = null) {
        val stops = word.map { c ->
            (look(By.desc(java.util.regex.Pattern.compile("[$c${c.uppercase()}]"))) ?: throw AssertionError("no key for $c")).visibleCenter
        }
        val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val camera = if (shot != null && dir != null) thread {
            Thread.sleep(500)
            device.takeScreenshot(File(dir, "$shot.png"))
        } else null
        device.swipe(stops.toTypedArray(), 40)
        camera?.join()
        device.waitForIdle()
    }

    private fun expect(text: String) {
        val end = System.currentTimeMillis() + WAIT
        while (field().text != text && System.currentTimeMillis() < end) Thread.sleep(50)
        assertEquals(text, field().text)
    }

    /** What is drawn on screen inside [area]. */
    private fun pixels(area: Rect): IntArray {
        val screen = instrumentation.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
        return IntArray(area.width() * area.height()).also { screen.getPixels(it, 0, area.width(), area.left, area.top, area.width(), area.height()) }
    }

    private fun shot(name: String) {
        val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        device.waitForIdle()
        device.takeScreenshot(File(dir, "$name.png"))
    }

    private companion object {
        const val WAIT = 10_000L
    }
}
