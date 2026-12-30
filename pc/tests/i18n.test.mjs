import test, { afterEach } from "node:test";
import assert from "node:assert/strict";
import { readdirSync, readFileSync } from "node:fs";
import { parse } from "svelte/compiler";
import { decimal, native, plural, speak, tr } from "../src/lib/i18n/index.ts";
import { de, deNative } from "../src/lib/i18n/de.ts";
import { en, enNative } from "../src/lib/i18n/en.ts";
import { it, itNative } from "../src/lib/i18n/it.ts";

afterEach(() => speak("fr"));

const holes = (s) => [...s.matchAll(/\{\w+\}/g)].map(([h]) => h).sort();
const read = (dir, kind) => readdirSync(new URL(dir, import.meta.url), { recursive: true })
  .filter((f) => kind.test(f) && !f.includes("i18n") && !f.startsWith("target"))
  .map((f) => [f, readFileSync(new URL(dir + f, import.meta.url), "utf8")]);

test("une traduction garde les trous de sa phrase", () => {
  for (const words of [en, enNative, de, deNative, it, itNative]) for (const [from, to] of Object.entries(words)) assert.deepEqual(holes(to), holes(from), from);
});

test("le français sert de clé, la précision après # ne se voit pas", () => {
  assert.equal(tr("Lecture#réglages"), "Lecture");
  assert.equal(tr("Manche {n} / {total}", { n: 2, total: 5 }), "Manche 2 / 5");
  speak("en");
  assert.equal(tr("Lecture#réglages"), "Playback");
  assert.equal(tr("Manche {n} / {total}", { n: 2, total: 5 }), "Round 2 / 5");
});

test("le pluriel suit la langue", () => {
  assert.deepEqual([0, 1, 2].map((n) => plural(n, "titre", "titres")), ["0 titre", "1 titre", "2 titres"]);
  assert.equal(decimal(2.5), "2,5");
  speak("en");
  assert.deepEqual([0, 1, 2].map((n) => plural(n, "titre", "titres")), ["0 tracks", "1 track", "2 tracks"]);
  assert.equal(decimal(2.5), "2.5");
});

test("chaque langue a exactement les mêmes clés que l'anglais", () => {
  for (const words of [de, it]) assert.deepEqual(Object.keys(words), Object.keys(en));
  for (const words of [deNative, itNative]) assert.deepEqual(Object.keys(words), Object.keys(enNative));
});

test("les messages de la partie Rust sont traduits, même emboîtés, et un inconnu passe tel quel", () => {
  assert.equal(native("Titre introuvable sur YouTube Music"), "Titre introuvable sur YouTube Music");
  speak("en");
  const inner = enNative["Titre introuvable sur YouTube Music"];
  assert.equal(native("Titre introuvable sur YouTube Music"), inner);
  assert.equal(native("quelque chose d'imprévu"), "quelque chose d'imprévu");
  const fill = (s) => s.replace(/\{\w+\}/g, "42");
  for (const [language, words] of [["en", enNative], ["de", deNative], ["it", itNative]]) {
    speak(language);
    for (const [from, to] of Object.entries(words)) assert.equal(native(fill(from)), fill(to), `${language} : ${from}`);
  }
});

test("chaque texte traduit sert encore, et vient bien de l'app", () => {
  const app = read("../src/", /\.(svelte|ts)$/).map(([, s]) => s).join("\n");
  assert.deepEqual(Object.keys(en).filter((k) => !app.includes(JSON.stringify(k)) && !app.includes(`"${k}"`)), []);
  const rust = read("../src-tauri/", /^(src|crates)\/.*\.rs$/).map(([, s]) => s.replace(/\\\n\s*/g, "")).join("\n").replace(/\{[^{}"]*\}/g, "{}");
  // Un hôte Android envoie ses propres phrases.
  const wire = readFileSync(new URL("../../android/app/src/main/java/fr/lulu/unison/i18n/WireText.kt", import.meta.url), "utf8");
  assert.deepEqual(Object.keys(enNative).map((k) => k.replace("{info} · ", "")).filter((k) => !wire.includes(k) && !rust.includes(k.replace(/\{\w+\}/g, "{}"))), []);
});

test("aucun texte français écrit en dur dans les écrans", () => {
  const found = [];
  const french = (s) => /[éèêàçûîôœ]|\b(le|la|les|un|une|des|du|de|ton|ta|tes|pas|sur|et)\b/i.test(s);
  for (const [file, source] of read("../src/", /\.svelte$/)) {
    (function visit(node) {
      if (Array.isArray(node)) return node.forEach(visit);
      if (!node || typeof node !== "object") return;
      if (node.type === "Attribute" && ["class", "style", "d", "href", "src"].includes(node.name)) return;
      if (node.type === "Text" && french(node.data)) found.push(`${file} : ${node.data.trim()}`);
      for (const [key, child] of Object.entries(node)) if (key !== "metadata" && key !== "expression") visit(child);
    })(parse(source, { modern: true }).fragment);
  }
  assert.deepEqual(found, []);
});
