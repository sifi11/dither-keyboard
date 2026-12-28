# Notices

Dither Keyboard is MIT-licensed (see LICENSE). It includes the following.

- **Dither design system** (github.com/sifi11/dither-design), MIT. Includes **Geist** and **Geist Mono** by Vercel, SIL Open Font License 1.1.
- **English word list** (`app/src/main/assets/words_en.txt`) from the Android Open Source Project's LatinIME (`dictionaries/en_US_wordlist.combined.gz`), Apache License 2.0. Changed: cut to the 60,000 most common words and reformatted by `tools/build-words.py`.
- **Word lists of the language packs** (downloaded separately), from the same project (`dictionaries/ru`, `es`, `fr`, `de`, `pt_BR` and `it_wordlist.combined.gz`), Apache License 2.0. Changed: cut to the 65,000 most common words, mended and re-rated from Tatoeba's sentences, and reformatted by `tools/build-words.py`.
- **Language models of the language packs**, counted from **Tatoeba**'s sentences as the English one below is, CC BY 2.0 France.
- **English language model** (`app/src/main/assets/model_en.bin`), counted from the English sentences of **Tatoeba** (tatoeba.org) by its contributors, CC BY 2.0 France. Changed: reduced to how often words follow each other by `tools/build-model.py`; it holds no sentences.
- **AndroidX, Jetpack Compose, Kotlin and kotlinx.coroutines**, Apache License 2.0.
