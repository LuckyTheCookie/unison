import { defineShapes } from "./shapes";

const KEY = "material3";

/** L'habillage choisi dans les paramètres, gardé d'un lancement à l'autre. Désactivé : l'app garde son allure d'origine. */
class Look {
  material = $state(localStorage.getItem(KEY) === "1");
  /** Faux tant que personne n'a répondu, ni à l'annonce ni dans les paramètres : l'annonce s'affiche alors au lancement. */
  chosen = $state(localStorage.getItem(KEY) !== null);

  constructor() {
    this.apply();
  }

  set(on: boolean) {
    this.material = on;
    this.chosen = true;
    localStorage.setItem(KEY, on ? "1" : "0");
    this.apply();
  }

  /** Tout le style Material est écrit sous cette classe. */
  private apply() {
    document.documentElement.classList.toggle("m3", this.material);
    if (this.material) defineShapes(document.documentElement.style);
  }
}

export const look = new Look();
