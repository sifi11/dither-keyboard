package dev.sifi11.ditherkeyboard.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import design.dither.theme.DitherPalette
import design.dither.theme.ThemeMode
import dev.sifi11.ditherkeyboard.keys.Arrangement
import dev.sifi11.ditherkeyboard.keys.Language
import dev.sifi11.ditherkeyboard.launcher.Look
import dev.sifi11.ditherkeyboard.typing.WordStore

/** When the Esc/Tab/Ctrl/Alt row shows. */
enum class TerminalRow { Auto, Always, Never }

/**
 * The keyboard's settings, as Compose state written straight through to SharedPreferences. The theme
 * keys, values and defaults are Dither Launcher's.
 */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun string(key: String, default: String) = Pref({ prefs.getString(key, default) ?: default }) { prefs.edit().putString(key, it).apply() }
    private fun bool(key: String, default: Boolean) = Pref({ prefs.getBoolean(key, default) }) { prefs.edit().putBoolean(key, it).apply() }
    private fun float(key: String, default: Float) = Pref({ prefs.getFloat(key, default) }) { prefs.edit().putFloat(key, it).apply() }

    var palette by string("palette", DitherPalette.SLATE.name)
    var mode by string("mode", ThemeMode.SYSTEM.name)
    var dither by float("dither", 1f)
    /** Wear the launcher's theme instead of the one above, which is kept for when this is turned off. */
    var matchLauncher by bool("matchLauncher", true)
    /** The launcher's theme when last heard from, so the keyboard opens in it without waiting. */
    private var launcherTheme by string("launcherTheme", "")

    /** The codes of the languages that are on, in the order the globe goes through them. */
    private var languageCodes by string("languages", Language.English.code)
    private var languageCode by string("language", Language.English.code)
    private var latinCode by string("latinLanguage", Language.English.code)
    /** By language. English's has the name it had when there was no other. */
    private val arrangements = Language.entries.associateWith { string(named("arrangement", it), it.layouts.first().name) }

    var numberRow by bool("numberRow", false)
    /** The height of one row of keys, in dp. */
    var rowHeight by float("rowHeight", 54f)
    /** Put the comma beside the full stop instead of left of the space bar. */
    var commaByPeriod by bool("commaByPeriod", false)
    /** Keep a key's corners as they are under the finger instead of squaring them off. */
    var roundKeys by bool("roundKeys", false)
    var terminalRow by string("terminalRow", TerminalRow.Auto.name)
    var haptics by bool("haptics", true)
    /** Show the letter above the finger. */
    var previews by bool("previews", true)

    /**
     * A mic for Android's voice typing takes the place of the hide button. Stored under the name
     * it had when the mic handed off to Superwhisper, so it stays on for those who turned it on.
     */
    var dictation by bool("superwhisper", false)

    /** Slide from letter to letter to type a word. */
    var swipe by bool("swipe", true)
    var suggestions by bool("suggestions", true)
    var autocorrect by bool("autocorrect", true)
    var autoCapitals by bool("autoCapitals", true)
    var autoPeriod by bool("autoPeriod", true)

    /** Show the likely next words after a finished one. */
    var predictions by bool("predictions", true)
    /** Remember words and which follow which, in [Learned]. */
    var learns by bool("learns", true)

    /** Words the user added to the dictionary, for [dev.sifi11.ditherkeyboard.typing.UserWords] to read and change. */
    var added by string("added", "")
    /** Words the user put back after a correction in each language, likewise. This, [added] and [Learned] are the only typed text ever stored. */
    private val kept = Language.entries.associateWith { string(named("kept", it), "") }
    var recentEmoji by string("recentEmoji", "")

    var launcherLook: Look?
        get() = Look.read(launcherTheme)
        set(value) {
            val saved = value?.save().orEmpty()
            if (saved != launcherTheme) launcherTheme = saved
        }
    private val ownLook get() = Look(
        runCatching { DitherPalette.valueOf(palette) }.getOrDefault(DitherPalette.SLATE),
        runCatching { ThemeMode.valueOf(mode) }.getOrDefault(ThemeMode.SYSTEM),
        dither,
    )
    /** The theme to draw with. */
    val look get() = launcherLook?.takeIf { matchLauncher } ?: ownLook

    /** The languages that are on, of which there is always one. */
    val languages: List<Language> get() = list(languageCodes).mapNotNull(Language::of).ifEmpty { listOf(Language.English) }
    /** The current language. */
    val language: Language get() = Language.of(languageCode)?.takeIf { it in languages } ?: languages.first()
    /** The one for fields that need Latin letters: the last such language used. English if none is on. */
    val latinLanguage: Language get() = Language.of(latinCode)?.takeIf { it in languages } ?: languages.firstOrNull { it.latin } ?: Language.English

    /** Makes [language] the current one. */
    fun use(language: Language) {
        languageCode = language.code
        if (language.latin) latinCode = language.code
    }

    /** Turns [language] on or off. The last one stays on. */
    fun turn(language: Language, on: Boolean) {
        val others = languages - language
        if (on || others.isNotEmpty()) languageCodes = (if (on) languages.filter { it != language } + language else others).joinToString("\n") { it.code }
    }

    /** Puts [language] before the one it comes after now. */
    fun moveUp(language: Language) {
        val order = languages.toMutableList()
        val at = order.indexOf(language)
        if (at < 1) return
        order[at] = order.set(at - 1, language)
        languageCodes = order.joinToString("\n") { it.code }
    }

    fun arrangement(language: Language): Arrangement = language.layouts.firstOrNull { it.name == arrangements.getValue(language).value } ?: language.layouts.first()
    fun arrange(language: Language, arrangement: Arrangement) { arrangements.getValue(language).value = arrangement.name }

    /** Where the words the user teaches the keyboard in [language] are saved. Added words are for every language. */
    fun store(language: Language) = object : WordStore {
        override var added by this@Settings::added
        override var kept by this@Settings.kept.getValue(language)
    }

    private fun named(name: String, language: Language) = if (language == Language.English) name else "${name}_${language.code}"
    val terminalRowValue get() = runCatching { TerminalRow.valueOf(terminalRow) }.getOrDefault(TerminalRow.Auto)

    fun list(value: String) = value.split('\n').filter { it.isNotEmpty() }

    /** A property backed by a preference, observable by Compose. */
    inner class Pref<T>(read: () -> T, private val write: (T) -> Unit) {
        private var state by mutableStateOf(read())
        var value: T
            get() = state
            set(new) {
                state = new
                write(new)
            }
        operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): T = value
        operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: T) { this.value = value }
    }
}
