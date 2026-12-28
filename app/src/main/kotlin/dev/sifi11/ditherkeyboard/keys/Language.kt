package dev.sifi11.ditherkeyboard.keys

/**
 * A language to type in. [code] names it in settings and files, [tag] is what speech recognition calls it.
 * [layouts] are the arrangements it can have, the usual one first.
 */
enum class Language(
    val code: String,
    val label: String,
    /** Its name in the language itself, for the space bar. */
    val ownName: String,
    val tag: String,
    val layouts: List<Arrangement>,
    /** The accented letters it uses, which come before others when a key is held. */
    val accents: String = "",
    /** What a word can start with before an apostrophe and still be two words ("l'arbre"), folded. */
    val elisions: Set<String> = emptySet(),
) {
    English("en", "English", "English", "en-US", Arrangement.plain),
    Russian("ru", "Russian", "Русский", "ru-RU", listOf(Arrangement.RUSSIAN)),
    Spanish("es", "Spanish", "Español", "es-ES", listOf(Arrangement.SPANISH) + Arrangement.plain, "áéíóúñü"),
    French(
        "fr", "French", "Français", "fr-FR", listOf(Arrangement.AZERTY, Arrangement.QWERTY, Arrangement.QWERTZ), "éèêëàâçîïôœùûü",
        setOf("l", "d", "j", "m", "t", "s", "n", "c", "qu", "jusqu", "lorsqu", "puisqu", "quoiqu"),
    ),
    German("de", "German", "Deutsch", "de-DE", listOf(Arrangement.GERMAN, Arrangement.QWERTZ, Arrangement.QWERTY, Arrangement.AZERTY), "äöüß"),
    Portuguese("pt", "Portuguese (Brazil)", "Português", "pt-BR", Arrangement.plain, "ãáâàçéêíõóôúü"),
    Italian(
        "it", "Italian", "Italiano", "it-IT", Arrangement.plain, "àèéìòù",
        setOf(
            "l", "un", "d", "c", "s", "m", "t", "v", "n", "gl", "dell", "nell", "all", "dall", "sull", "coll", "quell", "quest", "bell", "sant", "tutt", "mezz",
            "dov", "com", "cos", "anch", "senz", "nient", "quand",
        ),
    );

    /** Passwords and addresses can be typed in it. */
    val latin get() = this != Russian

    companion object {
        fun of(code: String) = entries.firstOrNull { it.code == code }
    }
}
