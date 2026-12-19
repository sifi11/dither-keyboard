package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.keys.Action
import dev.sifi11.ditherkeyboard.keys.Arrangement
import dev.sifi11.ditherkeyboard.keys.Emoji
import dev.sifi11.ditherkeyboard.keys.Geometry
import dev.sifi11.ditherkeyboard.keys.Layouts
import dev.sifi11.ditherkeyboard.keys.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutsTest {
    private val pages = Page.entries - Page.Emoji

    @Test fun everyArrangementHasTheAlphabet() {
        for (a in Arrangement.entries) assertEquals(a.name, ('a'..'z').toList(), a.rows.joinToString("").toList().sorted())
    }

    @Test fun keysStayInsideAndDoNotOverlap() {
        for (a in Arrangement.entries) for (page in pages) for (numbers in listOf(false, true)) {
            val placed = Geometry.place(Layouts.rows(page, a, numbers), 1080f, 150f)
            for (k in placed) assertTrue("$a $page $k", k.left > -0.5f && k.right < 1080.5f && k.right > k.left)
            for ((_, row) in placed.groupBy { it.top }) row.zipWithNext { l, r -> assertEquals(l.right, r.left, 0.5f) }
        }
    }

    @Test fun everyPageCanDeleteAndEnter() {
        for (page in pages) {
            val actions = Layouts.rows(page).flatten().map { it.action }
            assertTrue(page.name, Action.Delete in actions && Action.Enter in actions)
        }
    }

    @Test fun touchesBesideAShortRowGoToItsEndKeys() {
        val placed = Geometry.place(Layouts.rows(Page.Letters), 1000f, 100f)
        assertEquals("a", placed[Geometry.at(placed, 2f, 150f)].key.label)
        assertEquals("l", placed[Geometry.at(placed, 998f, 150f)].key.label)
        assertEquals("q", placed[Geometry.at(placed, 0f, -20f)].key.label)
    }

    @Test fun neighboursAreMutualAndClose() {
        val near = Geometry.neighbours(Arrangement.QWERTY)
        assertTrue('q' to 'w' in near && 'g' to 'h' in near && 's' to 'w' in near)
        assertTrue('q' to 'p' !in near && 'a' to 'l' !in near)
        assertTrue(near.all { (a, b) -> b to a in near })
    }

    @Test fun emojiAreUniqueWithinACategory() {
        for (c in Emoji.categories) assertEquals(c.name, c.emoji.size, c.emoji.toSet().size)
    }
}
