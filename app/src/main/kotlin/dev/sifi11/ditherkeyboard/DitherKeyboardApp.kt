package dev.sifi11.ditherkeyboard

import android.app.Application
import dev.sifi11.ditherkeyboard.data.Settings
import dev.sifi11.ditherkeyboard.launcher.LauncherLink
import dev.sifi11.ditherkeyboard.typing.Dictionary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

class DitherKeyboardApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var settings: Settings private set
    lateinit var link: LauncherLink private set

    /** The word list, read once off the main thread the first time it is wanted. */
    val dictionary: Deferred<Dictionary> by lazy {
        scope.async(Dispatchers.IO) { Dictionary.read(assets.open("words_en.txt").bufferedReader()) }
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
