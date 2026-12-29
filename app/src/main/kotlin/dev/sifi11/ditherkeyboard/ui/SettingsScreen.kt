package dev.sifi11.ditherkeyboard.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import design.dither.components.CircleIconButton
import design.dither.components.CircleSize
import design.dither.components.DitherChip
import design.dither.components.DitherSwitch
import design.dither.components.ListRow
import design.dither.components.PillButton
import design.dither.components.ScreenHeader
import design.dither.components.SectionHeader
import design.dither.components.SegmentedTabs
import design.dither.dither.ditherScrollEdges
import design.dither.theme.Dither
import design.dither.theme.DitherPalette
import design.dither.theme.Radius
import design.dither.theme.ThemeMode
import design.dither.theme.isBright
import design.dither.theme.label
import dev.sifi11.ditherkeyboard.BuildConfig
import dev.sifi11.ditherkeyboard.DitherKeyboardApp
import dev.sifi11.ditherkeyboard.data.Settings
import dev.sifi11.ditherkeyboard.data.TerminalRow
import dev.sifi11.ditherkeyboard.ime.Dictation
import dev.sifi11.ditherkeyboard.keys.Language
import dev.sifi11.ditherkeyboard.launcher.LauncherLink
import dev.sifi11.ditherkeyboard.launcher.Look
import dev.sifi11.ditherkeyboard.launcher.Update

private val modes = listOf("Auto" to ThemeMode.SYSTEM, "Light" to ThemeMode.LIGHT, "Soft" to ThemeMode.SOFT, "White" to ThemeMode.WHITE, "Dark" to ThemeMode.DARK, "Black" to ThemeMode.BLACK)
private val heights = listOf("Short" to 48f, "Normal" to 54f, "Tall" to 60f)

/** How far along turning the keyboard on is. */
enum class Setup { Off, Enabled, Chosen }

/** The screens of the settings: [Home] lists the rest. */
enum class SettingsPage(val label: String) { Home("Keyboard"), Languages("Languages"), Look("Look"), Keys("Keys"), Typing("Typing"), Words("Your words"), About("About") }

/** What the settings need from the activity around them. */
class SettingsHost(
    val setup: Setup,
    /** The microphone is allowed. */
    val microphone: Boolean,
    val askMicrophone: () -> Unit,
    /** What came of the last file picked, to show. */
    val picked: String?,
    /** Lets the user pick a downloaded language pack. */
    val pickPack: () -> Unit,
)

/** The settings, on [page], or on that of one [language]. [go] opens another. */
@Composable
fun SettingsScreen(app: DitherKeyboardApp, page: SettingsPage, language: Language?, host: SettingsHost, go: (SettingsPage, Language?) -> Unit) {
    val s = app.settings
    BackHandler(page != SettingsPage.Home) { go(if (language != null) SettingsPage.Languages else SettingsPage.Home, null) }
    Column(Modifier.fillMaxSize().background(Dither.colors.bg).imePadding()) {
        if (page == SettingsPage.Home) ScreenHeader(page.label, large = true)
        else ScreenHeader(language?.label ?: page.label, onBack = { go(if (language != null) SettingsPage.Languages else SettingsPage.Home, null) })
        // Each page starts at its top.
        key(page, language) {
            val list = rememberLazyListState()
            LazyColumn(Modifier.fillMaxSize().ditherScrollEdges(list), list, contentPadding = PaddingValues(bottom = 48.dp)) {
                when (page) {
                    SettingsPage.Home -> home(app, host.setup) { go(it, null) }
                    SettingsPage.Languages -> if (language == null) languages(app) { go(page, it) } else language(app, language, host)
                    SettingsPage.Look -> look(s, app.link)
                    SettingsPage.Keys -> keys(s)
                    SettingsPage.Typing -> typing(s, host)
                    SettingsPage.Words -> words(app)
                    SettingsPage.About -> about(app.link)
                }
            }
        }
    }
}

private fun LazyListScope.home(app: DitherKeyboardApp, setup: Setup, open: (SettingsPage) -> Unit) {
    val s = app.settings
    if (setup != Setup.Chosen) item {
        val context = LocalContext.current
        val colors = Dither.colors
        val shape = RoundedCornerShape(Radius.l)
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(shape).background(colors.raised).border(1.dp, colors.hairline, shape).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(if (setup == Setup.Off) "Turn on Dither Keyboard" else "Switch to Dither Keyboard", style = Dither.type.title, color = colors.text)
            Text(
                if (setup == Setup.Off) "Android will warn that a keyboard can see what you type. This one has no internet access, so nothing you type can leave the phone through it."
                else "It's on. Pick it as the keyboard to use.",
                style = Dither.type.small, color = colors.textSecondary,
            )
            if (setup == Setup.Off) PillButton("Open keyboard settings", { context.startActivity(Intent(AndroidSettings.ACTION_INPUT_METHOD_SETTINGS)) })
            else PillButton("Choose keyboard", { context.getSystemService(InputMethodManager::class.java).showInputMethodPicker() })
        }
    }
    item { TryIt() }
    items(SettingsPage.entries - SettingsPage.Home) { page ->
        ListRow(page.label, supporting = summary(app, page), onClick = { open(page) })
    }
}

/** What a category is set to, in a line. */
private fun summary(app: DitherKeyboardApp, page: SettingsPage): String {
    val s = app.settings
    return when (page) {
        SettingsPage.Home -> ""
        SettingsPage.Languages -> s.languages.joinToString { it.label }
        SettingsPage.Look -> listOf(s.look.palette.label, modes.first { it.second == s.look.mode }.first, if (s.look.dither > 0f) "dithered" else "smooth").joinToString()
        SettingsPage.Keys -> "Height, number row, comma, terminal row, vibration"
        SettingsPage.Typing -> listOfNotNull(
            "swipe".takeIf { s.swipe }, "suggestions".takeIf { s.suggestions }, "autocorrect".takeIf { s.autocorrect }, "voice".takeIf { s.dictation },
        ).joinToString().replaceFirstChar { it.uppercase() }.ifEmpty { "Swipe, suggestions, autocorrect and voice are off" }
        SettingsPage.Words -> "Your dictionary, and what it learned from you"
        SettingsPage.About -> "Version ${BuildConfig.VERSION_NAME}, updates"
    }
}

private fun LazyListScope.look(s: Settings, link: LauncherLink) {
    val look = s.look
    fun wear(new: Look) {
        if (s.matchLauncher && (link.linked || s.launcherLook != null)) return link.push(new)
        s.palette = new.palette.name
        s.mode = new.mode.name
        s.dither = new.dither
    }
    if (link.launcher != null) item {
        if (link.linked) Toggle("Match Dither Launcher", "Changing either one changes both", s.matchLauncher) { s.matchLauncher = it }
        else ListRow("Match Dither Launcher", supporting = "Needs a newer Dither Launcher")
    }
    for (bright in listOf(false, true)) item {
        val colors = Dither.colors
        Text(if (bright) "BRIGHT" else "QUIET", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = colors.textTertiary, style = Dither.type.overline)
        Chips { DitherPalette.entries.filter { it.isBright == bright }.forEach { p -> DitherChip(p.label, look.palette == p, { wear(look.copy(palette = p)) }) } }
    }
    item { SegmentedTabs(modes.map { it.first }, modes.indexOfFirst { it.second == look.mode }.coerceAtLeast(0), { wear(look.copy(mode = modes[it].second)) }) }
    item { Toggle("Dithering", "Keys dissolve in Bayer dots", look.dither > 0f) { wear(look.copy(dither = if (it) 1f else 0f)) } }

    item { Toggle("Keep keys round", "Keys don't turn square when you tap them", s.roundKeys) { s.roundKeys = it } }
}

private fun LazyListScope.keys(s: Settings) {
    item { ListRow("Key height") }
    item { SegmentedTabs(heights.map { it.first }, heights.indexOfFirst { it.second == s.rowHeight }.coerceAtLeast(0), { s.rowHeight = heights[it].second }) }
    item { Toggle("Number row", "Always show digits above the letters", s.numberRow) { s.numberRow = it } }
    item { Toggle("Comma next to the period", "Instead of left of the space bar", s.commaByPeriod) { s.commaByPeriod = it } }
    item { Toggle("Letter previews", "Show the letter above your finger", s.previews) { s.previews = it } }
    item { Toggle("Vibrate on keypress", null, s.haptics) { s.haptics = it } }
    item { ListRow("Terminal row", supporting = "Esc, Tab, Ctrl, Alt and arrows") }
    item { SegmentedTabs(listOf("In terminals", "Always", "Never"), s.terminalRowValue.ordinal, { s.terminalRow = TerminalRow.entries[it].name }) }
}

private fun LazyListScope.typing(s: Settings, host: SettingsHost) {
    item { Toggle("Swipe typing", "Slide from letter to letter to type a word", s.swipe) { s.swipe = it } }
    item { Toggle("Suggestions", "Words above the keys", s.suggestions) { s.suggestions = it } }
    if (s.suggestions) item { Toggle("Next words", "Suggest what comes next after each word", s.predictions) { s.predictions = it } }
    item { Toggle("Autocorrect", "Backspace takes a correction back", s.autocorrect) { s.autocorrect = it } }
    item { Toggle("Capital letters", "At the start of a sentence", s.autoCapitals) { s.autoCapitals = it } }
    item { Toggle("Period with two spaces", null, s.autoPeriod) { s.autoPeriod = it } }
    item {
        val context = LocalContext.current
        val recognizer = remember { Dictation.available(context) }
        Toggle(
            "Voice typing",
            when {
                !recognizer -> "This phone has no speech recognition"
                s.dictation && !host.microphone -> "Allow the microphone to use the mic button"
                else -> "A mic replaces the hide button. Uses Android's speech recognition, on the phone where it can"
            },
            s.dictation,
        ) {
            s.dictation = it
            if (it && !host.microphone) host.askMicrophone()
        }
    }
}

private fun LazyListScope.words(app: DitherKeyboardApp) {
    val s = app.settings
    // Added words are the same in every language.
    val words = app.words(Language.English)
    item { Toggle("Learn from your typing", "Kept on this phone, for each language", s.learns) { s.learns = it } }
    val taught = app.everyTaught()
    val learned = taught.sumOf { it.learned.size }
    val kept = taught.sumOf { it.words.keptCount }
    if (learned > 0 || kept > 0 || app.swiping.known || s.recentEmoji.isNotEmpty()) item {
        ListRow("Forget what it learned", supporting = "$learned words, $kept kept from correction, how you swipe, recent emoji", onClick = {
            app.forgetLearned()
            s.recentEmoji = ""
        })
    }
    val added = words.added
    item { SectionHeader("Your dictionary", count = added.size.takeIf { it > 0 }?.toString()) }
    item { AddWord(words::add) }
    items(added, key = { "added $it" }) { word ->
        ListRow(word, trailing = {
            CircleIconButton(Glyphs.Remove, "Remove $word", { words.removeAdded(word) }, tint = Dither.colors.textSecondary, size = CircleSize.S)
        })
    }
}

private fun LazyListScope.about(link: LauncherLink) {
    item { UpdateRow(link) }
    item {
        val context = LocalContext.current
        ListRow("Source code", supporting = "Built with the Dither design system", onClick = {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/sifi11/dither-keyboard"))) }
        })
    }
}

/** The launcher fetches and installs updates. Without it, the browser shows the latest release. */
@Composable
private fun UpdateRow(link: LauncherLink) {
    val context = LocalContext.current
    val u = link.update
    fun open(intent: Intent?) { intent?.let { runCatching { context.startActivity(it) } } }
    ListRow("Dither Keyboard ${BuildConfig.VERSION_NAME}", supporting = when (u?.state) {
        null -> if (link.launcher == null) "Dither Launcher can update this for you" else "Needs a newer Dither Launcher"
        Update.State.Idle -> "Dither Launcher checks, so this needs no internet"
        Update.State.Checking -> "Checking…"
        Update.State.Current -> "You're up to date"
        Update.State.Available -> "${u.version} is available"
        Update.State.Downloading -> "Downloading ${u.version}…"
        Update.State.Ready -> "Ready to install"
        Update.State.Installing -> "Installing…"
        Update.State.Failed -> "Something went wrong"
    })
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (u?.state) {
            null -> PillButton("See the latest release", { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/sifi11/dither-keyboard/releases/latest"))) }, compact = true)
            Update.State.Idle, Update.State.Current -> PillButton("Check for updates", link::checkForUpdate, compact = true)
            Update.State.Checking -> PillButton("Checking…", {}, compact = true, enabled = false)
            Update.State.Available -> PillButton("Download ${u.version}" + if (u.size > 0) " (%.1f MB)".format(u.size / 1048576.0) else "", link::downloadUpdate, compact = true)
            Update.State.Downloading -> PillButton("Downloading ${(u.fraction * 100).toInt()}%", {}, compact = true, enabled = false)
            Update.State.Ready -> PillButton("Install", { open(link.installUpdate()) }, compact = true)
            Update.State.Installing -> PillButton("Installing…", {}, compact = true, enabled = false)
            Update.State.Failed -> PillButton("Try again", link::checkForUpdate, compact = true)
        }
        if (u?.state == Update.State.Failed && u.message.isNotEmpty()) Text(u.message, style = Dither.type.small, color = Dither.colors.textSecondary)
    }
}

@Composable
private fun TryIt() {
    var text by remember { mutableStateOf("") }
    TextBox(
        text, { text = it }, "Try it here", "Try the keyboard", Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
        KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
}

/** Adds a word to the dictionary with [add], which returns it as it was added. Says so if it isn't one that can be typed. */
@Composable
private fun AddWord(add: (String) -> String?) {
    var text by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf("") }
    fun done() {
        val word = add(text)
        wrong = word == null
        if (word == null) return
        last = word
        text = ""
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Above the box, as the keyboard covers what is below it.
        Text(
            when {
                wrong -> "One word at a time, of 2 to 24 letters and apostrophes"
                last.isNotEmpty() && text.isEmpty() -> "Added $last"
                else -> "Suggested, swiped and never corrected, with the capitals you give it"
            },
            Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = Dither.type.small, color = if (wrong) Dither.colors.text else Dither.colors.textSecondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextBox(
                text,
                {
                    text = it
                    wrong = false
                },
                "Add a word", "Word to add", Modifier.weight(1f), KeyboardOptions(imeAction = ImeAction.Done), KeyboardActions(onDone = { done() }),
            )
            PillButton("Add", ::done, enabled = text.isNotBlank())
        }
    }
}

@Composable
private fun TextBox(text: String, onChange: (String) -> Unit, hint: String, description: String, modifier: Modifier, options: KeyboardOptions, actions: KeyboardActions = KeyboardActions.Default) {
    val colors = Dither.colors
    val shape = RoundedCornerShape(Radius.l)
    BasicTextField(
        text, onChange,
        modifier.semantics { contentDescription = description },
        textStyle = Dither.type.body.copy(color = colors.text),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = options,
        keyboardActions = actions,
        singleLine = options.imeAction == ImeAction.Done,
        decorationBox = { inner ->
            Row(Modifier.clip(shape).background(colors.surface).border(1.dp, colors.hairline, shape).padding(horizontal = 18.dp, vertical = 16.dp)) {
                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                    if (text.isEmpty()) Text(hint, style = Dither.type.body, color = colors.textTertiary)
                    inner()
                }
            }
        },
    )
}

@Composable
internal fun Chips(content: @Composable () -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
internal fun Toggle(title: String, supporting: String?, value: Boolean, onChange: (Boolean) -> Unit) {
    ListRow(title, supporting = supporting, onClick = { onChange(!value) }, trailing = { DitherSwitch(value, null, Modifier.padding(end = 12.dp)) })
}
