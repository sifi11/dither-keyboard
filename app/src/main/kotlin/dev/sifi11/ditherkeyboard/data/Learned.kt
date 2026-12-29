package dev.sifi11.ditherkeyboard.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import dev.sifi11.ditherkeyboard.typing.Personal
import java.io.File
import kotlinx.coroutines.CoroutineScope

/** Keeps what [Personal] learns on this phone. Used from the main thread. */
class Learned(file: File, scope: CoroutineScope) {
    val personal = Personal()

    /** How many words it knows, for the settings screen. */
    var size by mutableIntStateOf(0)
        private set

    private val saved = SavedFile(file, scope, personal::read, personal::write) { size = personal.size }

    /** [personal] has changed. */
    fun changed() {
        size = personal.size
        saved.changed()
    }
}
