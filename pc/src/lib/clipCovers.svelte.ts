import { SvelteMap, SvelteSet } from "svelte/reactivity";
import * as api from "./api";
import type { Track } from "./types";

/** Réseau lent : au bout de ce délai la miniature du clip s'affiche, la recherche continue. */
const PATIENCE = 4000;
/** Attente avant de rechercher après une panne de réseau. */
const RETRY = 60_000;

/** Un clip a pour pochette une image de la vidéo, une chanson celle de son album. */
export const isClip = (t: Track) => t.id.length === 11 && t.cover.includes("ytimg.com/");

/** La pochette de l'album à la place de la miniature d'un clip. Seul l'affichage change : le titre reste le clip. */
export class ClipCovers {
  /** Par titre : la pochette à montrer, celle du clip s'il n'y a pas mieux. */
  private found = new SvelteMap<string, string>();
  private late = new SvelteSet<string>();
  private asked = new Map<string, { at: number; answer: Promise<string> }>();
  private search: (t: Track) => Promise<string | null>;

  constructor(search: (t: Track) => Promise<string | null>) { this.search = search; }

  /** L'image à montrer pour `t`, vide pendant une courte recherche : une image qui en remplace une autre se remarque plus. */
  of(t: Track | null | undefined): string {
    if (!t) return "";
    if (!isClip(t)) return t.cover;
    const cover = this.found.get(t.id);
    if (cover) return cover;
    this.find(t);
    return this.late.has(t.id) ? t.cover : "";
  }

  /** La pochette de `t`, une fois cherchée ; celle du clip à défaut. */
  find(t: Track): Promise<string> {
    if (!isClip(t)) return Promise.resolve(t.cover);
    const before = this.asked.get(t.id);
    if (before && Date.now() - before.at < RETRY) return before.answer;
    const timer = setTimeout(() => this.late.add(t.id), PATIENCE);
    const answer = this.search(t).then(
      (cover) => { this.found.set(t.id, cover || t.cover); this.asked.set(t.id, { at: Infinity, answer }); return cover || t.cover; },
      () => { this.late.add(t.id); return t.cover; },
    ).finally(() => clearTimeout(timer));
    this.asked.set(t.id, { at: Date.now(), answer });
    return answer;
  }
}

export const clipCovers = new ClipCovers(api.clipCover);
