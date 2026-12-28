package dev.sifi11.ditherkeyboard.typing

/** The text field, as far as typing needs it. */
interface Editor {
    /** Shows [text] as the word in progress, replacing the previous one. */
    fun compose(text: String)
    /** Inserts [text], replacing the word in progress. */
    fun commit(text: String)
    /** Leaves the word in progress as it stands. */
    fun finish()
    /** One press of backspace: the selection, or whatever is before the cursor. */
    fun delete()
    fun removeBefore(count: Int)
    /** Removes text on both sides of the cursor. */
    fun removeAround(before: Int, after: Int)
    fun textBefore(count: Int): String
    fun textAfter(count: Int): String
}

/**
 * Turns key presses into edits: builds up the word in progress, corrects it at the space bar,
 * takes a correction back on backspace, and makes a full stop of two spaces.
 */
class Typist(private val editor: Editor) {
    /** Track the word in progress, for suggestions. Off in password, address and terminal fields. */
    var composes = false
    var autoPeriod = true
    /** The word to put in place of a finished one, or null. */
    var correct: (String) -> String? = { null }
    /** The user took back a correction of this word. */
    var onKept: (String) -> Unit = {}
    /** Whether the word in progress is only the start of one, as "l'" is. */
    var elides: (String) -> Boolean = { false }
    /** A word is finished, and in the text like this. */
    var onWord: (String) -> Unit = {}
    /** The text just before the cursor is being deleted, where the last finished word is. */
    var onErase: () -> Unit = {}

    /** The word in progress. */
    var word = ""
        private set
    /** Where each letter of [word] was touched, or null for letters that weren't. */
    var taps: List<Tap?> = emptyList()
        private set

    private class Undo(val typed: String, val inserted: String, val after: String)
    private var undo: Undo? = null
    private var spaced = false
    private var picked = false

    /** [word] was swiped, so it is a whole word already. */
    var swiped = false
        private set

    /** [word] was started right in front of another, so the two may be one word being mended. */
    var joined = false
        private set

    /** Forgets everything, for a new field or a moved cursor. Edits nothing. */
    fun reset() {
        clear()
        undo = null
        spaced = false
        picked = false
    }

    /** Ends the word in progress without correcting it. */
    fun finish() {
        val typed = word
        val whole = !joined
        if (typed.isNotEmpty()) editor.finish()
        reset()
        if (typed.isNotEmpty() && whole) onWord(typed)
    }

    private fun clear() {
        word = ""
        taps = emptyList()
        swiped = false
        joined = false
    }

    /** Types [text]. [tap] is where its key was touched. */
    fun type(text: String, tap: Tap? = null) {
        val c = text.singleOrNull()
        val letter = c != null && (c.isLetter() || (c == '\'' && word.isNotEmpty()))
        val afterPick = picked
        undo = null
        spaced = false
        picked = false
        // Tapping a letter after a swiped word starts the next one. An apostrophe goes on with it.
        if (swiped && letter) if (c == '\'') swiped = false else end(" ", correcting = false)
        if (letter && composes && (word.isNotEmpty() || startsWord())) {
            if (word.isEmpty()) joined = editor.textAfter(1).firstOrNull()?.isLetter() == true
            word += text
            taps = taps + tap
            editor.compose(word)
            return
        }
        // The space a suggestion brought goes before punctuation that hugs the word.
        if (afterPick && c != null && c in HUGGING && editor.textBefore(1) == " ") editor.removeBefore(1)
        end(text, correcting = c != null && c in HUGGING)
    }

    /** Puts in a swiped word, which stays in progress so another can take its place. Spaces itself from what is before it. */
    fun swipe(text: String) {
        // A word goes straight on after "l'".
        if (elides(word)) finish() else if (word.isNotEmpty()) end(" ", correcting = true) else if (needsSpace()) editor.commit(" ")
        undo = null
        spaced = false
        picked = false
        word = text
        taps = List(text.length) { null }
        swiped = true
        editor.compose(text)
    }

    fun space() {
        val again = spaced && word.isEmpty()
        undo = null
        picked = false
        if (again && autoPeriod) {
            val before = editor.textBefore(2)
            if (before.length == 2 && before[1] == ' ' && (before[0].isLetterOrDigit() || before[0] in ")\"'")) {
                editor.removeBefore(1)
                editor.commit(". ")
                spaced = false
                return
            }
        }
        end(" ", correcting = true)
        spaced = true
    }

    fun backspace() {
        val back = undo
        undo = null
        spaced = false
        picked = false
        when {
            back != null && editor.textBefore(back.inserted.length) == back.inserted -> {
                editor.removeBefore(back.inserted.length)
                editor.commit(back.typed + back.after)
                onKept(back.typed)
            }
            // A swipe that went wrong is wrong as a whole.
            swiped -> {
                clear()
                editor.commit("")
            }
            word.isNotEmpty() -> {
                word = word.dropLast(1)
                taps = taps.dropLast(1)
                if (word.isEmpty()) editor.commit("") else editor.compose(word)
            }
            else -> {
                onErase()
                editor.delete()
            }
        }
    }

    /** Puts in a suggestion, for the word in progress if there is one. */
    fun pick(text: String) {
        reset()
        editor.commit("$text ")
        picked = true
        onWord(text)
    }

    /** Puts [text] in place of the finished word around the cursor, which has [before] letters before it and [after] after. */
    fun replace(before: Int, after: Int, text: String, space: Boolean) {
        // Even with no word in progress here: if the field still has one, the text would go there instead.
        editor.finish()
        reset()
        editor.removeAround(before, after)
        editor.commit(if (space) "$text " else text)
        picked = space
        onWord(text)
    }

    private fun end(after: String, correcting: Boolean) {
        val typed = word
        val fix = if (typed.isNotEmpty() && correcting && !swiped) correct(typed) else null
        clear()
        if (fix != null && fix != typed) {
            editor.commit(fix + after)
            undo = Undo(typed, fix + after, after)
        } else {
            if (typed.isNotEmpty()) editor.finish()
            editor.commit(after)
        }
        if (typed.isNotEmpty()) onWord(fix ?: typed)
    }

    /** Letters added to something already there ("2nd", "example.com", "#tag") are typed as they are. */
    private fun startsWord(): Boolean {
        val before = editor.textBefore(1).lastOrNull() ?: return true
        return !before.isLetterOrDigit() && before !in "@#_/\\.'’&~$"
    }

    private fun needsSpace(): Boolean {
        val before = editor.textBefore(1).lastOrNull() ?: return false
        return !before.isWhitespace() && before !in OPENING
    }

    private companion object {
        const val HUGGING = ".,!?;:"
        /** What a word follows without a space. */
        const val OPENING = "([{<\"'“‘@#/\\_-~"
    }
}
