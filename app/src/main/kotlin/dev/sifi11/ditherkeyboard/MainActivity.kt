package dev.sifi11.ditherkeyboard

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import design.dither.theme.DitherTheme
import dev.sifi11.ditherkeyboard.ui.SettingsScreen
import dev.sifi11.ditherkeyboard.ui.Setup

/** Setup and settings, and where the keyboard sends the user to allow the microphone. */
class MainActivity : ComponentActivity() {
    private var setup by mutableStateOf(Setup.Off)
    private var microphone by mutableStateOf(false)
    /** The keyboard sent the user here for the microphone, so once it's allowed they go back to what they were typing in. */
    private var returnAfterMicrophone = false

    private val askMicrophone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        microphone = granted
        val back = returnAfterMicrophone
        returnAfterMicrophone = false
        when {
            granted -> {
                DitherKeyboardApp.instance.settings.dictation = true
                if (back) moveTaskToBack(true)
            }
            // Android stops asking after the second no; only its app settings can change it then.
            !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) -> runCatching {
                startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setup = readSetup()
        microphone = readMicrophone()
        val settings = DitherKeyboardApp.instance.settings
        setContent {
            DitherTheme(settings.look.palette, settings.look.mode, settings.look.dither) {
                SettingsScreen(settings, DitherKeyboardApp.instance.link, DitherKeyboardApp.instance.words, DitherKeyboardApp.instance.learned.size, setup, microphone, ::requestMicrophone)
            }
        }
        if (savedInstanceState == null) answer(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        answer(intent)
    }

    private fun answer(intent: Intent?) {
        if (intent?.getBooleanExtra(ASK_MICROPHONE, false) != true) return
        returnAfterMicrophone = intent.getBooleanExtra(GO_BACK, false)
        intent.removeExtra(ASK_MICROPHONE)
        requestMicrophone()
    }

    private fun requestMicrophone() {
        if (readMicrophone()) {
            microphone = true
            if (returnAfterMicrophone) moveTaskToBack(true)
            returnAfterMicrophone = false
            return
        }
        askMicrophone.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun readMicrophone() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun onStart() {
        super.onStart()
        DitherKeyboardApp.instance.link.run {
            showsUpdate = true
            refresh()
        }
    }

    override fun onStop() {
        DitherKeyboardApp.instance.link.showsUpdate = false
        super.onStop()
    }

    // Coming back from Android's settings, and from the keyboard picker, which only takes the focus.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            setup = readSetup()
            microphone = readMicrophone()
            DitherKeyboardApp.instance.link.refresh()
        }
    }

    companion object {
        /** Extra the keyboard sets to have the microphone permission asked for. */
        const val ASK_MICROPHONE = "dev.sifi11.ditherkeyboard.ASK_MICROPHONE"
        /** With [ASK_MICROPHONE]: the keyboard was open in another app, to go back to once the microphone is allowed. */
        const val GO_BACK = "dev.sifi11.ditherkeyboard.GO_BACK"
    }

    private fun readSetup(): Setup {
        val current = AndroidSettings.Secure.getString(contentResolver, AndroidSettings.Secure.DEFAULT_INPUT_METHOD)
        return when {
            current?.let(ComponentName::unflattenFromString)?.packageName == packageName -> Setup.Chosen
            getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == packageName } -> Setup.Enabled
            else -> Setup.Off
        }
    }
}
