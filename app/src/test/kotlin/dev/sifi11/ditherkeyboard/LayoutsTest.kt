package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.keys.Action
import dev.sifi11.ditherkeyboard.keys.Arrangement
import dev.sifi11.ditherkeyboard.keys.Emoji
import dev.sifi11.ditherkeyboard.keys.Geometry
import dev.sifi11.ditherkeyboard.keys.Language
import dev.sifi11.ditherkeyboard.keys.Layouts
import dev.sifi11.ditherkeyboard.keys.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutsTest {
    private val pages = Page.entries - Page.Emoji - Page.Languages

    @Test fun everyArrangementHasTheAlphabet() {
        fun letters(a: Arrangement) = a.rows.joinToString("").toList().sorted()
        val english = ('a'..'z').toList()
        for (a in Arrangement.plain) assertEquals(a.name, english, letters(a))
        assertEquals(english + 'ñ', letters(Arrangement.SPANISH))
        assertEquals(english + "äöü".toList(), letters(Arrangement.GERMAN))
        // "ё" and "ъ" are on "е" and "ь".
        assertEquals(('а'..'я').toList() - 'ъ', letters(Arrangement.RUSSIAN))
        val held = Layouts.rows(Page.Letters, Arrangement.RUSSIAN).flatten().associate { it.label to it.alternates }
        assertEquals("ё", held.getValue("е").last())
        assertEquals(listOf("ъ"), held.getValue("ь"))
    }

    @Test fun lettersFillTheWidth() {
        for (language in Language.entries) for (a in language.layouts) for (numbers in listOf(false, true)) for (several in listOf(false, true)) {
            val rows = Layouts.rows(Page.Letters, a, numbers, accents = language.accents, languages = several)
            val widths = rows.map { row -> row.sumOf { it.weight.toDouble() } }
            assertEquals("$a $widths", a.columns.toDouble(), widths.max(), 0.01)
            assertEquals("$a $widths", a.columns.toDouble(), widths.last(), 0.01)
            if (numbers) assertEquals("$a $widths", a.columns.toDouble(), widths.first(), 0.01)
        }
    }

    @Test fun aLanguagesOwnAccentsComeFirst() {
        fun held(language: Language, key: String) = Layouts.rows(Page.Letters, numberRow = true, accents = language.accents).flatten().first { it.label == key }.alternates.first()
        assertEquals("á", held(Language.Spanish, "a"))
        assertEquals("ä", held(Language.German, "a"))
        assertEquals("ã", held(Language.Portuguese, "a"))
        assertEquals("è", held(Language.Italian, "e"))
        assertEquals("ç", held(Language.French, "c"))
    }

    @Test fun theGlobeTakesTheEmojiKeysPlace() {
        fun bottom(several: Boolean) = Layouts.rows(Page.Letters, languages = several).last()
        val one = bottom(false)
        val several = bottom(true)
        assertEquals(one.indexOfFirst { it.action == Action.Show(Page.Emoji) }, several.indexOfFirst { it.action == Action.NextLanguage })
        assertEquals(Action.Show(Page.Emoji), several.first { it.label == "," }.held)
        assertTrue(one.all { it.held == null })
    }

    @Test fun lettersRightAboveTheSpaceBar() {
        assertEquals("cvbnm", Geometry.aboveSpace(Arrangement.QWERTY))
        assertEquals("cvbnm", Geometry.aboveSpace(Arrangement.QWERTZ))
        assertTrue("м" in Geometry.aboveSpace(Arrangement.RUSSIAN) && "я" !in Geometry.aboveSpace(Arrangement.RUSSIAN))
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
