package dev.sifi11.ditherkeyboard.keys

/** What a key does. */
sealed interface Action {
    data class Text(val text: String) : Action
    /** A hardware key by its [android.view.KeyEvent] code, for terminals. */
    data class Raw(val code: Int) : Action
    data class Show(val page: Page) : Action
    data object Shift : Action
    data object Delete : Action
    data object Enter : Action
    data object Space : Action
    data object Ctrl : Action
    data object Alt : Action
}

enum class Page { Letters, Symbols, MoreSymbols, Number, Emoji }

/** [weight] is the key's width in letter keys. [alternates] appear when it is held. */
data class Key(
    val action: Action,
    val label: String,
    val weight: Float = 1f,
    val alternates: List<String> = emptyList(),
    /** Drawn small in the corner: what holding the key gives first. */
    val hint: String? = null,
)

/** The letter arrangements. [rows] are upper-middle-lower. */
enum class Arrangement(val label: String, val rows: List<String>) {
    QWERTY("QWERTY", listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")),
    QWERTZ("QWERTZ", listOf("qwertzuiop", "asdfghjkl", "yxcvbnm")),
    AZERTY("AZERTY", listOf("azertyuiop", "qsdfghjklm", "wxcvbn")),
}

object Layouts {
    /** KeyEvent codes, repeated here so layouts stay plain Kotlin. */
    const val ESCAPE = 111
    const val TAB = 61
    const val LEFT = 21
    const val RIGHT = 22
    const val UP = 19
    const val DOWN = 20

    private val accents = mapOf(
        'a' to "àáâäæãåā", 'c' to "çćč", 'e' to "éèêëēę", 'i' to "íìîïī", 'l' to "ł", 'n' to "ñń",
        'o' to "óòôöõøœō", 's' to "ßśš", 'u' to "úùûüū", 'y' to "ýÿ", 'z' to "žźż",
    )
    /** Mostly FUTO Keyboard's: its symbol pages spell out "#", "-", "+", "•", "π", "¶", "^" and "°". */
    private val symbolAlternates = mapOf(
        "$" to "€£¥₹¢", "#" to "№", "-" to "_–—⁻₋·", "+" to "⁺₊±", "•" to "♪♥♠♦♣", "π" to "ΠμΩ", "¶" to "§", "^" to "↑↓←→", "°" to "′″",
        "\"" to "“”„«»", "'" to "‘’‚‹›", "?" to "¿", "!" to "¡", "(" to "[{<", ")" to "]}>",
        "/" to "\\", "*" to "•★†", "=" to "≠≈∞", "%" to "‰", "0" to "°", "1" to "¹½⅓¼", "2" to "²⅔", "3" to "³¾", "." to "…",
    )

    private fun text(s: String, weight: Float = 1f) =
        Key(Action.Text(s), s, weight, symbolAlternates[s]?.map { it.toString() }.orEmpty())

    private fun letters(row: String, digits: Boolean) = row.mapIndexed { i, c ->
        val digit = if (digits && i < 10) "1234567890"[i].toString() else null
        Key(Action.Text(c.toString()), c.toString(), alternates = listOfNotNull(digit) + accents[c].orEmpty().map { it.toString() }, hint = digit)
    }

    private val delete = Key(Action.Delete, "Delete", 1.5f)
    private val enter = Key(Action.Enter, "Enter", 1.5f)
    private val toLetters = Key(Action.Show(Page.Letters), "ABC", 1.5f)

    /** The row of keys a terminal needs and a phone keyboard lacks. */
    val terminal = listOf(
        Key(Action.Raw(ESCAPE), "Esc"), Key(Action.Raw(TAB), "Tab"), Key(Action.Ctrl, "Ctrl"), Key(Action.Alt, "Alt"),
        Key(Action.Raw(LEFT), "Left"), Key(Action.Raw(DOWN), "Down"), Key(Action.Raw(UP), "Up"), Key(Action.Raw(RIGHT), "Right"),
    )
    private val numbers = "1234567890".map { text(it.toString()) }

    private fun texts(keys: String) = keys.split(" ").map { text(it) }

    /**
     * [comma] is the key left of the space bar: "@" in email fields, "/" in addresses. With [commaByPeriod]
     * it sits just before the full stop instead, on every page, so it stays put when switching.
     */
    fun rows(
        page: Page, arrangement: Arrangement = Arrangement.QWERTY, numberRow: Boolean = false, comma: String = ",", commaByPeriod: Boolean = false,
    ): List<List<Key>> = when (page) {
        Page.Letters -> {
            val (top, middle, bottom) = arrangement.rows
            listOfNotNull(
                numbers.takeIf { numberRow },
                letters(top, digits = !numberRow),
                letters(middle, digits = false),
                listOf(Key(Action.Shift, "Shift", 1.5f)) + letters(bottom, digits = false) + delete,
                bottomRow(
                    Key(Action.Show(Page.Symbols), "?123", 1.5f), Key(Action.Text(comma), comma), commaByPeriod, Key(Action.Show(Page.Emoji), "Emoji"),
                    Key(Action.Space, "Space", 4f), period = Key(Action.Text("."), ".", alternates = listOf("…", "/", "-", "_", "@", "#")),
                ),
            )
        }
        // The two symbol pages follow FUTO Keyboard's (futo-keyboard-layouts, Special/symbols.yaml and
        // symbols_shift.yaml). With the number row on, the digits stay on top and brackets fill the row below.
        Page.Symbols -> listOfNotNull(
            numbers,
            texts("% \\ | = [ ] < > { }").takeIf { numberRow },
            texts("@ # $ _ % & - + ( )"),
            listOf(Key(Action.Show(Page.MoreSymbols), "=\\<", 1.5f)) + texts("* \" ' : ; ! ?") + delete,
            bottomRow(toLetters, text(","), commaByPeriod, Key(Action.Show(Page.Emoji), "Emoji"), Key(Action.Space, "Space", 3f), text("/"), period = text(".")),
        )
        Page.MoreSymbols -> listOfNotNull(
            numbers.takeIf { numberRow },
            texts("~ ` | • √ π ÷ × ¶ ∆"),
            texts("£ ¢ € ¥ ^ ° = { }"),
            listOf(Key(Action.Show(Page.Symbols), "?123", 1.5f)) + texts("\\ © ® ™ ℅ [ ]") + delete,
            bottomRow(toLetters, text(","), commaByPeriod, text("<"), Key(Action.Space, "Space", 3f), text(">"), period = text(".")),
        )
        Page.Number -> listOf(
            listOf("1", "2", "3", "-").map { text(it) },
            listOf("4", "5", "6", "+").map { text(it) },
            listOf("7", "8", "9").map { text(it) } + delete.copy(weight = 1f),
            listOf(text("*", 0.5f), text("#", 0.5f), text("0"), text(".", 0.5f), text(",", 0.5f), enter.copy(weight = 1f)),
        )
        Page.Emoji -> emptyList()
    }

    /** [page], then [middle] with [comma] on one side of it or the other, then [period] and Enter. */
    private fun bottomRow(page: Key, comma: Key, commaByPeriod: Boolean, vararg middle: Key, period: Key) =
        listOf(page) + (if (commaByPeriod) middle.toList() + comma else listOf(comma) + middle) + period + enter
}
