/**
 * Textes de l'app. Le français écrit dans le code sert de clé : `tr("Lire")` rend « Lire », ou « Play » en anglais.
 * Une phrase à trous prend ses valeurs ensuite : `tr("Tu suis {name}", { name })`. Si un même mot se traduit de deux
 * façons, ce qui suit « # » les distingue et ne s'affiche pas : `tr("Lecture#réglages")`.
 *
 * À appeler au moment d'afficher, jamais dans une constante de module : la langue peut changer pendant que l'app tourne.
 *
 * Ajouter une langue : un fichier comme `en.ts`, une ligne dans LANGUAGES et une dans WORDS, puis le menu de la zone de
 * notification (`src-tauri/src/language.rs`). `pnpm check` signale les textes oubliés.
 */
import { de, deNative } from "./de.ts";
import { en, enNative } from "./en.ts";
import { it, itNative } from "./it.ts";

export const LANGUAGES = { fr: "Français", en: "English", de: "Deutsch", it: "Italiano" } as const;
export type Language = keyof typeof LANGUAGES;

export type Key = keyof typeof en;
/** Une langue complète : toutes les clés, avec leurs trous. */
export type Words = Record<Key, string>;
export type NativeWords = Record<keyof typeof enNative, string>;

const WORDS: Record<Exclude<Language, "fr">, { app: Words; native: NativeWords }> = {
  en: { app: en, native: enNative },
  de: { app: de, native: deNative },
  it: { app: it, native: itNative },
};
const REGIONS: Record<Language, string> = { fr: "fr-FR", en: "en-US", de: "de-DE", it: "it-IT" };

type Holes<S extends string> = S extends `${string}{${infer N}}${infer Rest}` ? N | Holes<Rest> : never;
/** Les clés qui n'ont rien à remplir : le type d'un texte gardé dans une constante, à passer à `tr` au moment d'afficher. */
export type Phrase = { [K in Key]: [Holes<K>] extends [never] ? K : never }[Key];
type Values<K extends string> = [Holes<K>] extends [never] ? [] : [values: Record<Holes<K>, string | number>];

let current: Language = "fr";
export const language = () => current;
export const speak = (l: Language) => { current = l; };

/** La langue de l'ordinateur si l'app la parle, sinon l'anglais, comme sur Android. */
export function systemLanguage(tags: readonly string[] = navigator.languages): Language {
  const first = tags[0]?.split(/[-_]/)[0].toLowerCase() ?? "";
  return first in LANGUAGES ? (first as Language) : "en";
}

/** Pour les dates et les nombres : la région de l'ordinateur si elle va avec la langue affichée. */
export function locale(): string {
  const system = globalThis.navigator?.language ?? "";
  return system.toLowerCase().startsWith(`${current}-`) ? system : REGIONS[current];
}

const fill = (text: string, values?: Record<string, string | number>) => (values ? text.replace(/\{(\w+)\}/g, (hole, name) => String(values[name] ?? hole)) : text);

export function tr<K extends Key>(key: K, ...[values]: Values<K>): string {
  return fill(current === "fr" ? key.split("#")[0] : WORDS[current].app[key], values);
}

/** « 1 titre », « 12 titres ». Zéro : singulier en français, pluriel ailleurs. */
export function plural(n: number, one: Key, many: Key): string {
  const single = current === "fr" ? n <= 1 : n === 1;
  const word = single ? one : many;
  return `${n.toLocaleString(locale())} ${current === "fr" ? word : WORDS[current].app[word]}`;
}

export const decimal = (n: number, digits = 1) => n.toLocaleString(locale(), { minimumFractionDigits: digits, maximumFractionDigits: digits });

let patterns: { from: Language; list: [RegExp, string[], string][] } | null = null;

/**
 * Une phrase toute faite venue d'ailleurs (partie Rust, autre appareil de la session), qui arrive toujours en français.
 * Une phrase inconnue est rendue telle quelle.
 */
export function native(text: string): string {
  if (current === "fr") return text;
  const words: Record<string, string> = WORDS[current].native;
  if (Object.hasOwn(words, text)) return words[text];
  if (patterns?.from !== current) {
    const list = Object.entries(words).filter(([k]) => k.includes("{")).map(([k, v]): [RegExp, string[], string] => {
      const names: string[] = [];
      const source = k.split(/(\{\w+\})/).map((part) => {
        if (!/^\{\w+\}$/.test(part)) return part.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
        names.push(part.slice(1, -1));
        return "(.*)";
      }).join("");
      return [new RegExp(`^${source}$`, "s"), names, v];
    });
    patterns = { from: current, list };
  }
  for (const [pattern, names, to] of patterns.list) {
    const m = pattern.exec(text);
    // Un message peut en contenir un autre : « Lecture impossible : Titre introuvable… ».
    if (m) return fill(to, Object.fromEntries(names.map((name, i) => [name, native(m[i + 1])])));
  }
  return text;
}
