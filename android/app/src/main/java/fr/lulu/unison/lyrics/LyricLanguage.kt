package fr.lulu.unison.lyrics

/**
 * Langue de paroles, parmi celles de l'app : proposer de traduire du français en français n'aurait pas de sens.
 * L'app PC fait le même calcul (`lyric_language.rs`), avec les mêmes mots.
 */
object LyricLanguage {
    /** Petits mots très fréquents dans une langue, et rares dans les autres. */
    private val words = mapOf(
        "en" to "the and you my your of to is that with for what we are this but they just she was don be it",
        "fr" to "je les est pas dans pour et qui une moi toi mon avec sans nous vous ai suis mais elle c j",
        "de" to "ich und nicht der das ist ein mir dich mich wir sie auf mit für wie es bin so wenn",
        "it" to "che non di sono è più della nel gli questo perché sei ho ci io anche cosa ti mi senza",
    ).mapValues { it.value.split(' ').toSet() }

    private val notALetter = Regex("""\P{L}+""")

    /** La langue de [lines], ou null si elle n'est pas sûre ou n'est pas une langue de l'app. */
    fun of(lines: List<LyricLine>): String? {
        val sung = lines.flatMap { it.text.lowercase().split(notALetter) }.filter { it.isNotEmpty() }
        val (best, second) = words.map { (language, list) -> language to sung.count { it in list } }.sortedByDescending { it.second }
        // Au moins un mot sur dix, et deux fois plus que dans toute autre langue.
        return best.first.takeIf { best.second >= 3 && best.second * 10 >= sung.size && best.second >= second.second * 2 }
    }
}
