"""What the build scripts know about each language. English is built into the app; the rest are packs."""
import bz2, pathlib, tempfile, unicodedata, urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app/src/main/assets"
PACKS = ROOT / "packs"

# aosp: the word list's name in LatinIME. sha256: of that file. tatoeba: the language's code there.
# keep: how many words, which have to fit in 16 bits with some to spare.
# singles: the words of one letter, and how common each is if the list has that wrong.
LANGUAGES = {
    "en": dict(aosp="en_US", sha256="0f78dd455b532be169a23f233227b811fabced4b5bd7fc9c40cc05839793bcbd", tatoeba="eng", keep=60000,
               singles={"a": None, "I": None}),
    "ru": dict(aosp="ru", sha256="8ef73a234018d23f5ca9ccc6cb65adecfd5667e87a8b6c6f1ed13ab86abad16e", tatoeba="rus", keep=65000,
               singles={"а": 186, "в": 217, "и": 213, "к": 189, "о": 179, "с": 200, "у": 175, "я": 190}),
    "es": dict(aosp="es", sha256="889ad52bce2933e2a30a0560b8d5a76f5334500e776a7db7c7cb3e9e79fc2652", tatoeba="spa", keep=65000,
               singles={"y": None, "a": None, "o": None, "e": None, "u": None}),
    "fr": dict(aosp="fr", sha256="cc917a0a81acab0ea12089c2fb06b5c6be98c75f23a7605bfdbbeb698abfd65e", tatoeba="fra", keep=65000,
               singles={"à": None, "a": None, "y": None}),
    "de": dict(aosp="de", sha256="07ae553cd55f9901412065bad7617379908ed5f2a701d226ffde85a9b8ffd5c0", tatoeba="deu", keep=65000, singles={}),
    "pt": dict(aosp="pt_BR", sha256="f9b7c2f610eacebc782c7d24e64d8ad2620b449defbac326507dfb5702c6c48b", tatoeba="por", keep=65000,
               singles={"e": None, "a": None, "o": None, "à": 170, "é": 200}),
    "it": dict(aosp="it", sha256="4ac1fa3b112130416843f5abc2a61fdbd2395a41fb6a719790cd7c45934218ec", tatoeba="ita", keep=65000,
               singles={"e": None, "a": None, "è": None, "i": None, "o": None}),
}


def words_file(language):
    return ASSETS / "words_en.txt" if language == "en" else ROOT / f"build/languages/{language}/words.txt"


def model_file(language):
    return ASSETS / "model_en.bin" if language == "en" else ROOT / f"build/languages/{language}/model.bin"


def sentences(language, source=None):
    """Tatoeba's sentences in a language, from the file [source] or else downloaded."""
    code = LANGUAGES[language]["tatoeba"]
    source = pathlib.Path(source or pathlib.Path(tempfile.gettempdir()) / f"{code}_sentences.tsv.bz2")
    if not source.exists():
        urllib.request.urlretrieve(f"https://downloads.tatoeba.org/exports/per_language/{code}/{code}_sentences.tsv.bz2", source)
    for line in bz2.open(source, "rt", encoding="utf-8"):
        yield line.rstrip("\n").split("\t", 2)[2].replace("’", "'")


def fold(word):
    """The same as Dictionary.fold in the app: lower case without accents, but "й" is a letter of its own."""
    word = word.lower().replace("ß", "ss").replace("œ", "oe").replace("æ", "ae")
    bare = unicodedata.normalize("NFD", word).replace("и\u0306", "й")
    return "".join(c for c in bare if not unicodedata.combining(c))
