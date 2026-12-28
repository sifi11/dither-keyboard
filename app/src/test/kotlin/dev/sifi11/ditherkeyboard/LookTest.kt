package dev.sifi11.ditherkeyboard

import design.dither.theme.DitherPalette
import design.dither.theme.ThemeMode
import dev.sifi11.ditherkeyboard.launcher.Look
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LookTest {
    @Test fun savesAndReadsBack() {
        for (p in DitherPalette.entries) for (m in ThemeMode.entries) {
            val look = Look(p, m, 0.35f)
            assertEquals(look, Look.read(look.save()))
        }
    }

    @Test fun knowsTheLaunchersPalettes() {
        val names = listOf("SLATE", "GRAPHITE", "MOSS", "DUNE", "PLUM", "HARBOR", "ROSE", "COBALT", "CITRUS", "BLOSSOM", "BUBBLEGUM", "PEACH", "LILAC", "MINT", "BUTTER")
        for (name in names) assertEquals(name, Look.of(name, "DARK", 1f)?.palette?.name)
    }

    @Test fun refusesWhatItDoesntKnow() {
        assertNull(Look.read(""))
        assertNull(Look.of("NEON", "DARK", 1f))
        assertNull(Look.of("SLATE", "SEPIA", 1f))
        assertNull(Look.of("SLATE", null, 1f))
        assertNull(Look.of("SLATE", "DARK", Float.NaN))
    }

    @Test fun keepsDitherInRange() = assertEquals(Look(DitherPalette.SLATE, ThemeMode.DARK, 1f), Look.of("SLATE", "DARK", 7f))
}
