#!/usr/bin/env python3
"""Builds a language's model, which says how likely each word is after the ones before it:
app/src/main/assets/model_en.bin for English, and build/languages/<language>/model.bin for the rest.

    tools/build-model.py [language] [sentences.tsv.bz2]

Counts one, two and three words in a row in Tatoeba's sentences (CC BY 2.0 France), and smooths them
by absolute discounting. Only counts are kept; no sentence can be read back out. Run it after
build-words.py: words are numbered by their line in its word list. typing/LanguageModel.kt reads
the result, big-endian:

    int magic, words, pairs, contexts, triples
    byte[words]       how rare each word is on its own
    byte[words + 1]   what is left for the shorter context, after each word; the last is a sentence's start
    int[words + 2]    where each word's followers start in the next two
    short[pairs], byte[pairs]        followers in order, and how unlikely each is
    int[contexts], byte[contexts], int[contexts + 1]   the same for two words, as first * 65536 + second
    short[triples], byte[triples]
    int together
    short[words]                     how many words after this one in the list it goes together with
    short[together], byte[together]  those in order, and how much likelier one makes the other in its sentence

Every probability p is stored as -ln(p) * 14, so 0 is certain. How much likelier words make each other
is stored as ln(times) * 28. Older packs end at the triples.
"""
import array, collections, math, re, struct, sys

from languages import fold, model_file, sentences, words_file

language = sys.argv[1] if len(sys.argv) > 1 else "en"
WORDS = words_file(language)
OUT = model_file(language)
MAGIC = 0x444B4C31
SCALE = 14
UNKNOWN = 65535
PAIRS_FROM, TRIPLES_FROM = 2, 4
# Words that go together: how many pairs to keep, how far apart they may be, and how many times one is
# taken to have come up by chance, so that rare words don't seem to belong together after a sentence or two.
# Twice as many pairs guess hardly any more swipes right.
TOGETHER, APART, CHANCE = 100_000, 16, 3
TOGETHER_SCALE = 28
TOKEN = re.compile(r"[^\W\d_]+(?:'[^\W\d_]+)*|\d+|[.!?]+")


def quantise(p):
    return max(0, min(255, round(-math.log(max(p, 1e-9)) * SCALE)))


words, rated = [], []
for line in WORDS.read_text().splitlines():
    word, frequency = line.split("\t")
    words.append(word)
    rated.append(int(frequency))
V = len(words)
START = V
exact = {w: i for i, w in enumerate(words)}
common = {}
for i, w in enumerate(words):
    f = fold(w)
    if f not in common or rated[i] > rated[common[f]]:
        common[f] = i


def number(token, first):
    if not first and token in exact:
        return exact[token]
    return common.get(fold(token), UNKNOWN)


# Every sentence as START, words..., in one long array.
known = {True: {}, False: {}}
text = array.array("H")
for sentence in sentences(language, sys.argv[2] if len(sys.argv) > 2 else None):
    first = True
    for token in TOKEN.findall(sentence):
        if token[0] in ".!?":
            first = True
            continue
        if first:
            text.append(START)
        seen = known[first]
        w = seen.get(token)
        if w is None:
            w = seen[token] = number(token, first)
        text.append(w)
        first = False
print(len(text), "words read")

single = collections.Counter(text)
total = sum(n for w, n in single.items() if w < V)

# The word list's ratings are logarithmic. Fit them to the counts, then use both: the list knows
# rare words, and the sentences know how people talk.
fit = [(rated[w], math.log(n / total)) for w, n in single.items() if w < V and n >= 20 and words[w].islower() and rated[w]]
mx, my = sum(x for x, _ in fit) / len(fit), sum(y for _, y in fit) / len(fit)
slope = sum((x - mx) * (y - my) for x, y in fit) / sum((x - mx) ** 2 for x, _ in fit)
listed = [math.exp(my + slope * (r - mx)) if r else 1e-8 for r in rated]
scale = sum(listed)
listed = [p / scale for p in listed]

# Tatoeba's sentences are about Tom and Mary, in Boston, speaking French. Names count only as often as
# the word list says they come up.
weight = [1.0] * (V + 1)
for w, n in single.items():
    if w < V and words[w][0].isupper() and not re.match(r"I('|$)", words[w]):
        weight[w] = min(1.0, 3 * listed[w] / (n / total))
alone = [0.5 * listed[w] + 0.5 * single[w] * weight[w] / total for w in range(V)]
scale = sum(alone)
alone = [p / scale for p in alone]

pairs = collections.Counter()
after = collections.Counter()
for a, b in zip(text, text[1:]):
    if b < V and a != UNKNOWN:
        pairs[a << 16 | b] += 1
for key, n in pairs.items():
    after[key >> 16] += n * weight[key & 65535]
frequent = {k for k, n in pairs.items() if n >= 8}
triples = collections.Counter()
for a, b, c in zip(text, text[1:], text[2:]):
    if c < V and b != START and (a << 16 | b) in frequent:
        triples[(a << 16 | b) << 16 | c] += 1
print(len(pairs), "pairs,", len(triples), "triples")


def smooth(counts, least, lower, totals):
    """{context: ({word: p}, what is left for the shorter context)}, by absolute discounting."""
    grouped = collections.defaultdict(dict)
    for key, n in counts.items():
        if n >= least and rated[key & 65535]:
            grouped[key >> 16][key & 65535] = n * weight[key & 65535]
    out = {}
    for context, nexts in grouped.items():
        sure = {w: max(n - 0.75, 0) / totals[context] for w, n in nexts.items()}
        left = max(1 - sum(sure.values()), 1e-4)
        out[context] = ({w: p + left * lower(context, w) for w, p in sure.items() if p > 0}, left)
    return out


two = smooth(pairs, PAIRS_FROM, lambda _, w: alone[w], after)
nothing = ({}, 1.0)


def pair(a, w):
    nexts, left = two.get(a, nothing)
    return nexts.get(w) or left * alone[w]


after_two = collections.Counter()
for key, n in triples.items():
    after_two[key >> 16] += n * weight[key & 65535]
three = smooth(triples, TRIPLES_FROM, lambda context, w: pair(context & 65535, w), after_two)
# A third word that hardly changes anything isn't worth its bytes.
for context in list(three):
    nexts, left = three[context]
    nexts = {w: p for w, p in nexts.items() if abs(math.log(p / (left * pair(context & 65535, w)))) > 0.4}
    if nexts:
        three[context] = (nexts, left)
    else:
        del three[context]

starts, follow, chance = [0], array.array("H"), bytearray()
for a in range(V + 1):
    nexts = two.get(a, nothing)[0]
    for w in sorted(nexts):
        follow.append(w)
        chance.append(quantise(nexts[w]))
    starts.append(len(follow))
contexts = sorted(three)
starts3, follow3, chance3 = [0], array.array("H"), bytearray()
for context in contexts:
    nexts = three[context][0]
    for w in sorted(nexts):
        follow3.append(w)
        chance3.append(quantise(nexts[w]))
    starts3.append(len(follow3))

# Which words come up in the same sentence, wherever they are in it.
together, sharing = collections.Counter(), collections.Counter()
long = 0


def share(sentence):
    """Counts the words of one sentence, if it has more than the pairs and triples cover."""
    global long
    if len(sentence) < 4:
        return
    long += 1
    # Tatoeba's favorite names say nothing about what the user writes.
    here = [w for w in dict.fromkeys(sentence) if w != UNKNOWN and rated[w] and weight[w] > 0.5]
    sharing.update(here)
    for i, w in enumerate(here):
        together.update([w << 16 | o if w < o else o << 16 | w for o in here[i + 1:i + APART]])


sentence = []
for w in text:
    if w == START:
        share(sentence)
        sentence = []
    else:
        sentence.append(w)
share(sentence)
# Only words near enough count, so there are fewer pairs than there would be of all in a sentence.
reach = sum(together.values()) / (sum(sharing.values()) ** 2 / long / 2)
bonds = []
for key, n in together.items():
    if n >= 2:
        likelier = math.log((n + CHANCE) / (sharing[key >> 16] * sharing[key & 65535] / long * reach + CHANCE))
        if likelier > 0:
            bonds.append((n * likelier, key, likelier))
bonds = sorted((key, likelier) for _, key, likelier in sorted(bonds, reverse=True)[:TOGETHER])
partners = collections.Counter(key >> 16 for key, _ in bonds)


def big(kind, values):
    return struct.pack(f">{len(values)}{kind}", *values)


OUT.write_bytes(b"".join([
    big("I", [MAGIC, V, len(follow), len(contexts), len(follow3)]),
    bytes(quantise(p) for p in alone),
    bytes(quantise(two.get(a, nothing)[1]) for a in range(V + 1)),
    big("I", starts), big("H", follow), bytes(chance),
    big("I", contexts), bytes(quantise(three[c][1]) for c in contexts), big("I", starts3), big("H", follow3), bytes(chance3),
    big("I", [len(bonds)]), big("H", [partners[w] for w in range(V)]),
    big("H", [key & 65535 for key, _ in bonds]), bytes(min(255, round(likelier * TOGETHER_SCALE)) for _, likelier in bonds),
]))
print(len(follow), "pairs,", len(contexts), "contexts,", len(follow3), "triples,", OUT.stat().st_size // 1024, "KB")
