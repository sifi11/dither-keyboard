package dev.sifi11.ditherkeyboard.data

import android.util.AtomicFile
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import dev.sifi11.ditherkeyboard.typing.Personal
import java.io.File
import java.io.FileNotFoundException
import java.io.StringWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Keeps what [Personal] learns in the app's own storage, which no other app can read and Android
 * doesn't back up. Used from the main thread.
 */
class Learned(file: File, private val scope: CoroutineScope) {
    val personal = Personal()
    private val file = AtomicFile(file)
    private val writing = Mutex()
    private var saving: Job? = null

    /** How many words it knows, for the settings screen. */
    var size by mutableIntStateOf(0)
        private set

    private val loaded: Deferred<Unit> = scope.async {
        withContext(Dispatchers.IO) {
            try {
                this@Learned.file.openRead().bufferedReader().use { personal.read(it) }
            } catch (_: FileNotFoundException) {
                // Nothing learned yet.
            } catch (e: Exception) {
                Log.w("Learned", "Couldn't read what was learned", e)
            }
        }
        size = personal.size
    }

    /** [personal] has changed. Saves it soon, together with whatever else changes by then. */
    fun changed() {
        size = personal.size
        if (saving?.isActive == true) return
        saving = scope.launch {
            delay(SAVE_AFTER)
            // From here on a change needs another save.
            saving = null
            save()
        }
    }

    private suspend fun save() {
        loaded.await()
        withContext(Dispatchers.IO) {
            writing.withLock {
                val text = StringWriter().also(personal::write).toString()
                val stream = file.startWrite()
                try {
                    stream.write(text.toByteArray())
                    file.finishWrite(stream)
                } catch (e: Exception) {
                    file.failWrite(stream)
                    Log.w("Learned", "Couldn't save what was learned", e)
                }
            }
        }
    }

    private companion object {
        const val SAVE_AFTER = 3000L
    }
}
