#!/usr/bin/env python3
"""Builds app/src/main/assets/words_en.txt from AOSP's English word list (Apache License 2.0).

Each line is "word<TAB>frequency", sorted by the word's folded form (lower case, no accents), the
order typing/Dictionary.kt searches in. Frequency 0 marks words that are known, so they are never
corrected away, but never suggested either.
"""
import base64, gzip, hashlib, pathlib, re, unicodedata, urllib.request

URL = ("https://android.googlesource.com/platform/packages/inputmethods/LatinIME/+/refs/heads/main/"
       "dictionaries/en_US_wordlist.combined.gz?format=TEXT")
SHA256 = "0f78dd455b532be169a23f233227b811fabced4b5bd7fc9c40cc05839793bcbd"
KEEP = 60000
OUT = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets/words_en.txt"


def fold(word):
    return "".join(c for c in unicodedata.normalize("NFD", word.lower()) if not unicodedata.combining(c))


data = base64.b64decode(urllib.request.urlopen(URL).read())
digest = hashlib.sha256(data).hexdigest()
if digest != SHA256:
    raise SystemExit(f"The word list changed: expected {SHA256}, got {digest}")

words = {}
for line in gzip.decompress(data).decode().splitlines():
    fields = dict(f.split("=", 1) for f in line.strip().split(",") if "=" in f)
    word = fields.get("word")
    if not word or fields.get("not_a_word") == "true":
        continue
    if not re.fullmatch(r"[^\W\d_]+('[^\W\d_]+)*", word) or len(word) > 24:
        continue
    # Stray single letters would win over "I" and "a".
    if len(word) == 1 and word not in ("a", "I"):
        continue
    offensive = fields.get("possibly_offensive") == "true"
    words[word] = (int(fields["f"]), offensive)

top = sorted(words.items(), key=lambda item: -item[1][0])[:KEEP]
rows = sorted((fold(w), w, 0 if offensive else f) for w, (f, offensive) in top)
OUT.parent.mkdir(parents=True, exist_ok=True)
OUT.write_text("".join(f"{w}\t{f}\n" for _, w, f in rows))
print(len(rows), "words,", OUT.stat().st_size // 1024, "KB")
