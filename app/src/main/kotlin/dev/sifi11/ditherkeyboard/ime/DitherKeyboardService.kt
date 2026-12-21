package dev.sifi11.ditherkeyboard.ime

import android.content.Intent
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.sifi11.ditherkeyboard.DitherKeyboardApp
import dev.sifi11.ditherkeyboard.MainActivity
import dev.sifi11.ditherkeyboard.keys.Action
import dev.sifi11.ditherkeyboard.keys.Arrangement
import dev.sifi11.ditherkeyboard.keys.Geometry
import dev.sifi11.ditherkeyboard.keys.Page
import dev.sifi11.ditherkeyboard.typing.Added
import dev.sifi11.ditherkeyboard.typing.Context
import dev.sifi11.ditherkeyboard.typing.Dictionary
import dev.sifi11.ditherkeyboard.typing.Editor
import dev.sifi11.ditherkeyboard.typing.Point
import dev.sifi11.ditherkeyboard.typing.Sentences
import dev.sifi11.ditherkeyboard.typing.Slips
import dev.sifi11.ditherkeyboard.typing.Suggester
import dev.sifi11.ditherkeyboard.typing.Suggestion
import dev.sifi11.ditherkeyboard.typing.Swiper
import dev.sifi11.ditherkeyboard.typing.Tap
import dev.sifi11.ditherkeyboard.typing.Touched
import dev.sifi11.ditherkeyboard.typing.Typist
import dev.sifi11.ditherkeyboard.ui.Keyboard
import kotlin.math.max
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The keyboard itself: connects the keys in [Keyboard] to the text field through [Typist]. */
class DitherKeyboardService : InputMethodService(), LifecycleOwner, SavedStateRegistryOwner, KeyboardActions {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val settings get() = DitherKeyboardApp.instance.settings
    private val learned get() = DitherKeyboardApp.instance.learned
    private val link get() = DitherKeyboardApp.instance.link
    private val state = KeyboardState()
    private val dictation = Dictation(this, ::heard)
    /** Where dictated words go: after a space or not, and starting a sentence or not. Set as dictation starts. */
    private var spoken = Spoken()

    private var suggester: Suggester? = null
    private var suggesterFor: Arrangement? = null
    private var suggesting: Job? = null
    /** What the last swipe could have been, likeliest first. */
    private var swiped = emptyList<String>()
    /** The words before the one in progress, as of the last [refreshSuggestions]. */
    private var context = Context()
    /** The finished word the strip's suggestions would replace, or null if they are for one being typed or the next. */
    private var touched: Touched? = null

    /** Shift was tapped since the last letter, so the field's own idea of capitals has to wait. */
    private var manualShift = false
    private var shiftTapped = 0L

    private val editor = object : Editor {
        override fun compose(text: String) { currentInputConnection?.setComposingText(text, 1) }
        override fun commit(text: String) { currentInputConnection?.commitText(text, 1) }
        override fun finish() { currentInputConnection?.finishComposingText() }
        override fun removeBefore(count: Int) { currentInputConnection?.deleteSurroundingText(count, 0) }
        override fun textBefore(count: Int) = currentInputConnection?.getTextBeforeCursor(count, 0)?.toString().orEmpty()
        override fun removeAround(before: Int, after: Int) { currentInputConnection?.deleteSurroundingText(before, after) }
        override fun textAfter(count: Int) = currentInputConnection?.getTextAfterCursor(count, 0)?.toString().orEmpty()
        // A key press lets the field remove whole emoji and selections, and works in terminals.
        override fun delete() = sendKey(KeyEvent.KEYCODE_DEL)
    }
    private val typist = Typist(editor).apply {
        correct = { word -> if (settings.autocorrect) suggester?.correction(word, context, taps) else null }
        onKept = { word ->
            learned.instead(word)
            keep(word)
        }
        onWord = { word -> if (learning()) learned.word(word, context) }
        onErase = { learned.undo() }
    }

    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    override fun onCreateInputView(): View {
        window.window?.let { w ->
            w.decorView.setViewTreeLifecycleOwner(this)
            w.decorView.setViewTreeSavedStateRegistryOwner(this)
            // The keyboard draws its own background down behind the navigation bar.
            @Suppress("DEPRECATION")
            w.navigationBarColor = Color.TRANSPARENT
            w.isNavigationBarContrastEnforced = false
        }
        return ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { Keyboard(state, settings, link, dictation, this@DitherKeyboardService, ::tintNavigation) }
        }
    }

    /** Android draws its hide and switch buttons over the keyboard's background; keep them readable on it. */
    private fun tintNavigation(dark: Boolean) {
        val w = window.window ?: return
        WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightNavigationBars = !dark
    }

    override fun onEvaluateFullscreenMode() = false

    override fun onStartInput(info: EditorInfo, restarting: Boolean) {
        super.onStartInput(info, restarting)
        learned.settle()
        typist.reset()
        // Until onStartInputView says what this field is, nothing in it is read.
        typist.composes = false
        refreshSuggestions()
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        registry.currentState = Lifecycle.State.RESUMED
        val field = Field.of(info)
        // Some apps restart input after every letter; that shouldn't throw the user off the symbols page.
        if (!restarting || field != state.field) state.page = field.page
        state.field = field
        state.ctrl = false
        state.alt = false
        state.selecting = info.initialSelStart != info.initialSelEnd
        link.refresh()
        state.offersSwitch = shouldOfferSwitchingToNextInputMethod()
        typist.composes = field.suggests && (settings.suggestions || settings.autocorrect || settings.swipe)
        typist.autoPeriod = settings.autoPeriod && field.suggests
        if (!restarting) {
            manualShift = false
            state.shift = Shift.Off
        }
        refreshCapitals()
        state.tools = false
        state.swipes = false
        if (typist.composes) loadSuggester()
        refreshSuggestions()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        quiet()
        learned.settle()
        super.onFinishInputView(finishingInput)
    }

    override fun onWindowHidden() {
        quiet()
        super.onWindowHidden()
        registry.currentState = Lifecycle.State.CREATED
    }

    override fun onDestroy() {
        dictation.stop(keep = false)
        registry.currentState = Lifecycle.State.DESTROYED
        scope.cancel()
        super.onDestroy()
    }

    override fun onUpdateSelection(oldStart: Int, oldEnd: Int, start: Int, end: Int, wordStart: Int, wordEnd: Int) {
        super.onUpdateSelection(oldStart, oldEnd, start, end, wordStart, wordEnd)
        state.selecting = start != end
        val word = typist.word
        if (word.isNotEmpty()) {
            // The cursor left the word, or the app cleared the field under it.
            val left = wordEnd >= 0 && (start != wordEnd || end != wordEnd)
            val gone = wordEnd < 0 && start < word.length
            if (left || gone) typist.finish()
        } else if (wordStart >= 0 && dictation.phase == Dictation.Phase.Idle) {
            // Some fields bring a finished word back to being in progress when an arrow key follows. The next letter would replace it.
            editor.finish()
        }
        refreshCapitals()
        if (typist.word.isEmpty()) refreshSuggestions()
    }

    // --- Keys ---

    override fun press(action: Action, tap: Tap?) {
        quiet()
        when (action) {
            is Action.Text -> {
                val upper = state.shift != Shift.Off
                type(if (upper) upper(action.text) else action.text, tap)
                return
            }
            Action.Space -> if (modified()) sendModified(" ") else {
                typist.space()
                if (state.page != Page.Number) state.page = Page.Letters
            }
            Action.Delete -> if (modified()) sendKey(KeyEvent.KEYCODE_DEL, meta()) else typist.backspace()
            Action.Enter -> enter()
            Action.Shift -> shift()
            Action.Ctrl -> state.ctrl = !state.ctrl
            Action.Alt -> state.alt = !state.alt
            is Action.Raw -> {
                typist.finish()
                sendKey(action.code, meta() or if (state.shift != Shift.Off && action.code == KeyEvent.KEYCODE_TAB) KeyEvent.META_SHIFT_ON else 0)
                releaseModifiers()
            }
            is Action.Show -> {
                state.page = action.page
                return
            }
        }
        refreshSuggestions()
    }

    override fun type(text: String) = type(text, null)

    private fun type(text: String, tap: Tap?) {
        quiet()
        if (modified()) sendModified(text) else typist.type(text, tap)
        manualShift = false
        if (state.shift == Shift.Once) state.shift = Shift.Off
        // Typing inside a finished word brings the strip back to suggestions, as typing a new one does.
        if (text.singleOrNull()?.isLetter() == true) state.tools = false
        // An apostrophe is nearly always followed by more of the word.
        if (text == "'" && state.page != Page.Letters) state.page = Page.Letters
        refreshSuggestions()
    }

    override fun swipe(path: List<Point>) {
        quiet()
        val from = suggester ?: return
        if (!typist.composes) return
        // The word in progress, if there is one, ends here and comes before the swiped one.
        val found = from.swipe(path, Context.of(editor.textBefore(Context.WINDOW)))
        if (found.isEmpty()) return
        swiped = found.map(::shifted)
        // As one edit, so the field doesn't report a cursor from halfway through it.
        val connection = currentInputConnection
        connection?.beginBatchEdit()
        typist.swipe(swiped.first())
        connection?.endBatchEdit()
        manualShift = false
        if (state.shift == Shift.Once) state.shift = Shift.Off
        refreshSuggestions()
    }

    override fun emoji(text: String) {
        quiet()
        typist.type(text)
        if (!state.field.private) {
            settings.recentEmoji = (listOf(text) + settings.list(settings.recentEmoji).filter { it != text }).take(32).joinToString("\n")
        }
        refreshSuggestions()
    }

    override fun moveCursor(by: Int) {
        quiet()
        typist.finish()
        refreshSuggestions()
        val code = if (by < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        val text = currentInputConnection?.let { if (by < 0) it.getTextBeforeCursor(1, 0) else it.getTextAfterCursor(1, 0) }
        // At the end of the text an arrow key would move focus to another view.
        if (state.field.raw || !text.isNullOrEmpty()) sendKey(code)
    }

    override fun pick(text: String) {
        quiet()
        touched?.let { return replace(it, text) }
        // Picking what was typed over a correction says the word is right.
        if (text == typist.word && state.suggestions.any { it.fix }) keep(text)
        typist.pick(text)
        manualShift = false
        if (state.shift == Shift.Once) state.shift = Shift.Off
        refreshSuggestions()
    }

    /** Puts [text] in place of [word], which the cursor was on when the strip showed it. */
    private fun replace(word: Touched, text: String) {
        val now = Touched.of(editor.textBefore(AROUND), editor.textAfter(AROUND))
        // If the cursor has moved on since, this would replace something else.
        if (now == word) {
            // As one edit, so the field doesn't report a cursor from halfway through it.
            val connection = currentInputConnection
            connection?.beginBatchEdit()
            typist.replace(word.before.length, word.after.length, text, space = editor.textAfter(word.after.length + 1).length == word.after.length)
            connection?.endBatchEdit()
            manualShift = false
            if (state.shift == Shift.Once) state.shift = Shift.Off
        }
        refreshSuggestions()
    }

    override fun forget(text: String) {
        learned.forget(text)
        settings.added = Added.without(settings.list(settings.added), text).joinToString("\n")
        val lower = text.lowercase()
        settings.kept = settings.list(settings.kept).filter { it != lower }.joinToString("\n")
        suggester?.let {
            it.kept -= lower
            it.added = settings.list(settings.added)
        }
        refreshSuggestions()
    }

    private fun enter() {
        // Shift turned off for the last line says nothing about the next.
        if (state.shift == Shift.Off) manualShift = false
        typist.finish()
        val info = currentInputEditorInfo
        val field = state.field
        when {
            modified() -> {
                sendKey(KeyEvent.KEYCODE_ENTER, meta())
                releaseModifiers()
            }
            field.enter != EnterKind.Newline -> currentInputConnection?.performEditorAction(info.imeOptions and EditorInfo.IME_MASK_ACTION)
            field.multiline && !field.raw -> editor.commit("\n")
            else -> sendKey(KeyEvent.KEYCODE_ENTER)
        }
    }

    private fun shift() {
        val now = SystemClock.uptimeMillis()
        state.shift = when (state.shift) {
            Shift.Off -> Shift.Once
            Shift.Once -> if (manualShift && now - shiftTapped < DOUBLE_TAP) Shift.Lock else Shift.Off
            Shift.Lock -> Shift.Off
        }
        shiftTapped = now
        manualShift = true
    }

    private fun refreshCapitals() {
        if (state.shift == Shift.Lock || manualShift) return
        state.shift = if (state.field.page == Page.Letters && wantsCapital()) Shift.Once else Shift.Off
    }

    /** The next letter starts a sentence, or the app wants it capital anyway. */
    private fun wantsCapital(): Boolean {
        val info = currentInputEditorInfo ?: return false
        val connection = currentInputConnection ?: return false
        if (!settings.autoCapitals || state.field.raw || info.inputType == 0) return false
        if (connection.getCursorCapsMode(info.inputType) != 0) return true
        // Many apps never ask for capitals, so look at the text too, where it is the kind that has sentences.
        if (!state.field.suggests) return false
        val before = connection.getTextBeforeCursor(Sentences.WINDOW, 0) ?: return false
        return Sentences.start(before.toString(), state.field.prose)
    }

    private fun modified() = state.ctrl || state.alt
    private fun meta() = (if (state.ctrl) KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON else 0) or
        (if (state.alt) KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON else 0)

    private fun releaseModifiers() {
        state.ctrl = false
        state.alt = false
    }

    /** Sends [text] as a key press with Ctrl or Alt held, or types it if no key makes it. */
    private fun sendModified(text: String) {
        typist.finish()
        val press = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray())
            ?.firstOrNull { it.action == KeyEvent.ACTION_DOWN && !KeyEvent.isModifierKey(it.keyCode) }
        if (press != null) sendKey(press.keyCode, press.metaState or meta()) else editor.commit(text)
        releaseModifiers()
    }

    private fun sendKey(code: Int, meta: Int = 0) {
        val connection = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        connection.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags))
        connection.sendKeyEvent(KeyEvent(now, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags))
    }

    // --- Suggestions ---

    private fun loadSuggester() {
        val arrangement = settings.arrangementValue
        val ready = suggester
        if (ready != null && suggesterFor == arrangement) {
            ready.kept = settings.list(settings.kept).toSet()
            ready.added = settings.list(settings.added)
            state.swipes = settings.swipe
            return
        }
        scope.launch {
            val app = DitherKeyboardApp.instance
            val model = app.model
            val centres = Geometry.centres(arrangement)
            suggester = Suggester(app.dictionary.await(), Slips(centres), model.await(), app.learned.personal, swiper = Swiper(centres)).also {
                it.kept = settings.list(settings.kept).toSet()
                it.added = settings.list(settings.added)
            }
            suggesterFor = arrangement
            // The field may have changed while the words loaded.
            state.swipes = typist.composes && settings.swipe
            refreshSuggestions()
        }
    }

    private fun refreshSuggestions() {
        suggesting?.cancel()
        val word = typist.word
        val taps = typist.taps
        val from = suggester
        val text = if (typist.composes) editor.textBefore(Context.WINDOW + max(word.length, Dictionary.MAX_LENGTH)) else ""
        val on = if (from != null && settings.suggestions) touching(text, from) else null
        val before = text.dropLast(on?.before?.length ?: word.length)
        context = Context.of(before)
        val now = context
        val predicts = on == null && word.isEmpty() && settings.predictions && !state.selecting && state.field.page == Page.Letters &&
            before.isNotBlank() && !before.last().isLetterOrDigit()
        if (from == null || !typist.composes || !settings.suggestions || on == null && word.isEmpty() && !predicts) {
            show(emptyList())
            return
        }
        if (typist.swiped) {
            show(swiped.map { Suggestion(it) })
            return
        }
        if (on != null) {
            suggesting = scope.launch {
                val found = withContext(Dispatchers.Default) { from.suggest(on.word, now) }
                if (typist.word != word || context != now) return@launch
                // The space bar leaves a finished word alone, so none of these is marked as what it would put in.
                show(if (found.size > 1) found.map { it.copy(fix = false) } else emptyList(), resting = true, on = on)
            }
            return
        }
        val autocorrect = settings.autocorrect
        suggesting = scope.launch {
            val found = withContext(Dispatchers.Default) { if (predicts) from.predict(now).map { Suggestion(it) } else from.suggest(word, now, taps) }
            if (typist.word != word || context != now) return@launch
            show(
                when {
                    predicts -> found.map { Suggestion(shifted(it.text)) }
                    autocorrect -> found
                    else -> found.map { it.copy(fix = false) }
                },
                predicts,
            )
        }
    }

    /** The finished word the cursor is in or beside, given the [text] before it. Letters typed in front of one count once they make a word with it ("h" before "ello"). */
    private fun touching(text: String, from: Suggester): Touched? {
        if (!typist.composes || state.selecting || typist.word.isNotEmpty() && !typist.joined) return null
        return Touched.of(text, editor.textAfter(AROUND))?.takeIf { typist.word.isEmpty() || from.knows(it.word) }
    }

    /** [resting] says no word is being typed. [on] is the finished word they are for, if there is one. */
    private fun show(suggestions: List<Suggestion>, resting: Boolean = false, on: Touched? = null) {
        state.suggestions = suggestions
        state.predicting = resting
        touched = on
        // A new word brings the strip back to suggestions.
        if (typist.word.isNotEmpty()) state.tools = false
    }

    /** [word] as Shift would have it typed. */
    private fun shifted(word: String) = when (state.shift) {
        Shift.Off -> word
        Shift.Once -> word.replaceFirstChar { it.uppercase() }
        Shift.Lock -> word.uppercase()
    }

    /** Nothing is learned from passwords, terminals, or fields that ask for it not to be, such as in private browser tabs. */
    private fun learning() = settings.learns && !state.field.private && state.field.suggests

    /** The user says [word] is right as it stands. */
    private fun keep(word: String) {
        val lower = word.lowercase()
        suggester?.let { it.kept += lower }
        if (!state.field.private) settings.kept = (settings.list(settings.kept).filter { it != lower } + lower).takeLast(500).joinToString("\n")
    }

    // --- The strip ---

    override fun copy() { currentInputConnection?.performContextMenuAction(android.R.id.copy) }

    override fun paste() {
        quiet()
        typist.finish()
        currentInputConnection?.performContextMenuAction(android.R.id.paste)
    }

    override fun selectAll() {
        quiet()
        typist.finish()
        currentInputConnection?.performContextMenuAction(android.R.id.selectAll)
    }

    /** Starts a task in Dither Launcher with the selected text, and stays here for the answer. */
    override fun ask() {
        val text = currentInputConnection?.getSelectedText(0)?.toString()?.takeIf { it.isNotBlank() } ?: return
        link.ask(text) { share(text) }
    }

    /** The way in for launchers without a link: share the text, which opens the launcher on the new task. */
    private fun share(text: String) {
        val target = link.launcher ?: return
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(target).putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
        requestHideSelf(0)
    }

    override fun insertAnswer() {
        val answer = link.asked?.answer?.takeIf { it.isNotEmpty() } ?: return
        // In a terminal, each line of it would run.
        if (state.field.raw || state.field.password) return
        quiet()
        typist.finish()
        editor.commit(answer)
        link.forget()
        refreshSuggestions()
    }

    override fun openTask() {
        val intent = link.asked?.let(link::open) ?: return
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        link.forget()
        requestHideSelf(0)
    }

    override fun dictate() {
        if (dictation.phase != Dictation.Phase.Idle) return dictation.stop()
        // The words go in at the cursor, so the word in progress has to be settled first.
        typist.finish()
        refreshSuggestions()
        val before = editor.textBefore(1)
        spoken = Spoken(
            space = before.isNotEmpty() && !before.last().isWhitespace() && before.last() !in "([{\"'",
            capital = wantsCapital(),
            // A terminal would take half-heard words as typed, so they only go in once they're final.
            live = !state.field.raw,
        )
        if (!dictation.start()) askForMicrophone()
    }

    /** The microphone permission can only be asked for from an activity. */
    private fun askForMicrophone() {
        // From a field in another app, the user goes back to it once the microphone is allowed.
        val elsewhere = currentInputEditorInfo?.packageName != packageName
        val intent = Intent(this, MainActivity::class.java).putExtra(MainActivity.ASK_MICROPHONE, true).putExtra(MainActivity.GO_BACK, elsewhere)
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        requestHideSelf(0)
    }

    /** Dictated words: shown underlined while they're spoken, typed when they're final. */
    private fun heard(text: String, done: Boolean) {
        val connection = currentInputConnection ?: return
        val words = (if (spoken.space) " " else "") + if (spoken.capital) text.replaceFirstChar { it.titlecase() } else text
        when {
            done -> {
                connection.commitText(words, 1)
                refreshCapitals()
            }
            spoken.live -> connection.setComposingText(words, 1)
        }
    }

    /** Stops dictating, leaving in the field what was heard so far. Typing while the mic is on means the user is done talking. */
    private fun quiet() {
        dictation.dismissProblem()
        if (dictation.phase == Dictation.Phase.Idle) return
        dictation.stop(keep = false)
        if (spoken.live) currentInputConnection?.finishComposingText()
    }

    override fun hide() = requestHideSelf(0)

    override fun switchKeyboard() { switchToNextInputMethod(false) }

    override fun openSettings() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        requestHideSelf(0)
    }

    private data class Spoken(val space: Boolean = false, val capital: Boolean = false, val live: Boolean = true)

    companion object {
        private const val DOUBLE_TAP = 350L
        /** How much text on each side of the cursor shows the word it is on, and what that word is joined to. */
        private const val AROUND = Dictionary.MAX_LENGTH + 2

        /** Upper case, unless that takes more than one character ("ß"). */
        fun upper(text: String) = text.uppercase().takeIf { it.length == text.length } ?: text
    }
}
