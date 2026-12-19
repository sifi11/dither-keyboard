<h1 align="center">Dither Keyboard</h1>

<p align="center">
  A flat, pixelated Android keyboard with no internet access.<br>
  Built on the <a href="https://github.com/sifi11/dither-design">Dither design system</a>, as a companion to <a href="https://github.com/sifi11/dither-launcher">Dither Launcher</a>.
</p>

<table>
<tr>
<td><img src="docs/images/typing.png" alt="Autocorrect offering The for Teh"></td>
<td><img src="docs/images/terminal.png" alt="The terminal row: Esc, Tab, Ctrl, Alt and arrows"></td>
<td><img src="docs/images/emoji.png" alt="The emoji page"></td>
<td><img src="docs/images/light.png" alt="Moss in light mode, with a number row"></td>
</tr>
</table>

## What it does

| | |
|---|---|
| **Private** | The app asks for no Android permissions, including internet, so it can't send what you type anywhere. CI fails if one is added to its manifest. It stores only its settings, recent emoji, and words you put back after a correction. *Forget what it learned* clears the last two. |
| **Dither** | The launcher's six palettes and modes (auto, light, soft, white, dark, black). Keys square off under your finger and dissolve in 8×8 Bayer order when you let go. Icons sit on the launcher's 12×12 pixel grid. |
| **Suggestions** | Completions and autocorrect from 60,000 English words, worked out on the phone. Backspace right after a correction takes it back, and that word is left alone from then on. Off in password, email, address and terminal fields. |
| **Terminal row** | Esc, Tab, Ctrl, Alt and repeating arrows. It shows by itself in terminals, except in Dither Launcher, whose terminal has its own. Or set it to always or never. |
| **Ask Dither** | With Dither Launcher installed, select text and tap **Ask Dither** to start a task with it. |
| **Quick hands** | Hold a key for accents, symbols and digits. Drag the space bar to move the cursor. Double-tap Shift for caps lock. Two spaces make a full stop. |
| **Layouts** | QWERTY, QWERTZ and AZERTY, an optional number row, and three key heights. |

## Install

Each [CI run](../../actions/workflows/ci.yml) on `main` has a debug APK under *Artifacts* (you need to be signed in to GitHub). Install it, open **Dither Keyboard**, and follow the card at the top: turn it on in Android's settings, then choose it.

Requires Android 10 or newer.

## How it works

```
app/src/main/kotlin/dev/sifi11/ditherkeyboard/
  keys/     layouts, key geometry and emoji, in plain Kotlin
  typing/   the word in progress, the dictionary search and autocorrect, in plain Kotlin
  ime/      the input method service, and what each text field asks for
  ui/       the keys, strip, emoji page and settings, in Compose with Dither
  data/     settings
tools/      build-words.py: makes words_en.txt from AOSP's word list
```

- **Touch**: one gesture handler covers all the keys, so overlapping taps stay in order and a touch between keys goes to the nearest. Each key still has its own label for screen readers.
- **Autocorrect**: a weighted edit distance. Neighbouring keys, swapped letters, doubled letters and missing apostrophes cost less than unrelated letters. The word list is sorted, so the search reuses work between words that share a beginning and skips runs that can't match.

## Build

```sh
./gradlew :app:assembleDebug            # JDK 17 and the Android SDK (platform 36)
./gradlew :app:testDebugUnitTest        # layouts, dictionary and typing
./gradlew :app:connectedDebugAndroidTest   # turns the keyboard on in an emulator and types on it
```

The Dither library comes from JitPack, pinned to the same commit as Dither Launcher.

Release builds are signed the way the launcher's are: set `DITHER_KEYSTORE` (a PKCS#12 file) and `DITHER_KEYSTORE_PASSWORD`. Pushing a `v*` tag builds and publishes a release once the repository has the `DITHER_KEYSTORE_B64` and `DITHER_KEYSTORE_PASSWORD` secrets.

## Limits

- Suggestions and autocorrect are English only, whichever layout you pick. Turn them off to type other languages.
- No swipe typing, voice input, clipboard history or one-handed mode.
- It has its own theme settings; changing the launcher's look doesn't change the keyboard's.

## Licence

MIT, see [LICENSE](LICENSE). Bundled components keep their own licences, listed in [NOTICE.md](NOTICE.md).
