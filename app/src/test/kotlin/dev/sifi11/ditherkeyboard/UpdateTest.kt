package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.launcher.Update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateTest {
    @Test fun readsEveryStateTheLauncherSends() {
        for (s in listOf("idle", "checking", "current", "available", "downloading", "ready", "installing", "failed")) {
            assertEquals(s, Update.of(s, null, 0f, 0, null)?.state?.name?.lowercase())
        }
        assertEquals(Update(Update.State.Downloading, "0.4.0", 1f), Update.of("downloading", "0.4.0", 3f, 0, null))
    }

    @Test fun refusesUnknownStates() {
        assertNull(Update.of(null, null, 0f, 0, null))
        assertNull(Update.of("paused", null, 0f, 0, null))
    }
}
