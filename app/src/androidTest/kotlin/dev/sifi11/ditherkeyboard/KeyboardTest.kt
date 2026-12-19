package dev.sifi11.ditherkeyboard

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import dev.sifi11.ditherkeyboard.data.TerminalRow
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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
        val ime = "${app.packageName}/dev.sifi11.ditherkeyboard.ime.DitherKeyboardService"
        // A slow emulator's own launcher can hang, and its "isn't responding" dialog would cover the app.
        device.executeShellCommand("settings put global hide_error_dialogs 1")
        device.executeShellCommand("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
        device.executeShellCommand("ime enable $ime")
        device.executeShellCommand("ime set $ime")
        set { settings.mode = "DARK"; settings.palette = "SLATE"; settings.terminalRow = TerminalRow.Auto.name; settings.numberRow = false; settings.kept = "" }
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

    @Test fun ctrlWorksInTheTerminalRow() {
        set { settings.terminalRow = TerminalRow.Always.name }
        type("abc")
        tap("Ctrl")
        type("a")
        tap("Delete")
        assertTrue(look(By.text("Try it here")) != null)
        shot("terminal")
    }

    /** Diagnostic: do screen readers hear about changes in the keyboard's window? */
    @Test fun keyboardChangesReachAccessibility() {
        val events = java.util.Collections.synchronizedList(ArrayList<String>())
        val ui = instrumentation.uiAutomation
        look(By.desc("Q"))
        val window = ui.windows.firstOrNull { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.id
        ui.setOnAccessibilityEventListener { events += "window=${it.windowId} type=${android.view.accessibility.AccessibilityEvent.eventTypeToString(it.eventType)} changes=${it.contentChangeTypes}" }
        val q = look(By.desc("Q"))!!.visibleCenter
        device.click(q.x, q.y)
        Thread.sleep(2000)
        val cached = device.findObject(By.desc("q")) != null
        ui.clearCache()
        val fresh = device.findObject(By.desc("q")) != null
        ui.setOnAccessibilityEventListener(null)
        val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")!!
        File(dir, "accessibility.txt").writeText("keyboard window=$window cached=$cached fresh=$fresh\n" + events.joinToString("\n"))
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

    private fun tap(desc: String) {
        val at = key(desc).visibleCenter
        device.click(at.x, at.y)
        device.waitForIdle()
    }

    private fun hold(desc: String) {
        val at = key(desc).visibleCenter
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

    private fun expect(text: String) {
        val end = System.currentTimeMillis() + WAIT
        while (field().text != text && System.currentTimeMillis() < end) Thread.sleep(50)
        assertEquals(text, field().text)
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
