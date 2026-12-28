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
import dev.sifi11.ditherkeyboard.keys.Language
import dev.sifi11.ditherkeyboard.ui.SettingsHost
import dev.sifi11.ditherkeyboard.ui.SettingsPage
import dev.sifi11.ditherkeyboard.ui.SettingsScreen
import dev.sifi11.ditherkeyboard.ui.Setup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    private var page by mutableStateOf(SettingsPage.Home)
    /** The one whose settings are open, on [SettingsPage.Languages]. */
    private var language by mutableStateOf<Language?>(null)
    private var picked by mutableStateOf<String?>(null)

    private val pickPack = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val app = DitherKeyboardApp.instance
        picked = "Checking the file…"
        // Outlives the activity, as turning the phone shouldn't lose the file.
        app.scope.launch {
            val got = withContext(Dispatchers.IO) { runCatching { app.contentResolver.openInputStream(uri)?.use(app.packs::install) }.getOrNull() }
            picked = if (got == null) "That file isn't a language for this version of the keyboard" else "That was ${got.label}, which is ready now"
        }
    }

    private fun go(to: SettingsPage, of: Language?) {
        page = to
        language = of
        picked = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(PAGE, page.name)
        outState.putString("language", language?.code)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setup = readSetup()
        microphone = readMicrophone()
        val app = DitherKeyboardApp.instance
        val settings = app.settings
        if (savedInstanceState != null) {
            page = SettingsPage.entries.firstOrNull { it.name == savedInstanceState.getString(PAGE) } ?: SettingsPage.Home
            language = savedInstanceState.getString("language")?.let(Language::of)
        }
        setContent {
            DitherTheme(settings.look.palette, settings.look.mode, settings.look.dither) {
                SettingsScreen(app, page, language, SettingsHost(setup, microphone, ::requestMicrophone, picked) { pickPack.launch(arrayOf("*/*")) }, ::go)
            }
        }
        if (savedInstanceState == null) answer(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        answer(intent)
    }

    private fun answer(intent: Intent?) {
        intent?.getStringExtra(PAGE)?.let { name -> SettingsPage.entries.firstOrNull { it.name == name } }?.let { go(it, null) }
        intent?.removeExtra(PAGE)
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
        /** Extra with the name of the [SettingsPage] to open. */
        const val PAGE = "dev.sifi11.ditherkeyboard.PAGE"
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
