package dev.sifi11.ditherkeyboard

import android.content.ComponentName
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import design.dither.theme.DitherTheme
import dev.sifi11.ditherkeyboard.ui.SettingsScreen
import dev.sifi11.ditherkeyboard.ui.Setup

/** Setup and settings. */
class MainActivity : ComponentActivity() {
    private var setup by mutableStateOf(Setup.Off)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setup = readSetup()
        val settings = DitherKeyboardApp.instance.settings
        setContent {
            DitherTheme(settings.look.palette, settings.look.mode, settings.look.dither) { SettingsScreen(settings, DitherKeyboardApp.instance.link, setup) }
        }
    }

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
            DitherKeyboardApp.instance.link.refresh()
        }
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
