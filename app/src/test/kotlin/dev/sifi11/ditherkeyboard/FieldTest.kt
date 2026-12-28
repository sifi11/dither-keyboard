package dev.sifi11.ditherkeyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import dev.sifi11.ditherkeyboard.ime.Dictation
import dev.sifi11.ditherkeyboard.ime.EnterKind
import dev.sifi11.ditherkeyboard.ime.Field
import dev.sifi11.ditherkeyboard.keys.Language
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the keyboard makes of a text field. */
class FieldTest {
    private val text = InputType.TYPE_CLASS_TEXT
    private val quiet = text or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    private val address = text or InputType.TYPE_TEXT_VARIATION_URI

    private fun field(type: Int, app: String = "com.example") = Field.of(type, EditorInfo.IME_ACTION_SEARCH, app)

    @Test fun appsCanTurnSuggestionsOff() {
        assertTrue(field(text).suggests)
        for (type in listOf(quiet, address, address or quiet)) assertFalse(field(type).suggests)
    }

    @Test fun theGoogleAppGetsThemAnyway() {
        for (type in listOf(text, quiet, address, address or quiet, quiet or InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE)) {
            val field = field(type, GOOGLE)
            assertTrue(field.suggests)
            assertEquals(",", field.comma)
            assertEquals(EnterKind.Search, field.enter)
        }
        // A search doesn't start with a capital because of it.
        assertFalse(field(quiet or InputType.TYPE_TEXT_FLAG_MULTI_LINE, GOOGLE).prose)
    }

    @Test fun butNotForPasswordsOrEmailAddresses() {
        for (variation in listOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
        )) assertFalse(field(text or variation, GOOGLE).suggests)
        assertFalse(field(InputType.TYPE_CLASS_NUMBER, GOOGLE).suggests)
        assertFalse(field(0, GOOGLE).suggests)
    }

    @Test fun passwordsAndAddressesNeedLatinLetters() {
        assertFalse(field(text).latin)
        assertFalse(field(quiet).latin)
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_URI)) {
            assertTrue(field(text or variation).latin)
        }
        assertTrue(field(0).latin)
        // The Google app's search box is an address too, but people search in their own language.
        assertFalse(field(address, GOOGLE).latin)
    }

    @Test fun voiceTypingListensInTheKeyboardsLanguage() {
        assertEquals("ru-RU", Dictation.tag(Language.Russian, Locale.UK))
        assertEquals("en-GB", Dictation.tag(Language.English, Locale.UK))
        assertEquals("pt-PT", Dictation.tag(Language.Portuguese, Locale.forLanguageTag("pt-PT")))
    }

    private companion object {
        const val GOOGLE = "com.google.android.googlequicksearchbox"
    }
}
