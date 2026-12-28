package dev.sifi11.ditherkeyboard

import android.net.Uri
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import design.dither.theme.DitherPalette
import design.dither.theme.ThemeMode
import dev.sifi11.ditherkeyboard.keys.Language
import dev.sifi11.ditherkeyboard.launcher.Look
import dev.sifi11.ditherkeyboard.launcher.Update
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The link with the real Dither Launcher. Skipped unless a launcher that has one is installed. */
@RunWith(AndroidJUnit4::class)
class LauncherTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val app = instrumentation.targetContext
    private val settings get() = DitherKeyboardApp.instance.settings
    private val link get() = DitherKeyboardApp.instance.link

    @Before fun connect() {
        assumeTrue("No launcher with a link", app.packageManager.resolveContentProvider("$LAUNCHER.link", 0) != null)
        set {
            settings.matchLauncher = true
            link.candidates = listOf(LAUNCHER)
            link.refresh()
        }
        waitFor("the link") { link.linked }
    }

    @After fun disconnect() = set {
        link.showsUpdate = false
        link.candidates = emptyList()
        link.refresh()
        settings.launcherLook = null
    }

    @Test fun sharesOneLook() {
        // Changed in the launcher, and only announced to the keyboard.
        call("theme", extras = Bundle().apply { putString("palette", "PLUM"); putString("mode", "SOFT"); putFloat("dither", 0.5f) })
        waitFor("the launcher's change") { settings.look == Look(DitherPalette.PLUM, ThemeMode.SOFT, 0.5f) }
        // Changed in the keyboard.
        set { link.push(Look(DitherPalette.HARBOR, ThemeMode.DARK, 1f)) }
        waitFor("the launcher to change") { call("state")?.getString("palette") == "HARBOR" }
        assertEquals("DARK", call("state")?.getString("mode"))
    }

    @Test fun sharesEveryPalette() {
        fun change(palette: DitherPalette) = call("theme", extras = Bundle().apply { putString("palette", palette.name); putString("mode", "DARK"); putFloat("dither", 1f) })
        assumeTrue("A launcher from before the bright palettes", change(DitherPalette.BUTTER)?.getString("palette") == "BUTTER")
        for (palette in DitherPalette.entries) {
            change(palette)
            waitFor("$palette to reach the keyboard") { settings.look == Look(palette, ThemeMode.DARK, 1f) }
            set { link.push(Look(palette, ThemeMode.LIGHT, 1f)) }
            waitFor("$palette to reach the launcher") { call("state")?.run { getString("palette") == palette.name && getString("mode") == "LIGHT" } == true }
        }
    }

    @Test fun asksTheLauncherForUpdates() {
        set {
            link.showsUpdate = true
            link.refresh()
        }
        waitFor("the launcher to know about updates") { link.update != null }
        set { link.checkForUpdate() }
        // GitHub may refuse a busy test machine, and that has to reach the keyboard too.
        waitFor("an answer from GitHub") { link.update?.state in setOf(Update.State.Current, Update.State.Available, Update.State.Failed) }
        android.util.Log.i("DitherLink", "Update check: ${link.update}")
    }

    @Test fun asksTheLauncherForLanguages() {
        assumeTrue("A launcher from before it could fetch languages", call("language") != null)
        waitFor("the keyboard to know the launcher can") { link.fetches }
        set { link.fetch(Language.Russian) }
        // It comes in, or GitHub refuses it, which has to reach the keyboard too.
        waitFor("the pack or a reason") { app().packs.file(Language.Russian) != null || link.fetching[Language.Russian]?.problem != null }
        android.util.Log.i("DitherLink", "Pack: ${app().packs.file(Language.Russian)}, ${link.fetching[Language.Russian]}")
        // Only a release of languages can be asked for.
        val refused = call("language", "es", Bundle().apply { putString("action", "download"); putString("release", "v0.11.0") })
        assertEquals("idle", refused?.getString("state"))
    }

    private fun app() = DitherKeyboardApp.instance

    @Test fun onlyTheChosenKeyboardReachesTasks() {
        val ime = "${app.packageName}/dev.sifi11.ditherkeyboard.ime.DitherKeyboardService"
        device.executeShellCommand("ime enable $ime")
        device.executeShellCommand("ime set $ime")
        waitFor("the launcher to answer") { call("run", "nothing")?.getString("state") == "gone" }
        device.executeShellCommand("ime disable $ime")
        try {
            waitFor("the launcher to refuse") { call("run", "nothing") == null }
            assertNull(call("ask", "hello"))
            assertNotNull(call("state"))
        } finally {
            device.executeShellCommand("ime enable $ime")
            device.executeShellCommand("ime set $ime")
        }
    }

    private fun call(method: String, arg: String? = null, extras: Bundle? = null): Bundle? =
        app.contentResolver.call(Uri.parse("content://$LAUNCHER.link"), method, arg, extras)

    private fun set(change: () -> Unit) = instrumentation.runOnMainSync(change)

    private fun waitFor(what: String, met: () -> Boolean) {
        val end = System.currentTimeMillis() + 40_000
        while (!met()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Waited too long for $what; the look is ${settings.look}")
            Thread.sleep(50)
        }
    }

    private companion object {
        const val LAUNCHER = "dev.sifi11.ditherlauncher.debug"
    }
}
