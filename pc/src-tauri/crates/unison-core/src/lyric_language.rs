//! Langue de paroles, parmi celles de l'app : proposer de traduire du français en français n'aurait pas de sens.
//! Android fait le même calcul (`LyricLanguage.kt`), avec les mêmes mots.
use crate::lyrics::LyricLine;

/// Petits mots très fréquents dans une langue, et rares dans les autres.
const WORDS: [(&str, &str); 4] = [
    ("en", "the and you my your of to is that with for what we are this but they just she was don be it"),
    ("fr", "je les est pas dans pour et qui une moi toi mon avec sans nous vous ai suis mais elle c j"),
    ("de", "ich und nicht der das ist ein mir dich mich wir sie auf mit für wie es bin so wenn"),
    ("it", "che non di sono è più della nel gli questo perché sei ho ci io anche cosa ti mi senza"),
];

/// La langue de `lines`, ou `None` si elle n'est pas sûre ou n'est pas une langue de l'app.
pub fn of(lines: &[LyricLine]) -> Option<&'static str> {
    let text = lines.iter().map(|l| l.text.to_lowercase()).collect::<Vec<_>>().join("\n");
    let words: Vec<&str> = text.split(|c: char| !c.is_alphabetic()).filter(|w| !w.is_empty()).collect();
    let mut scores = WORDS.map(|(language, list)| {
        let known: Vec<&str> = list.split(' ').collect();
        (words.iter().filter(|w| known.contains(w)).count(), language)
    });
    scores.sort_by(|a, b| b.0.cmp(&a.0));
    // Au moins un mot sur dix, et deux fois plus que dans toute autre langue.
    let [(best, language), (second, _), ..] = scores;
    (best >= 3 && best * 10 >= words.len() && best >= second * 2).then_some(language)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn guess(text: &str) -> Option<&'static str> {
        of(&text.split('/').map(|l| LyricLine::plain(0, l)).collect::<Vec<_>>())
    }

    #[test]
    fn the_languages_of_the_app_are_recognized() {
        assert_eq!(guess("I walk along the river with you/And the night is falling on my town/What are we waiting for"), Some("en"));
        assert_eq!(guess("Je marche avec toi dans la nuit/Et les rues sont à nous/J'ai rêvé d'une autre vie"), Some("fr"));
        assert_eq!(guess("Ich gehe mit dir durch die Nacht/Und der Regen ist nicht kalt/Wir sind frei"), Some("de"));
        assert_eq!(guess("Non so che cosa sei per me/Sono qui e ti aspetto/Questo è il mondo che ho"), Some("it"));
    }

    #[test]
    fn anything_else_is_unknown() {
        for text in ["Camino contigo por la noche/Y la ciudad duerme/Quiero bailar hasta mañana", "사랑해 너를/오늘 밤에/the night", "la la la/oh oh oh", ""] {
            assert_eq!(guess(text), None, "{text}");
        }
    }
}
