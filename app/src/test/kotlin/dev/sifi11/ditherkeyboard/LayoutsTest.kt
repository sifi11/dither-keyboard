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
        for (a in Arrangement.entries) for (page in pages) for (numbers in listOf(false, true)) for (byPeriod in listOf(false, true)) {
            val placed = Geometry.place(Layouts.rows(page, a, numbers, commaByPeriod = byPeriod), 1080f, 150f)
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

    @Test fun symbolPagesMatchFutoKeyboard() {
        fun labels(page: Page, numbers: Boolean) = Layouts.rows(page, numberRow = numbers).map { row -> row.joinToString(" ") { it.label } }
        assertEquals(
            listOf(
                "1 2 3 4 5 6 7 8 9 0",
                "@ # $ _ % & - + ( )",
                "=\\< * \" ' : ; ! ? Delete",
                "ABC , Emoji Space / . Enter",
            ),
            labels(Page.Symbols, false),
        )
        assertEquals("% \\ | = [ ] < > { }", labels(Page.Symbols, true)[1])
        assertEquals(
            listOf(
                "~ ` | • √ π ÷ × ¶ ∆",
                "£ ¢ € ¥ ^ ° = { }",
                "?123 \\ © ® ™ ℅ [ ] Delete",
                "ABC , < Space > . Enter",
            ),
            labels(Page.MoreSymbols, false),
        )
        assertEquals("1 2 3 4 5 6 7 8 9 0", labels(Page.MoreSymbols, true)[0])
    }

    @Test fun commaMovesNextToThePeriod() {
        fun bottom(page: Page, comma: String = ",") = Layouts.rows(page, comma = comma, commaByPeriod = true).last().joinToString(" ") { it.label }
        assertEquals("?123 Emoji Space , . Enter", bottom(Page.Letters))
        // Whatever takes the comma's place in a field moves with it.
        assertEquals("?123 Emoji Space @ . Enter", bottom(Page.Letters, "@"))
        assertEquals("ABC Emoji Space / , . Enter", bottom(Page.Symbols))
        assertEquals("ABC < Space > , . Enter", bottom(Page.MoreSymbols))
        // Off, the letters are as they always were.
        assertEquals("?123 , Emoji Space . Enter", Layouts.rows(Page.Letters).last().joinToString(" ") { it.label })
    }

    @Test fun pagesHaveTheRowsTheKeyboardIsSizedFor() {
        for (page in listOf(Page.Letters, Page.Symbols, Page.MoreSymbols)) for (numbers in listOf(false, true)) {
            assertEquals("$page $numbers", if (numbers) 5 else 4, Layouts.rows(page, numberRow = numbers).size)
        }
    }

    @Test fun touchesBesideAShortRowGoToItsEndKeys() {
        val placed = Geometry.place(Layouts.rows(Page.Letters), 1000f, 100f)
        assertEquals("a", placed[Geometry.at(placed, 2f, 150f)].key.label)
        assertEquals("l", placed[Geometry.at(placed, 998f, 150f)].key.label)
        assertEquals("q", placed[Geometry.at(placed, 0f, -20f)].key.label)
    }

    @Test fun centresFollowTheRows() {
        val at = Geometry.centres(Arrangement.QWERTY)
        assertEquals(26, at.size)
        assertEquals(1f, at.getValue('w').first - at.getValue('q').first)
        // The second row sits half a key in.
        assertEquals(0.5f to 1f, at.getValue('a'))
    }

    @Test fun emojiAreUniqueWithinACategory() {
        for (c in Emoji.categories) assertEquals(c.name, c.emoji.size, c.emoji.toSet().size)
    }
}
