package dev.sifi11.ditherkeyboard.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.sifi11.ditherkeyboard.keys.Action
import dev.sifi11.ditherkeyboard.keys.Language
import dev.sifi11.ditherkeyboard.keys.Page
import dev.sifi11.ditherkeyboard.typing.Point
import dev.sifi11.ditherkeyboard.typing.Suggestion
import dev.sifi11.ditherkeyboard.typing.Tap

enum class Shift { Off, Once, Lock }

enum class EnterKind { Newline, Go, Search, Send, Next, Done }

/** What the text field asks of the keyboard, read from its [EditorInfo]. */
data class Field(
    /** A terminal, or a view that wants plain key presses. */
    val raw: Boolean = false,
    val password: Boolean = false,
    /** Nothing from this field may be remembered. */
    val private: Boolean = false,
    val suggests: Boolean = false,
    val multiline: Boolean = false,
    /** Made for sentences, so its first letter is a capital even if the app doesn't ask for one. */
    val prose: Boolean = false,
    val enter: EnterKind = EnterKind.Newline,
    val page: Page = Page.Letters,
    val comma: String = ",",
    /** Dither Launcher's terminal and Linux screens have their own Esc/Ctrl/Alt rows. */
    val launcher: Boolean = false,
) {
    /** Passwords, addresses and commands are nearly always in Latin letters. */
    val latin get() = password || raw || comma != ","

    companion object {
        /** The Google app. Its search box can ask for no suggestions, but what goes in it is words. */
        private const val GOOGLE = "com.google.android.googlequicksearchbox"

        fun of(info: EditorInfo) = of(info.inputType, info.imeOptions, info.packageName)

        /** [type] is the field's input type, [options] its IME options, and [app] the package it is in. */
        fun of(type: Int, options: Int, app: String?): Field {
            val kind = type and InputType.TYPE_MASK_CLASS
            val variation = type and InputType.TYPE_MASK_VARIATION
            val text = kind == InputType.TYPE_CLASS_TEXT
            val quiet = type and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0
            val visible = text && variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            val password = text && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || visible) ||
                kind == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            val email = text && (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
            val address = text && variation == InputType.TYPE_TEXT_VARIATION_URI
            val raw = kind == 0
            val wanted = text && !password && !email && !address && !quiet
            val suggests = wanted || app == GOOGLE && text && !password && !email
            val multiline = text && type and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
            val message = variation == InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE || variation == InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE ||
                variation == InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT || options and EditorInfo.IME_MASK_ACTION == EditorInfo.IME_ACTION_SEND
            return Field(
                raw = raw || visible && quiet,
                password = password,
                private = password || raw || options and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0,
                suggests = suggests,
                multiline = multiline,
                prose = wanted && (multiline || message),
                enter = if (options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) EnterKind.Newline else when (options and EditorInfo.IME_MASK_ACTION) {
                    EditorInfo.IME_ACTION_GO -> EnterKind.Go
                    EditorInfo.IME_ACTION_SEARCH -> EnterKind.Search
                    EditorInfo.IME_ACTION_SEND -> EnterKind.Send
                    EditorInfo.IME_ACTION_NEXT -> EnterKind.Next
                    EditorInfo.IME_ACTION_DONE -> EnterKind.Done
                    else -> EnterKind.Newline
                },
                page = when (kind) {
                    InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> Page.Number
                    else -> Page.Letters
                },
                comma = if (email) "@" else if (address && !suggests) "/" else ",",
                launcher = app?.startsWith("dev.sifi11.ditherlauncher") == true,
            )
        }
    }
}

/** Everything the keyboard draws from. */
class KeyboardState {
    /** The language being typed, which in a [Field.latin] field may not be the user's current one. */
    var language by mutableStateOf(Language.English)
    /** Those the globe goes through. */
    var languages by mutableStateOf(listOf(Language.English))
    var field by mutableStateOf(Field())
    var page by mutableStateOf(Page.Letters)
    var shift by mutableStateOf(Shift.Off)
    var ctrl by mutableStateOf(false)
    var alt by mutableStateOf(false)
    var selecting by mutableStateOf(false)
    var suggestions by mutableStateOf<List<Suggestion>>(emptyList())
    /** [suggestions] are for the next word or a finished one the cursor is on, not one being typed. */
    var predicting by mutableStateOf(false)
    /** The user asked for the tools instead of those. */
    var tools by mutableStateOf(false)
    /** Sliding over the letters types a word. */
    var swipes by mutableStateOf(false)
    var offersSwitch by mutableStateOf(false)
}

/** What the keyboard can be asked to do. */
interface KeyboardActions {
    /** [tap] is where the key was touched, when it was. */
    fun press(action: Action, tap: Tap? = null)
    /** Types the word swiped along [path], in keys across and rows down. */
    fun swipe(path: List<Point>)
    /** Types exactly [text], whatever shift says. */
    fun type(text: String)
    fun emoji(text: String)
    fun moveCursor(by: Int)
    fun pick(text: String)
    /** Unlearns a suggested word. */
    fun forget(text: String)
    fun copy()
    fun paste()
    fun selectAll()
    fun ask()
    /** Types the agent's answer, over the selection if there is one. */
    fun insertAnswer()
    /** Shows the task the keyboard started, in the launcher. */
    fun openTask()
    /** Starts or stops dictating with Android's speech recognition. */
    fun dictate()
    fun hide()
    fun switchKeyboard()
    fun switchLanguage(to: Language)
    fun openSettings()
    fun openLanguageSettings()
}
