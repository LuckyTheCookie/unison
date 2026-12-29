import { player } from "../player.svelte";
import { itemHref, songs, toTrack } from "../nav";
import type { PlayContext, Track, YtItem } from "../types";

/** Ce qu'une carte montre et fait : elle ouvre une page ([href]) ou lance un titre ([open]). */
export interface CardItem { key: string; title: string; subtitle: string; cover?: string; track?: Track; href?: string; open?: () => void; artist?: boolean }
export interface PersonItem { id: string; name: string; note?: string; cover?: string }

export const cardsOf = (tracks: Track[], ctx: PlayContext | null = null): CardItem[] =>
  tracks.map((t, i) => ({ key: t.id + i, title: t.title, subtitle: t.artist, cover: t.cover, track: t, open: () => player.play(tracks, i, ctx) }));

export function mixedCards(items: YtItem[]): CardItem[] {
  const tracks = songs(items);
  return items.map((it, n) => it.type === "song"
    ? { key: `s${it.id}${n}`, title: it.title, subtitle: it.artist, cover: it.cover, track: toTrack(it), open: () => player.play(tracks, tracks.findIndex((x) => x.id === it.id)) }
    : { key: `${it.browseId}${n}`, title: it.title, subtitle: it.subtitle.replaceAll(" • ", " · "), cover: it.thumbnail, href: itemHref(it), artist: it.type === "artist" });
}

export const peopleOf = (items: YtItem[]): PersonItem[] => items.flatMap((i) => (i.type === "artist" ? [{ id: i.browseId, name: i.title, note: i.subtitle, cover: i.thumbnail }] : []));
export const only = (items: YtItem[], type: YtItem["type"]) => items.length > 0 && items.every((i) => i.type === type);
