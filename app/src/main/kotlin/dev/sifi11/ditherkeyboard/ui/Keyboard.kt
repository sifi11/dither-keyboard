package dev.sifi11.ditherkeyboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import design.dither.components.CircleButtonFrame
import design.dither.components.CircleIconButton
import design.dither.components.CircleSize
import design.dither.components.CircleStyle
import design.dither.components.Hairline
import design.dither.components.PillButton
import design.dither.components.PillStyle
import design.dither.components.tappable
import design.dither.dither.ditherScrollEdges
import design.dither.dither.ditherTexture
import design.dither.theme.Dither
import design.dither.theme.DitherTheme
import design.dither.theme.Radius
import dev.sifi11.ditherkeyboard.data.Settings
import dev.sifi11.ditherkeyboard.data.TerminalRow
import dev.sifi11.ditherkeyboard.ime.Dictation
import dev.sifi11.ditherkeyboard.ime.KeyboardActions
import dev.sifi11.ditherkeyboard.ime.KeyboardState
import dev.sifi11.ditherkeyboard.keys.Action
import dev.sifi11.ditherkeyboard.keys.Emoji
import dev.sifi11.ditherkeyboard.keys.Layouts
import dev.sifi11.ditherkeyboard.keys.Page
import dev.sifi11.ditherkeyboard.launcher.Asked
import dev.sifi11.ditherkeyboard.launcher.LauncherLink
import kotlinx.coroutines.delay

private val stripHeight = 46.dp

/** Keeps the bottom row clear of the hide and switch buttons Android draws below it, by as much as Gboard does, so reaching for ?123 or Enter doesn't hit them. */
private val bottomGap = 32.dp

/** The whole keyboard: the strip, the terminal row when it's wanted, and the keys or the emoji. [onDark] hears whether the theme is dark. */
@Composable
fun Keyboard(state: KeyboardState, settings: Settings, link: LauncherLink, dictation: Dictation, actions: KeyboardActions, onDark: (Boolean) -> Unit) {
    DitherTheme(settings.look.palette, settings.look.mode, settings.look.dither) {
        val dark = Dither.colors.isDark
        SideEffect { onDark(dark) }
        Box(Modifier.fillMaxWidth().background(Dither.colors.bg), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().navigationBarsPadding().padding(bottom = bottomGap)) {
                Strip(state, settings, link, dictation, actions)
                val terminal = when (settings.terminalRowValue) {
                    TerminalRow.Auto -> state.field.raw && !state.field.launcher
                    TerminalRow.Always -> true
                    TerminalRow.Never -> false
                }
                if (terminal) KeyPlane(remember { listOf(Layouts.terminal) }, 42.dp, state, settings, actions, Modifier.padding(horizontal = 3.dp))
                // Every page is as tall as the letters, so nothing jumps when switching.
                val height = settings.rowHeight.dp * if (settings.numberRow) 5 else 4
                if (state.page == Page.Emoji) {
                    EmojiPanel(state, settings, actions, Modifier.height(height))
                } else if (state.page == Page.Languages) {
                    LanguagesPanel(state, actions, Modifier.height(height))
                } else {
                    val language = state.language
                    val several = state.languages.size > 1
                    val rows = remember(state.page, language, settings.arrangement(language), settings.numberRow, state.field.comma, settings.commaByPeriod, several) {
                        Layouts.rows(state.page, settings.arrangement(language), settings.numberRow, state.field.comma, settings.commaByPeriod, language.accents, several)
                    }
                    KeyPlane(rows, height, state, settings, actions, Modifier.padding(horizontal = 3.dp))
                }
            }
            Hairline()
        }
    }
}

/** Suggestions while a word is being typed and after one, what dictation is doing while it's on, tools otherwise. */
@Composable
private fun Strip(state: KeyboardState, settings: Settings, link: LauncherLink, dictation: Dictation, actions: KeyboardActions) {
    val colors = Dither.colors
    // Passwords aren't for saying out loud.
    val mic = settings.dictation && !state.field.password
    val listening = dictation.phase != Dictation.Phase.Idle
    val problem = dictation.problem
    if (problem != null) LaunchedEffect(problem) {
        delay(4000)
        dictation.dismissProblem()
    }
    Row(Modifier.fillMaxWidth().height(stripHeight).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (mic && (listening || problem != null)) {
            val text = when {
                dictation.phase == Dictation.Phase.Listening -> "Listening…"
                listening -> "Starting…"
                else -> problem.orEmpty()
            }
            Text(
                text, Modifier.weight(1f).padding(horizontal = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = Dither.type.body, color = if (listening) colors.text else colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Mic(listening, actions::dictate)
            return@Row
        }
        val words = state.suggestions
        // The next word can wait; an agent's answer and the tools the user asked for come first.
        if (words.isNotEmpty() && !(state.predicting && (state.tools || link.asked != null))) {
            if (state.predicting) Tool(Glyphs.Tools, "Tools") { state.tools = true }
            words.forEachIndexed { i, word ->
                if (i > 0) Box(Modifier.width(1.dp).height(18.dp).background(colors.hairline))
                Box(
                    Modifier.weight(1f).fillMaxHeight().padding(vertical = 4.dp, horizontal = 2.dp).clip(RoundedCornerShape(Radius.s))
                        .tappable({ actions.pick(word.text) }, { actions.forget(word.text) }, onLongClickLabel = "Forget this word", role = Role.Button),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        word.text, Modifier.padding(horizontal = 6.dp),
                        style = if (word.fix) Dither.type.bodyStrong.copy(fontWeight = FontWeight(650)) else Dither.type.body,
                        color = if (word.fix) colors.accent else colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (state.predicting) Corner(mic, actions)
            return@Row
        }
        Tool(Glyphs.Settings, "Keyboard settings", actions::openSettings)
        // With several languages the globe is for those, and has the emoji key's place.
        if (state.offersSwitch) Tool(if (state.languages.size > 1) Glyphs.Keyboard else Glyphs.Switch, "Next keyboard", actions::switchKeyboard)
        if (state.languages.size > 1) Tool(Glyphs.Emoji, "Emoji") { actions.press(Action.Show(Page.Emoji)) }
        Tool(Glyphs.Paste, "Paste", actions::paste)
        if (!state.field.raw && !state.field.password) {
            if (state.selecting) Tool(Glyphs.Copy, "Copy", actions::copy) else Tool(Glyphs.SelectAll, "Select all", actions::selectAll)
        }
        Spacer(Modifier.weight(1f))
        if (!state.field.password) {
            val asked = link.asked
            when {
                asked?.state == Asked.State.Working -> PillButton("Working…", actions::openTask, style = PillStyle.Secondary, icon = Glyphs.Agent, compact = true)
                asked?.state == Asked.State.Failed -> PillButton("See what failed", actions::openTask, style = PillStyle.Secondary, icon = Glyphs.Agent, compact = true)
                asked != null && (state.field.raw || asked.answer.isEmpty()) -> PillButton("See answer", actions::openTask, icon = Glyphs.Agent, compact = true)
                asked != null -> {
                    Tool(Glyphs.Agent, "See answer", actions::openTask)
                    PillButton("Insert", actions::insertAnswer, compact = true)
                }
                state.selecting && link.launcher != null -> PillButton("Ask Dither", actions::ask, icon = Glyphs.Agent, compact = true)
            }
            Spacer(Modifier.width(4.dp))
        }
        Corner(mic, actions)
    }
}

/** The end of the strip: the mic if it's on, or else the hide button. */
@Composable
private fun Corner(mic: Boolean, actions: KeyboardActions) =
    if (mic) Mic(false, actions::dictate) else Tool(Glyphs.Hide, "Hide keyboard", actions::hide)

/**
 * The dictation button: a pixel mic on a disc of accent dither, faint enough to read the mic over.
 * While [listening] it is a squared-off accent disc, and tapping it finishes.
 */
@Composable
private fun Mic(listening: Boolean, onClick: () -> Unit) {
    val colors = Dither.colors
    val style = if (listening) CircleStyle.Filled else CircleStyle.Tonal
    CircleButtonFrame(if (listening) "Stop dictating" else "Dictate", onClick, CircleSize.S.diameter, style = style, active = listening) { tint ->
        val texture = if (listening) Modifier else Modifier.ditherTexture(colors.accent.copy(alpha = 0.3f), 0.3f * Dither.intensity)
        Box(Modifier.fillMaxSize().then(texture), contentAlignment = Alignment.Center) {
            Icon(Glyphs.Mic, null, Modifier.size(CircleSize.S.icon), tint = if (listening) tint else colors.text)
        }
    }
}

@Composable
private fun Tool(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) =
    CircleIconButton(icon, label, onClick, tint = Dither.colors.textSecondary, size = CircleSize.S)

/** The languages to switch to, in place of the keys. */
@Composable
private fun LanguagesPanel(state: KeyboardState, actions: KeyboardActions, modifier: Modifier) {
    val colors = Dither.colors
    val list = rememberLazyListState()
    Column(modifier.fillMaxWidth()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().ditherScrollEdges(list, bottom = 14.dp), list) {
            items(state.languages) { language ->
                val on = language == state.language
                Row(
                    Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 10.dp, vertical = 2.dp).clip(RoundedCornerShape(Radius.s))
                        .background(if (on) colors.accentWash else Color.Transparent)
                        .tappable({ actions.switchLanguage(language) }, role = Role.Button)
                        .semantics { selected = on }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Text(language.ownName, style = Dither.type.body, color = if (on) colors.accent else colors.text, maxLines = 1) }
            }
        }
        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(Glyphs.Keyboard, "Letters", { actions.press(Action.Show(state.field.page)) }, size = CircleSize.S)
            Spacer(Modifier.weight(1f))
            PillButton("Language settings", actions::openLanguageSettings, style = PillStyle.Secondary, compact = true)
        }
    }
}

@Composable
private fun EmojiPanel(state: KeyboardState, settings: Settings, actions: KeyboardActions, modifier: Modifier) {
    val colors = Dither.colors
    // Frozen while the panel is open, so emoji don't move under the finger.
    val recent = remember { settings.list(settings.recentEmoji) }
    var tab by remember { mutableIntStateOf(if (recent.isEmpty()) 1 else 0) }
    val grid = rememberLazyGridState()
    LaunchedEffect(tab) { grid.scrollToItem(0) }
    Column(modifier.fillMaxWidth()) {
        val shown = if (tab == 0) recent else Emoji.categories[tab - 1].emoji
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (shown.isEmpty()) Text("Emoji you use show up here", style = Dither.type.small, color = colors.textTertiary)
            LazyVerticalGrid(GridCells.Adaptive(44.dp), Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 6.dp).ditherScrollEdges(grid, bottom = 14.dp), grid) {
                items(shown) { emoji ->
                    Box(Modifier.size(46.dp).clip(RoundedCornerShape(Radius.s)).tappable({ actions.emoji(emoji) }, scale = 0.86f), contentAlignment = Alignment.Center) {
                        Text(emoji, fontSize = 26.sp, color = colors.text)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(Glyphs.Keyboard, "Letters", { actions.press(Action.Show(state.field.page)) }, size = CircleSize.S)
            for (i in 0..Emoji.categories.size) {
                val name = if (i == 0) "Recent" else Emoji.categories[i - 1].name
                Box(
                    Modifier.weight(1f).fillMaxHeight().padding(vertical = 5.dp).clip(RoundedCornerShape(Radius.s))
                        .background(if (i == tab) colors.accentWash else Color.Transparent)
                        .tappable({ tab = i }, role = Role.Tab)
                        .semantics { contentDescription = name; selected = i == tab },
                    contentAlignment = Alignment.Center,
                ) { Text(if (i == 0) "🕘" else Emoji.categories[i - 1].emoji.first(), fontSize = 17.sp, maxLines = 1) }
            }
            CircleIconButton(Glyphs.Delete, "Delete", { actions.press(Action.Delete) }, size = CircleSize.S)
        }
    }
}
