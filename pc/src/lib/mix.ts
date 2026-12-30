/** « Mix » : un mélange de ce qu'on a choisi de garder, porté de l'app Android (LibraryMix). L'historique n'en fait pas partie. */
import type { Track } from "./types";

const SIZE = 120;
/** Ce que vaut un titre selon l'endroit où il est gardé ; un titre présent à plusieurs endroits les additionne. */
const WEIGHTS = { favorite: 3, playlist: 2, saved: 2, download: 1.5, local: 1.5 };
export type Origin = keyof typeof WEIGHTS;
export interface Entry { track: Track; from: Origin }

export function mix(entries: Entry[], random: () => number = Math.random, size = SIZE): Track[] {
  const hits = new Map<string, { track: Track; weight: number }>();
  for (const { track, from } of entries) {
    const hit = hits.get(track.id);
    if (hit) hit.weight += WEIGHTS[from];
    else hits.set(track.id, { track, weight: WEIGHTS[from] });
  }
  // Tirage pondéré sans remise (Efraimidis–Spirakis) : clé = u^(1/poids), on garde les plus grandes.
  const picked = [...hits.values()].map((h) => ({ track: h.track, key: Math.log(Math.max(1e-12, random())) / h.weight }))
    .sort((a, b) => b.key - a.key).slice(0, size).map((h) => h.track);
  return spread(picked);
}

const artist = (t: Track) => t.artist.toLowerCase().normalize("NFD").replace(/\p{M}/gu, "").replace(/[^\p{L}\p{N}]+/gu, " ").trim();

/** Écarte deux titres consécutifs du même artiste, en avançant le premier titre qui ne l'est pas. */
export function spread(tracks: Track[]): Track[] {
  const out = [...tracks];
  for (let i = 1; i < out.length; i++) {
    const before = artist(out[i - 1]);
    if (!before || artist(out[i]) !== before) continue;
    const j = out.findIndex((t, k) => k > i && artist(t) !== before);
    if (j < 0) break;
    out.splice(i, 0, ...out.splice(j, 1));
  }
  return out;
}
