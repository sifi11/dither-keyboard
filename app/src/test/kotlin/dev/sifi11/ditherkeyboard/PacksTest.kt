package dev.sifi11.ditherkeyboard

import dev.sifi11.ditherkeyboard.data.Packs
import dev.sifi11.ditherkeyboard.keys.Language
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PacksTest {
    @get:Rule val folder = TemporaryFolder()

    private fun offer(data: ByteArray) = Packs.Offer(data.size.toLong(), MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) })
    private val russian = ByteArray(200_000) { (it * 7).toByte() }
    private val newer = russian + 1

    @Test fun takesOnlyWhatTheCatalogLists() {
        val packs = Packs(folder.root, mapOf(Language.Russian to offer(russian)))
        assertNull(packs.install(newer.inputStream()))
        assertNull(packs.install(ByteArray(10).inputStream()))
        assertNull(packs.file(Language.Russian))
        assertEquals("a refused file was left behind", 0, folder.root.list()!!.size)
        assertEquals(Language.Russian, packs.install(russian.inputStream()))
        assertTrue(packs.file(Language.Russian)!!.readBytes().contentEquals(russian))
        assertFalse(packs.outdated(Language.Russian))
        // Still there the next time the app starts.
        assertEquals(packs.file(Language.Russian), Packs(folder.root, packs.catalog).file(Language.Russian))
        packs.remove(Language.Russian)
        assertNull(packs.file(Language.Russian))
    }

    @Test fun anOldPackWorksUntilTheNewOneIsThere() {
        Packs(folder.root, mapOf(Language.Russian to offer(russian))).install(russian.inputStream())
        val packs = Packs(folder.root, mapOf(Language.Russian to offer(newer)))
        assertTrue(packs.outdated(Language.Russian))
        packs.install(newer.inputStream())
        assertFalse(packs.outdated(Language.Russian))
        assertEquals(1, folder.root.list()!!.size)
    }

    @Test fun offersEveryLanguageButEnglish() {
        val catalog = Packs.catalog(File("src/main/assets/packs.tsv").readLines())
        assertEquals(Language.entries.toSet() - Language.English, catalog.keys)
        for ((language, offer) in catalog) assertTrue("$language", offer.size > 0 && offer.sha256.matches(Regex("[0-9a-f]{64}")))
    }
}
