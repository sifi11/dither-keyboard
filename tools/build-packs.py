#!/usr/bin/env python3
"""Builds the language packs into packs/, and app/src/main/assets/packs.tsv, which the app checks them against.

    tools/build-packs.py [folder with Tatoeba's sentences]

A pack is a zip of words.txt and model.bin, as build-words.py and build-model.py make them. Tatoeba
grows every week, so building again gives other packs, with other checksums. To publish new ones, raise
RELEASE in Packs.kt and upload them to a pre-release of that name. It has to be a pre-release: Dither
Launcher updates the keyboard from the latest full one.
"""
import concurrent.futures, hashlib, pathlib, subprocess, sys, zipfile

from languages import ASSETS, LANGUAGES, PACKS, model_file, words_file

tools = pathlib.Path(__file__).resolve().parent
sentences = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else None
PACKS.mkdir(exist_ok=True)


def build(language):
    """Builds one language's pack, and returns its line in packs.tsv."""
    tatoeba = LANGUAGES[language]["tatoeba"]
    source = [sentences / f"{tatoeba}_sentences.tsv.bz2"] if sentences else []
    subprocess.run([sys.executable, tools / "build-words.py", language, *source], check=True)
    subprocess.run([sys.executable, tools / "build-model.py", language, *source], check=True)
    pack = PACKS / f"{language}.ditherpack"
    with zipfile.ZipFile(pack, "w") as out:
        for name, file in (("words.txt", words_file(language)), ("model.bin", model_file(language))):
            # A fixed date, so the same contents make the same file.
            entry = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))
            entry.compress_type = zipfile.ZIP_DEFLATED
            out.writestr(entry, file.read_bytes(), compresslevel=9)
    data = pack.read_bytes()
    return f"{language}\t{len(data)}\t{hashlib.sha256(data).hexdigest()}\n"


# A few at a time: each holds millions of words in memory.
with concurrent.futures.ThreadPoolExecutor(3) as pool:
    rows = list(pool.map(build, [language for language in LANGUAGES if language != "en"]))
(ASSETS / "packs.tsv").write_text("".join(rows))
print("".join(rows))
