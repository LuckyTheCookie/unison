//! Langue de la partie Rust. L'interface choisit (`src/lib/i18n`) et l'annonce ici ; les messages d'erreur, eux, restent
//! en français et c'est l'interface qui les traduit.
use std::sync::{Mutex, OnceLock};
use tauri::menu::MenuItem;

pub struct Words {
    pub show: &'static str,
    pub toggle: &'static str,
    pub previous: &'static str,
    pub next: &'static str,
    pub quit: &'static str,
    pub listen_on_youtube: &'static str,
}

const FR: Words = Words { show: "Afficher Unison", toggle: "Lecture / Pause", previous: "Précédent", next: "Suivant", quit: "Quitter", listen_on_youtube: "Écouter sur YouTube Music" };
const EN: Words = Words { show: "Show Unison", toggle: "Play / Pause", previous: "Previous", next: "Next", quit: "Quit", listen_on_youtube: "Listen on YouTube Music" };
const DE: Words = Words { show: "Unison anzeigen", toggle: "Wiedergabe / Pause", previous: "Zurück", next: "Weiter", quit: "Beenden", listen_on_youtube: "Auf YouTube Music hören" };
const IT: Words = Words { show: "Mostra Unison", toggle: "Riproduci / Pausa", previous: "Precedente", next: "Successivo", quit: "Esci", listen_on_youtube: "Ascolta su YouTube Music" };

static CURRENT: Mutex<&Words> = Mutex::new(&FR);

pub fn words() -> &'static Words {
    *CURRENT.lock().unwrap()
}

/// Change la langue, et renomme les entrées du menu s'il est déjà là.
pub fn set(language: &str) {
    let words = match language {
        "fr" => &FR,
        "de" => &DE,
        "it" => &IT,
        _ => &EN,
    };
    let before = std::mem::replace(&mut *CURRENT.lock().unwrap(), words);
    if before.show != words.show {
        rename_tray();
    }
}

/// Un code de langue court, seul format envoyé à YouTube.
pub fn valid(language: &str) -> bool {
    language.len() == 2 && language.bytes().all(|b| b.is_ascii_lowercase())
}

/// Les entrées du menu de la zone de notification, à renommer quand la langue change.
pub struct TrayMenu {
    pub show: MenuItem<tauri::Wry>,
    pub toggle: MenuItem<tauri::Wry>,
    pub previous: MenuItem<tauri::Wry>,
    pub next: MenuItem<tauri::Wry>,
    pub quit: MenuItem<tauri::Wry>,
}

pub static TRAY: OnceLock<TrayMenu> = OnceLock::new();

fn rename_tray() {
    let (Some(m), w) = (TRAY.get(), words()) else { return };
    for (item, text) in [(&m.show, w.show), (&m.toggle, w.toggle), (&m.previous, w.previous), (&m.next, w.next), (&m.quit, w.quit)] {
        let _ = item.set_text(text);
    }
}

#[cfg(test)]
mod tests {
    #[test]
    fn only_short_codes_reach_youtube() {
        assert!(super::valid("fr") && super::valid("en"));
        for bad in ["", "f", "FR", "fr-FR", "é"] {
            assert!(!super::valid(bad), "{bad}");
        }
    }
}
