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
    fun textBefore(count: Int): String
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

    /** The word in progress. */
    var word = ""
        private set

    private class Undo(val typed: String, val inserted: String, val after: String)
    private var undo: Undo? = null
    private var spaced = false
    private var picked = false

    /** Forgets everything, for a new field or a moved cursor. Edits nothing. */
    fun reset() {
        word = ""
        undo = null
        spaced = false
        picked = false
    }

    /** Ends the word in progress without correcting it. */
    fun finish() {
        if (word.isNotEmpty()) editor.finish()
        reset()
    }

    fun type(text: String) {
        val c = text.singleOrNull()
        val letter = c != null && (c.isLetter() || (c == '\'' && word.isNotEmpty()))
        val afterPick = picked
        undo = null
        spaced = false
        picked = false
        if (letter && composes && (word.isNotEmpty() || startsWord())) {
            word += text
            editor.compose(word)
            return
        }
        // The space a suggestion brought goes before punctuation that hugs the word.
        if (afterPick && c != null && c in HUGGING && editor.textBefore(1) == " ") editor.removeBefore(1)
        end(text, correcting = c != null && c in HUGGING)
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
            word.isNotEmpty() -> {
                word = word.dropLast(1)
                if (word.isEmpty()) editor.commit("") else editor.compose(word)
            }
            else -> editor.delete()
        }
    }

    /** Replaces the word in progress with a suggestion. */
    fun pick(text: String) {
        reset()
        editor.commit("$text ")
        picked = true
    }

    private fun end(after: String, correcting: Boolean) {
        val typed = word
        word = ""
        val fix = if (typed.isNotEmpty() && correcting) correct(typed) else null
        if (fix != null && fix != typed) {
            editor.commit(fix + after)
            undo = Undo(typed, fix + after, after)
        } else {
            if (typed.isNotEmpty()) editor.finish()
            editor.commit(after)
        }
    }

    /** Letters added to something already there ("2nd", "example.com", "#tag") are typed as they are. */
    private fun startsWord(): Boolean {
        val before = editor.textBefore(1).lastOrNull() ?: return true
        return !before.isLetterOrDigit() && before !in "@#_/\\.'’&~$"
    }

    private companion object {
        const val HUGGING = ".,!?;:"
    }
}
