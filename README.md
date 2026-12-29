<h1 align="center">Dither Keyboard</h1>

<p align="center">
  A flat, pixelated Android keyboard with no internet access.<br>
  Built on the <a href="https://github.com/sifi11/dither-design">Dither design system</a>, as a companion to <a href="https://github.com/sifi11/dither-launcher">Dither Launcher</a>.
</p>

<table>
<tr>
<td><img src="docs/images/typing.png" alt="Autocorrect offering The for Teh"></td>
<td><img src="docs/images/swipe.png" alt="Swiping a word, with a trail that breaks up into pixels"></td>
<td><img src="docs/images/terminal.png" alt="The terminal row: Esc, Tab, Ctrl, Alt and arrows"></td>
<td><img src="docs/images/emoji.png" alt="The emoji page"></td>
<td><img src="docs/images/light.png" alt="Moss in light mode, with a number row"></td>
</tr>
</table>

## What it does

| | |
|---|---|
| **Private** | The app has no internet access, so it can't send what you type anywhere. The only Android permission it asks for is the microphone, for voice typing, and only once you turn that on. CI fails if any other permission is added to its manifest. It stores its settings, recent emoji, words you put back after a correction, words you add to its dictionary, and what it learns from your typing and swiping, all in its own storage, which other apps can't read and Android doesn't back up. *Forget what it learned* clears all but the settings and the words you added. |
| **Dither** | The launcher's fifteen palettes and modes (auto, light, soft, white, dark, black). Keys square off under your finger, unless you turn on *Settings → Look → Keep keys round*, and dissolve in 8×8 Bayer order when you let go. Icons sit on the launcher's 12×12 pixel grid. |
| **Suggestions** | Completions, autocorrect and the next word, from 60,000 words or more in each language and which of them follow which, worked out on the phone. It weighs the words before and where on each key you touched, and splits words run together. Backspace right after a correction takes it back, and that word is left alone from then on. Off in password, email, address and terminal fields, and where an app asks for none, except in the Google app, whose search box gets them anyway. Put the cursor in a word you already typed, or at either end of it, and the strip offers what to replace it with. The grid button brings the tools back. |
| **Swipe typing** | Slide from letter to letter to type a word. The trail breaks up into 8×8 Bayer pixels behind your finger, and the keys it crosses dissolve after it. Spaces go in by themselves, the strip offers what else it could have been, and backspace takes the whole word back. It goes by the whole sentence so far, so *They drank a bottle of the* makes a swipe between "wine" and "wind" *wine*. It also learns how you swipe: where your finger really passes for each letter, and the shapes you give the words you swipe most. Works in the fields that have suggestions. Turn it off in *Settings → Typing → Swipe typing*. |
| **Learns** | It picks up your words, names and phrases as you type: a new word is yours the second time you use it. Hold a suggestion to forget it. Nothing is learned from password fields, or where an app asks for that, as private browser tabs do. Turn it off in *Settings → Your words → Learn from your typing*. Each language learns its own words. Of your swipes it keeps only averages, never a swipe itself, and it learns nothing from one you take back. |
| **Your dictionary** | Add words of your own in *Settings → Your words*. They count in every language. They are suggested, can be swiped, and are never corrected, from the first time. |
| **Terminal row** | Esc, Tab, Ctrl, Alt and repeating arrows. It shows by itself in terminals, except in Dither Launcher, whose terminal has its own. Or set it to always or never. |
| **One look** | With Dither Launcher installed, the keyboard wears its palette, mode and dithering, and follows when they change, even from `dither theme` in Ubuntu. Changing the look here changes the launcher too. Turn off *Match Dither Launcher* to give the keyboard its own. |
| **Ask Dither** | Select text and tap **Ask Dither** to start a task with it. You stay where you are: the strip shows the agent working, then **Insert** types its answer over the selection. Tap *Working…* to open the task in the launcher instead. |
| **Updates** | *Settings → About* checks for a new version, downloads it and installs it. Dither Launcher does the work, so the keyboard still has no internet access. Without the launcher, it opens the latest release in your browser. |
| **Quick hands** | Hold a key for accents, symbols and digits. Drag the space bar to move the cursor. Double-tap Shift for caps lock. Two spaces make a full stop. Sentences start with a capital, even in apps that don't ask the keyboard for one. |
| **Voice typing** | Turn on *Settings → Typing → Voice typing* and a mic takes the hide button's place. Tap it and talk: the words show in the field as you say them, and tapping the mic again or typing a key finishes. It listens in the language the keyboard is in, with Android's own speech recognition, so no other app is needed. It picks the recognizer that runs on the phone where there is one, and asks any other to work offline; what you say goes to that speech service, never through the keyboard to the internet. Password fields keep the hide button. |
| **Languages** | English, Russian, Spanish, French, German, Portuguese (Brazil) and Italian. Turn them on in *Settings → Languages*. With more than one, a globe takes the emoji key's place: tap it for the next language, hold it for the list. Hold the comma for emoji. English is built in; the others type at once, and get suggestions, autocorrect and swipe from a download of 1.5 to 2.5 MB. Dither Launcher fetches that, or your browser does and you pick the file, as the keyboard has no internet access. Passwords, email and web addresses, and terminals open in Latin letters. |
| **Layouts** | QWERTY, QWERTZ and AZERTY, ЙЦУКЕН for Russian, an **ñ** key for Spanish and **ä ö ü** keys for German, each language with its own, an optional number row, and three key heights. The comma can sit next to the full stop instead of left of the space bar. |

## Install

Download the APK from [Releases](../../releases), install it, open **Dither Keyboard**, and follow the card at the top: turn it on in Android's settings, then choose it.

Requires Android 10 or newer.

## How it works

```
app/src/main/kotlin/dev/sifi11/ditherkeyboard/
  keys/     layouts, key geometry and emoji, in plain Kotlin
  launcher/ the connection to Dither Launcher
  typing/   the word in progress, the dictionary search, the language model, what the user's own typing adds, and autocorrect, in plain Kotlin
  ime/      the input method service, and what each text field asks for
  ui/       the keys, strip, emoji page and settings, in Compose with Dither
  data/     settings, and the file of what was learned
tools/      build-words.py: makes a language's word list, from AOSP's
            build-model.py: makes its model, from Tatoeba's sentences
            build-packs.py: makes the language packs with those, and the checksums the app knows them by
```

- **Touch**: one gesture handler covers all the keys, so overlapping taps stay in order and a touch between keys goes to the nearest. Each key still has its own label for screen readers.
- **Autocorrect**: a weighted edit distance finds the words near what was typed, and how likely each is after the two words before picks among them. Neighbouring keys cost less the closer the touch was to them; swapped letters, doubled letters and missing apostrophes cost less than unrelated letters. A real word is only replaced by one that fits far better. The word list is sorted, so the search reuses work between words that share a beginning and skips runs that can't match.
- **Swipes**: `Swiper.kt` compares the finger's path with the straight lines between each word's letters, letting one run a little ahead of the other, and the words before weigh in as they do for autocorrect. So does which words come up in the same sentence, from the same counts of Tatoeba's, for up to 16 words back. A swipe right along a word's letters is that word, whatever the sentence. `Habits.kt` learns from each swipe once its word is left alone, and twice as much from one picked off the strip: how far from each letter the finger passes, for each layout and way up of the phone, and the average shape of each word from its third swipe on. The straight lines always count too, so nothing learned can put a word out of reach. `Trail.kt` keeps how much ink is in each dither cell and draws the cells where it beats the Bayer threshold.
- **Next words**: counts of one, two and three words in a row, from Tatoeba's sentences. What the user types is counted the same way, in `Personal.kt`, and weighs more the more there is of it.
- **Dither Launcher**: the two talk through a content provider in the launcher, `dev.sifi11.ditherlauncher.link`, which needs no permission. `LauncherLink.kt` lists its calls. Only the look, text you select and ask about, and the progress of updates cross it. With a launcher too old to have it, the keyboard uses its own look, and *Ask Dither* opens the launcher.

## Build

```sh
./gradlew :app:assembleDebug            # JDK 17 and the Android SDK (platform 36)
./gradlew :app:testDebugUnitTest        # layouts, dictionary and typing
./gradlew :app:connectedDebugAndroidTest   # turns the keyboard on in an emulator and types on it
```

The Dither library comes from JitPack, pinned to the same commit as Dither Launcher.

Release builds are signed the way the launcher's are: set `DITHER_KEYSTORE` (a PKCS#12 file) and `DITHER_KEYSTORE_PASSWORD`. Pushing a `v*` tag builds and publishes a release once the repository has the `DITHER_KEYSTORE_B64` and `DITHER_KEYSTORE_PASSWORD` secrets.

## Limits

- Suggestions come from one language at a time, the one the keyboard is in.
- No clipboard history or one-handed mode.
- Voice typing needs a speech recognizer on the phone, such as the Google app or Android System Intelligence, which most phones have. Its languages are the recognizer's.
- Matching the launcher's look, answers in the strip, and in-app updates need Dither Launcher 0.10.0 or newer.

## Licence

MIT, see [LICENSE](LICENSE). Bundled components keep their own licences, listed in [NOTICE.md](NOTICE.md).
