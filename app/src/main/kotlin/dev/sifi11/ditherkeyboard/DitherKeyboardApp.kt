package dev.sifi11.ditherkeyboard

import android.app.Application
import androidx.compose.runtime.mutableStateMapOf
import dev.sifi11.ditherkeyboard.data.LanguageData
import dev.sifi11.ditherkeyboard.data.Learned
import dev.sifi11.ditherkeyboard.data.Packs
import dev.sifi11.ditherkeyboard.data.Settings
import dev.sifi11.ditherkeyboard.data.Swiping
import dev.sifi11.ditherkeyboard.keys.Language
import dev.sifi11.ditherkeyboard.launcher.LauncherLink
import dev.sifi11.ditherkeyboard.typing.Dictionary
import dev.sifi11.ditherkeyboard.typing.LanguageModel
import dev.sifi11.ditherkeyboard.typing.UserWords
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

class DitherKeyboardApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var settings: Settings private set
    lateinit var link: LauncherLink private set
    lateinit var packs: Packs private set
    /** How the user swipes, in every language. */
    lateinit var swiping: Swiping private set

    /** What the user types in one language: [learned] on disk, and all of what they taught the keyboard in [words]. */
    class Taught(val learned: Learned, val words: UserWords)
    private val taught = mutableStateMapOf<Language, Taught>()
    private fun learnedFile(language: Language) = File(filesDir, if (language == Language.English) "learned.tsv" else "learned-${language.code}.tsv")

    /** Read the first time it is wanted. Used from the main thread. */
    private fun taught(language: Language) = taught[language] ?: run {
        val learned = Learned(learnedFile(language), scope)
        Taught(learned, UserWords(settings.store(language), learned.personal, swiping.habits, language.code, learned::changed)).also { taught[language] = it }
    }

    /** What the user has taught the keyboard in [language], for suggestions. */
    fun words(language: Language) = taught(language).words

    /** The same for every language anything was learned in, on or not. */
    fun everyTaught(): List<Taught> = Language.entries.filter { it in taught || learnedFile(it).exists() || settings.store(it).kept.isNotEmpty() }.map(::taught)

    /** Forgets everything learned, but not the words added by hand. */
    fun forgetLearned() {
        everyTaught().forEach { it.words.clearLearned() }
        swiping.habits.clear()
    }

    private class Loaded(val language: Language, val from: File?, val data: Deferred<LanguageData?>)
    private var loaded: Loaded? = null

    /** The words of [language], read off the main thread, or null without its pack. Only the last one asked for is held on to. */
    fun data(language: Language): Deferred<LanguageData?> {
        val from = packs.file(language)
        loaded?.let { if (it.language == language && it.from == from) return it.data }
        val data = scope.async(Dispatchers.IO) {
            when {
                from != null -> Packs.read(from)
                language == Language.English -> LanguageData(Dictionary.read(assets.open("words_en.txt").bufferedReader()), LanguageModel.read(assets.open("model_en.bin")))
                else -> null
            }
        }
        loaded = Loaded(language, from, data)
        return data
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = Settings(this)
        swiping = Swiping(File(filesDir, "swiping.tsv"), scope)
        packs = Packs(File(filesDir, "packs"), Packs.catalog(assets.open("packs.tsv").bufferedReader().readLines()))
        link = LauncherLink(this, settings, scope) { packs.install(it) }
        link.refresh()
    }

    companion object {
        lateinit var instance: DitherKeyboardApp private set
    }
}
