# Dither Keyboard

An Android keyboard that works out everything it offers on the phone, with no internet access of its own.

## Language

### Languages

**Language**:
A language the user types in. It has nothing to do with the language the settings are written in, which is English.
_Avoid_: Locale, subtype

**Current language**:
The one language the keys, suggestions and corrections are for right now.
_Avoid_: Active language, selected language

**Layout**:
Which letters the keys hold and where, such as QWERTY. A language can have more than one.

**Language pack**:
The download that gives a language its suggestions, corrections, swipe typing and next words. The layout works without it, and English's is built in.
_Avoid_: Dictionary, model

### The user's words

**Added word**:
A word the user put in their dictionary by hand. It counts in every language.
_Avoid_: Custom word

**Learned word**:
A word picked up from the user's typing. It belongs to the language it was typed in.

**Kept word**:
A word the user put back after a correction, so it is left alone from then on. It belongs to the language it was typed in.
_Avoid_: Ignored word

### Swiping

**Aim**:
Where the user's finger really passes for each letter, as opposed to the middle of its key. It helps with every word, even one never swiped before.
_Avoid_: Offset, calibration

**Shape**:
How the user draws one particular word. It belongs to that word, and is forgotten with it.
_Avoid_: Gesture, template

**Sentence so far**:
The words before the cursor in the sentence being written. It has no words from earlier sentences, or from after the cursor.
_Avoid_: Context, history
