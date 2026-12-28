package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.data.LanguageData
import dev.sifi11.ditherkeyboard.data.Packs
import dev.sifi11.ditherkeyboard.keys.Geometry
import dev.sifi11.ditherkeyboard.keys.Language
import dev.sifi11.ditherkeyboard.keys.Layouts
import dev.sifi11.ditherkeyboard.keys.Page
import dev.sifi11.ditherkeyboard.typing.Context
import dev.sifi11.ditherkeyboard.typing.Point
import dev.sifi11.ditherkeyboard.typing.Slips
import dev.sifi11.ditherkeyboard.typing.Suggester
import dev.sifi11.ditherkeyboard.typing.Swiper
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Typing with the real packs. Skipped unless tools/build-packs.py has made them, as they aren't in the repository. */
class PackQualityTest {
    private fun data(language: Language): LanguageData {
        val file = File("../packs/${language.code}.ditherpack")
        assumeTrue("No pack for $language", file.exists())
        return Packs.read(file).also { assertNotNull(it) }!!
    }

    private fun suggester(language: Language): Suggester {
        val data = data(language)
        val arrangement = language.layouts.first()
        val centres = Geometry.centres(arrangement)
        return Suggester(data.dictionary, Slips(centres), data.model, swiper = Swiper(centres), aboveSpace = Geometry.aboveSpace(arrangement), elisions = language.elisions)
    }

    private fun path(word: String, language: Language): List<Point> {
        val keys = Geometry.place(Layouts.rows(Page.Letters, language.layouts.first()), 1080f, 150f)
        val stops = word.map { c -> keys.first { it.key.label == c.toString() }.let { it.centerX to (it.top + it.bottom) / 2 } }
        return (listOf(stops.first()) + stops.zipWithNext().flatMap { (a, b) -> (1..8).map { (a.first + (b.first - a.first) * it / 8) to (a.second + (b.second - a.second) * it / 8) } })
            .map { Geometry.point(keys, it.first, it.second)!! }
    }

    /** [fixes] are corrected, [fine] left alone, and [swipes], as they are swiped, read. */
    private fun check(language: Language, fixes: Map<String, String>, fine: List<String>, swipes: Map<String, String>, next: Pair<String, String>) {
        val s = suggester(language)
        assertEquals(fixes, fixes.mapValues { s.correction(it.key) })
        assertEquals(fine.associateWith { null }, fine.associateWith { s.correction(it) })
        assertEquals(swipes, swipes.mapValues { s.swipe(path(it.key, language)).firstOrNull() })
        val after = next.first.split(' ')
        val likely = s.predict(if (after.size > 1) Context(after[0], after[1]) else Context(Context.START, after[0]))
        assertEquals("$likely", true, next.second in likely)
    }

    @Test fun russian() = check(
        Language.Russian,
        mapOf("првиет" to "привет", "еще" to "ещё", "спасбо" to "спасибо", "сегдня" to "сегодня", "обьект" to "объект", "москва" to "Москва", "пожалуйсто" to "пожалуйста", "хочк" to "хочу"),
        listOf("привет", "мой", "мои", "все", "всё", "и", "я", "в", "Привет", "который"),
        mapOf("привет" to "привет", "спасибо" to "спасибо", "мой" to "мой", "еще" to "ещё", "хорошо" to "хорошо"),
        "я не" to "знаю",
    )

    @Test fun spanish() = check(
        Language.Spanish,
        mapOf("tambien" to "también", "manana" to "mañana", "grcias" to "gracias", "porqur" to "porque", "nñio" to "niño"),
        listOf("hola", "año", "el", "él", "y", "mañana", "gracias"),
        mapOf("mañana" to "mañana", "gracias" to "gracias", "hola" to "hola", "niño" to "niño"),
        "muchas" to "gracias",
    )

    @Test fun french() = check(
        Language.French,
        mapOf("etre" to "être", "bonjuor" to "bonjour", "coeur" to "cœur", "francais" to "français", "l'arbrr" to "l'arbre", "aujourdhui" to "aujourd'hui", "deja" to "déjà"),
        listOf("bonjour", "c'est", "l'arbre", "j'aime", "à", "a", "où", "ou", "L'arbre"),
        mapOf("bonjour" to "bonjour", "merci" to "merci", "voiture" to "voiture"),
        "je ne" to "sais",
    )

    @Test fun german() = check(
        Language.German,
        mapOf("strasse" to "Straße", "nciht" to "nicht", "haus" to "Haus", "madchen" to "Mädchen", "natürlcih" to "natürlich", "ünd" to "und"),
        listOf("nicht", "schön", "schon", "für", "Haus", "Straße", "können"),
        mapOf("schön" to "schön", "schon" to "schon", "nicht" to "nicht", "für" to "für"),
        "ich weiß" to "nicht",
    )

    @Test fun portuguese() = check(
        Language.Portuguese,
        mapOf("nao" to "não", "voce" to "você", "obrigdo" to "obrigado", "tambem" to "também", "coracao" to "coração"),
        listOf("não", "obrigado", "é", "e", "a", "você", "que"),
        mapOf("nao" to "não", "obrigado" to "obrigado", "voce" to "você"),
        "eu não" to "sei",
    )

    @Test fun italian() = check(
        Language.Italian,
        mapOf("perche" to "perché", "grzaie" to "grazie", "citta" to "città", "cioe" to "cioè", "piu" to "più"),
        listOf("ciao", "è", "e", "l'amico", "un'amica", "dell'anno", "grazie", "i"),
        mapOf("ciao" to "ciao", "grazie" to "grazie", "perche" to "perché"),
        "non lo" to "so",
    )
}
