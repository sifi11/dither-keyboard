#!/usr/bin/env python3
"""Builds a language's word list from AOSP's (Apache License 2.0): app/src/main/assets/words_en.txt for
English, and build/languages/<language>/words.txt for the rest.

    tools/build-words.py [language] [sentences.tsv.bz2]

AOSP's other lists come from formal writing, so they lack everyday words, and have common misspellings.
Tatoeba's sentences (CC BY 2.0 France) mend both: words used there that a list doesn't have go in, and
words nobody there writes without their accents go out.

Each line is "word<TAB>frequency", sorted by the word's folded form (lower case, no accents), the
order typing/Dictionary.kt searches in. Frequency 0 marks words that are known, so they are never
corrected away, but never suggested either.
"""
import base64, collections, gzip, hashlib, math, re, sys, urllib.request

from languages import LANGUAGES, fold, sentences, words_file

language = sys.argv[1] if len(sys.argv) > 1 else "en"
about = LANGUAGES[language]
URL = ("https://android.googlesource.com/platform/packages/inputmethods/LatinIME/+/refs/heads/main/"
       f"dictionaries/{about['aosp']}_wordlist.combined.gz?format=TEXT")
SHA256 = about["sha256"]
OUT = words_file(language)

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
    if len(word) == 1 and word not in about["singles"]:
        continue
    offensive = fields.get("possibly_offensive") == "true"
    words[word] = ((about["singles"].get(word) if len(word) == 1 else None) or int(fields["f"]), offensive)

if language != "en":
    # Words that start a sentence have a capital whatever they are, so those are counted apart.
    said, starts = collections.Counter(), collections.Counter()
    for sentence in sentences(language, sys.argv[2] if len(sys.argv) > 2 else None):
        said.update(re.findall(r"(?<=[^\W_] )[^\W\d_]+(?:'[^\W\d_]+)*", sentence))
        if first := re.match(r"[^\W\d_]+(?:'[^\W\d_]+)*", sentence):
            starts[first[0].lower()] += 1
    spellings = collections.defaultdict(list)
    for word in words:
        spellings[fold(word)].append(word)
    wrong = {w for same in spellings.values() for w in same for t in same
             if w.lower() == fold(w) and w.lower() != t.lower() and said[t] >= 50 and said[w] < said[t] / 200}
    # How common a word is said to be against how often it is said, to rate the new ones by.
    fit = [(math.log(said[w]), f) for w, (f, _) in words.items() if said[w] >= 20]
    mx, my = sum(x for x, _ in fit) / len(fit), sum(y for _, y in fit) / len(fit)
    slope = sum((x - mx) * (y - my) for x, y in fit) / sum((x - mx) ** 2 for x, _ in fit)
    new = {}
    for w in {*said, *starts}:
        # Some hardly come up but at the start ("Привет!"). A name has its capital anywhere. So do German nouns, which are wanted.
        n = said[w] + (starts[w] if said[w.capitalize()] * 5 < starts[w] else 0)
        if n >= 15 and (w.islower() or language == "de" and w[1:].islower()) and 1 < len(w) <= 24 and fold(w) not in spellings:
            new[w] = n
    for word in wrong:
        del words[word]
    def rating(n):
        return max(1, min(255, round(my + slope * (math.log(n) - mx))))
    # Words the list has, but rates as rare as they are in formal writing ("привет").
    for word, (f, offensive) in words.items():
        n = said[word] + starts[word]
        if n >= 15 and word.islower() and len(word) > 1 and said[word.capitalize()] * 5 < n:
            words[word] = (max(f, rating(n)), offensive)
    for word, n in new.items():
        words[word] = (rating(n), False)
    print(len(wrong), "taken out, such as", *sorted(wrong, key=lambda w: -said[w])[:12])
    print(len(new), "put in, such as", *sorted(new, key=lambda w: -new[w])[:25])

top = sorted(words.items(), key=lambda item: -item[1][0])[:about["keep"]]
rows = sorted((fold(w), w, 0 if offensive else f) for w, (f, offensive) in top)
OUT.parent.mkdir(parents=True, exist_ok=True)
OUT.write_text("".join(f"{w}\t{f}\n" for _, w, f in rows))
print(len(rows), "words,", OUT.stat().st_size // 1024, "KB")
