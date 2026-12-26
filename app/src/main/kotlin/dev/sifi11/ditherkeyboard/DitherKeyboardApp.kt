package dev.sifi11.ditherkeyboard

import android.app.Application
import dev.sifi11.ditherkeyboard.data.Learned
import dev.sifi11.ditherkeyboard.data.Settings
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
    /** What the user types, on disk. Read the first time it is wanted. */
    val learned by lazy { Learned(File(filesDir, "learned.tsv"), scope) }
    /** What the user has taught the keyboard, for suggestions. */
    val words by lazy { UserWords(settings, learned.personal, learned::changed) }

    /** The word list, read once off the main thread the first time it is wanted. */
    val dictionary: Deferred<Dictionary> by lazy {
        scope.async(Dispatchers.IO) { Dictionary.read(assets.open("words_en.txt").bufferedReader()) }
    }
    /** Which words follow which, read the same way. */
    val model: Deferred<LanguageModel> by lazy {
        scope.async(Dispatchers.IO) { LanguageModel.read(assets.open("model_en.bin")) }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = Settings(this)
        link = LauncherLink(this, settings, scope)
        link.refresh()
    }

    companion object {
        lateinit var instance: DitherKeyboardApp private set
    }
}
