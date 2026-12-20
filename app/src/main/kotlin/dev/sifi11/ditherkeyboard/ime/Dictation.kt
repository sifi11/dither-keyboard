package dev.sifi11.ditherkeyboard.ime

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * Dictation through Android's own speech recognition, so no other app is needed. It prefers the
 * recognizer that runs on the phone, where there is one, and asks every recognizer to stay offline.
 * The keyboard itself still has no internet access: the audio goes only to the phone's speech service.
 *
 * [onWords] gets the words so far while they are spoken ([done] false), then the final words once ([done] true).
 * Used from the main thread.
 */
class Dictation(private val context: Context, private val onWords: (text: String, done: Boolean) -> Unit) {
    enum class Phase { Idle, Starting, Listening }

    var phase by mutableStateOf(Phase.Idle); private set
    /** Why the last dictation stopped early, to show in the strip; null when there is nothing to say. */
    var problem by mutableStateOf<String?>(null); private set

    private var recognizer: SpeechRecognizer? = null
    /** The phone's own recognizer was tried and can't do this language, so use the system one. */
    private var skipOnDevice = false
    private var heard = ""

    fun permitted() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun onDeviceAvailable() = Companion.onDeviceAvailable(context)

    /** Starts listening. False when the microphone permission is missing; the caller has to ask for it. */
    fun start(): Boolean {
        if (!permitted()) return false
        end(type = false)
        problem = null
        val onDevice = !skipOnDevice && onDeviceAvailable()
        val made = runCatching {
            when {
                onDevice -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
                else -> null
            }
        }.getOrNull()
        if (made == null) {
            problem = if (skipOnDevice) "Voice typing can't do this language yet" else "This phone has no speech recognition"
            return true
        }
        recognizer = made
        made.setRecognitionListener(Listener(made, onDevice))
        phase = Phase.Starting
        runCatching { made.startListening(intent()) }.onFailure { fail(made, "Couldn't start listening") }
        return true
    }

    /**
     * Stops listening. With [keep], what was heard is typed: while the recognizer is listening it is
     * asked to finish, and its final words follow. Without, the words so far are dropped.
     */
    fun stop(keep: Boolean = true) {
        val current = recognizer ?: return
        if (keep && phase == Phase.Listening) runCatching { current.stopListening() }.onSuccess { return }
        end(keep)
    }

    /** Lets the recognizer go, and with [type] hands on what it heard. */
    private fun end(type: Boolean) {
        val current = recognizer ?: return
        recognizer = null
        runCatching { current.cancel() }
        runCatching { current.destroy() }
        phase = Phase.Idle
        val words = heard
        heard = ""
        if (type && words.isNotEmpty()) onWords(words, true)
    }

    fun dismissProblem() { problem = null }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)

    private fun fail(from: SpeechRecognizer, message: String?) {
        if (recognizer !== from) return
        end(type = true)
        problem = message
    }

    private inner class Listener(private val from: SpeechRecognizer, private val onDevice: Boolean) : RecognitionListener {
        private fun current() = recognizer === from

        override fun onReadyForSpeech(params: Bundle?) { if (current()) phase = Phase.Listening }
        override fun onBeginningOfSpeech() { if (current()) phase = Phase.Listening }
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            if (!current()) return
            val text = first(partialResults) ?: return
            heard = text
            onWords(text, false)
        }

        override fun onResults(results: Bundle?) {
            if (!current()) return
            first(results)?.let { heard = it }
            if (heard.isEmpty()) problem = "Didn't catch that"
            end(type = true)
        }

        override fun onError(error: Int) {
            if (!current()) return
            val language = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
            if (onDevice && language && heard.isEmpty()) {
                // The phone's recognizer hasn't got this language; fetch it for next time and use the system one now.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runCatching { from.triggerModelDownload(intent()) }
                skipOnDevice = true
                end(type = false)
                start()
                return
            }
            fail(from, message(error))
        }
    }

    companion object {
        /** Whether the phone has any speech recognition to use. */
        fun available(context: Context) = onDeviceAvailable(context) || SpeechRecognizer.isRecognitionAvailable(context)

        private fun onDeviceAvailable(context: Context) =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

        private fun first(bundle: Bundle?) =
            bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

        fun message(error: Int): String? = when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Allow the microphone for Dither Keyboard"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The microphone is busy"
            SpeechRecognizer.ERROR_AUDIO -> "Couldn't use the microphone"
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "Download this language for offline voice typing"
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Voice typing can't do this language yet"
            SpeechRecognizer.ERROR_CLIENT -> null
            else -> "Voice typing stopped"
        }
    }
}
