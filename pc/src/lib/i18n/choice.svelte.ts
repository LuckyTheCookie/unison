import { invoke } from "@tauri-apps/api/core";
import { LANGUAGES, language, speak, systemLanguage, type Language } from "./index.ts";

const KEY = "language";

/** La langue choisie dans les paramètres, gardée d'un lancement à l'autre. Null : celle de l'ordinateur. */
class Choice {
  chosen = $state<Language | null>(null);
  /** La langue affichée. La mise en page se redessine quand elle change. */
  shown = $state<Language>("fr");

  constructor() {
    const saved = localStorage.getItem(KEY);
    if (saved && Object.hasOwn(LANGUAGES, saved)) this.chosen = saved as Language;
    this.apply();
  }

  set(l: Language | null) {
    this.chosen = l;
    if (l) localStorage.setItem(KEY, l); else localStorage.removeItem(KEY);
    this.apply();
    return this.tell();
  }

  private apply() {
    speak(this.chosen ?? systemLanguage());
    this.shown = language();
    document.documentElement.lang = this.shown;
  }

  /** La partie Rust en a besoin pour le menu de la zone de notification et pour YouTube Music. */
  tell = () => invoke<void>("set_language", { language: this.shown }).catch(() => {});
}

export const choice = new Choice();
