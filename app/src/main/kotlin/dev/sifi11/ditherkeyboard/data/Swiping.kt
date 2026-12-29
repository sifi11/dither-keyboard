package dev.sifi11.ditherkeyboard.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.sifi11.ditherkeyboard.typing.Habits
import java.io.File
import kotlinx.coroutines.CoroutineScope

/** Keeps what [Habits] learns on this phone. Used from the main thread. */
class Swiping(file: File, scope: CoroutineScope) {
    val habits: Habits = Habits { changed() }

    /** Whether there is anything to forget, for the settings screen. */
    var known by mutableStateOf(false)
        private set

    private val saved = SavedFile(file, scope, habits::read, habits::write) { known = !habits.isEmpty }

    private fun changed() {
        known = !habits.isEmpty
        saved.changed()
    }
}
