package dev.sifi11.ditherkeyboard.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import design.dither.components.CircleIconButton
import design.dither.components.CircleSize
import design.dither.components.DitherChip
import design.dither.components.DitherSwitch
import design.dither.components.ListRow
import design.dither.components.PillButton
import design.dither.components.PillStyle
import design.dither.components.SectionHeader
import design.dither.theme.Dither
import dev.sifi11.ditherkeyboard.DitherKeyboardApp
import dev.sifi11.ditherkeyboard.data.Packs
import dev.sifi11.ditherkeyboard.keys.Language

/** The languages: those that are on, in order, then the rest, with the phone's own first. */
internal fun LazyListScope.languages(app: DitherKeyboardApp, open: (Language) -> Unit) {
    val s = app.settings
    val on = s.languages
    item { SectionHeader("On") }
    items(on, key = { it.code }) { language ->
        ListRow(language.label, supporting = status(app, language), onClick = { open(language) }, trailing = {
            if (language != on.first()) CircleIconButton(Glyphs.Up, "Move ${language.label} up", { s.moveUp(language) }, tint = Dither.colors.textSecondary, size = CircleSize.S)
            DitherSwitch(true, { s.turn(language, false) }, Modifier.padding(end = 12.dp), enabled = on.size > 1)
        })
    }
    val off = Language.entries - on.toSet()
    if (off.isEmpty()) return
    item { SectionHeader("More languages") }
    item {
        val locales = LocalConfiguration.current.locales
        val phone = List(locales.size()) { locales[it].language }
        Column {
            for (language in off.sortedBy { it.code !in phone }) {
                ListRow(
                    language.label, supporting = if (language.code in phone) "${language.ownName}, one of this phone's languages" else language.ownName, onClick = { open(language) },
                    trailing = { DitherSwitch(false, { s.turn(language, true) }, Modifier.padding(end = 12.dp)) },
                )
            }
        }
    }
}

private fun status(app: DitherKeyboardApp, language: Language): String {
    val arrangement = app.settings.arrangement(language).label
    return when {
        language == Language.English || app.packs.file(language) != null -> arrangement
        app.link.fetching[language]?.problem == null && language in app.link.fetching -> "$arrangement, downloading"
        else -> "$arrangement. Download for suggestions and swipe"
    }
}

/** One language: on or off, its layout, and its pack. */
internal fun LazyListScope.language(app: DitherKeyboardApp, language: Language, host: SettingsHost) {
    val s = app.settings
    item {
        val on = language in s.languages
        Toggle("Type in ${language.label}", if (on && s.languages.size == 1) "The only language on" else "The globe key switches between languages", on) { s.turn(language, it) }
    }
    if (language.layouts.size > 1) {
        item { SectionHeader("Layout") }
        item { Chips { language.layouts.forEach { a -> DitherChip(a.label, s.arrangement(language) == a, { s.arrange(language, a) }) } } }
    }
    item { SectionHeader("Suggestions and swipe") }
    item { if (language == Language.English) ListRow("Built in") else Pack(app, language, host) }
}

/** Getting a language's pack: through Dither Launcher if it can, or else with the browser and a file picker. */
@Composable
private fun Pack(app: DitherKeyboardApp, language: Language, host: SettingsHost) {
    val context = LocalContext.current
    val link = app.link
    val here = app.packs.file(language) != null
    val outdated = app.packs.outdated(language)
    val fetch = link.fetching[language]
    val busy = fetch != null && fetch.problem == null
    val size = app.packs.catalog[language]?.let { "%.1f MB".format(it.size / 1048576.0) }.orEmpty()
    val through = link.launcher != null && link.fetches
    ListRow(when {
        busy -> "Downloading"
        outdated -> "A newer version is available"
        here -> "Downloaded"
        else -> "Not downloaded, $size"
    })
    // Longer than a row has room for.
    Text(
        fetch?.problem ?: host.picked?.takeIf { !here || outdated } ?: when {
            busy -> "Dither Launcher is fetching it."
            here && !outdated -> "Suggestions, autocorrect, swipe and next words work."
            through -> "Dither Launcher downloads it, as the keyboard has no internet access."
            else -> "The keyboard has no internet access, so download the file in your browser, then choose it here."
        },
        Modifier.padding(horizontal = 20.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = Dither.type.small, color = Dither.colors.textSecondary,
    )
    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (busy) PillButton("Downloading ${(fetch!!.fraction * 100).toInt()}%", {}, compact = true, enabled = false)
        else if (!here || outdated) {
            if (through) PillButton(if (fetch?.problem != null) "Try again" else "Download", { link.fetch(language) }, compact = true)
            else {
                PillButton("Download", { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Packs.url(language)))) } }, compact = true)
                PillButton("Choose the file", host.pickPack, style = PillStyle.Secondary, compact = true)
            }
        }
        if (here && !busy) PillButton("Remove", { app.packs.remove(language) }, style = PillStyle.Secondary, compact = true)
    }
}
