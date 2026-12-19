package dev.sifi11.ditherkeyboard.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import design.dither.theme.DitherPalette
import design.dither.theme.ThemeMode
import dev.sifi11.ditherkeyboard.keys.Arrangement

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

    var arrangement by string("arrangement", Arrangement.QWERTY.name)
    var numberRow by bool("numberRow", false)
    /** The height of one row of keys, in dp. */
    var rowHeight by float("rowHeight", 54f)
    var terminalRow by string("terminalRow", TerminalRow.Auto.name)
    var haptics by bool("haptics", true)
    /** Show the letter above the finger. */
    var previews by bool("previews", true)

    var suggestions by bool("suggestions", true)
    var autocorrect by bool("autocorrect", true)
    var autoCapitals by bool("autoCapitals", true)
    var autoPeriod by bool("autoPeriod", true)

    /** Words the user put back after a correction, joined by newlines. The only typed text ever stored. */
    var kept by string("kept", "")
    var recentEmoji by string("recentEmoji", "")

    val paletteValue get() = runCatching { DitherPalette.valueOf(palette) }.getOrDefault(DitherPalette.SLATE)
    val modeValue get() = runCatching { ThemeMode.valueOf(mode) }.getOrDefault(ThemeMode.SYSTEM)
    val arrangementValue get() = runCatching { Arrangement.valueOf(arrangement) }.getOrDefault(Arrangement.QWERTY)
    val terminalRowValue get() = runCatching { TerminalRow.valueOf(terminalRow) }.getOrDefault(TerminalRow.Auto)

    fun list(value: String) = value.split('\n').filter { it.isNotEmpty() }

    /** A property backed by a preference, observable by Compose. */
    inner class Pref<T>(read: () -> T, private val write: (T) -> Unit) {
        private var state by mutableStateOf(read())
        operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): T = state
        operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: T) {
            state = value
            write(value)
        }
    }
}
