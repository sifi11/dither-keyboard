package dev.sifi11.ditherkeyboard.data

import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.io.FileNotFoundException
import java.io.Reader
import java.io.StringWriter
import java.io.Writer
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
 * Keeps something learned in the app's own storage, which no other app can read and Android doesn't
 * back up. [read] gets what is there at once, and then [onLoaded] is called. Used from the main thread.
 */
class SavedFile(file: File, private val scope: CoroutineScope, private val read: (Reader) -> Unit, private val write: (Writer) -> Unit, onLoaded: () -> Unit = {}) {
    private val file = AtomicFile(file)
    private val writing = Mutex()
    private var saving: Job? = null

    private val loaded: Deferred<Unit> = scope.async {
        withContext(Dispatchers.IO) {
            try {
                this@SavedFile.file.openRead().bufferedReader().use(read)
            } catch (_: FileNotFoundException) {
                // Nothing learned yet.
            } catch (e: Exception) {
                Log.w("SavedFile", "Couldn't read what was learned", e)
            }
        }
        onLoaded()
    }

    /** What is kept has changed. Saves it soon, together with whatever else changes by then. */
    fun changed() {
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
                val text = StringWriter().also(write).toString()
                val stream = file.startWrite()
                try {
                    stream.write(text.toByteArray())
                    file.finishWrite(stream)
                } catch (e: Exception) {
                    file.failWrite(stream)
                    Log.w("SavedFile", "Couldn't save what was learned", e)
                }
            }
        }
    }

    private companion object {
        const val SAVE_AFTER = 3000L
    }
}
