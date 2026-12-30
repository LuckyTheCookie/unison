/** Playlists qui se composent toutes seules d'après ce qu'on écoute, portées de l'app Android (SmartPlaylists.kt). */
import type { Phrase } from "./i18n";
import type { Track } from "./types";
import type { PlayEvent } from "./wrapped/stats";

/** L'identifiant sert d'adresse et de clé : il ne change jamais. L'ordre est celui de l'affichage. */
export const KINDS = ["month", "forgotten", "discoveries", "classics", "night", "unplayed"] as const;
export type SmartKind = (typeof KINDS)[number];
export const SMART: Record<SmartKind, { title: Phrase; detail: Phrase }> = {
  month: { title: "Top du mois", detail: "Ce que tu as le plus écouté ces 30 derniers jours." },
  forgotten: { title: "Favoris oubliés", detail: "Des favoris que tu n'as pas écoutés depuis plus d'un mois." },
  discoveries: { title: "Découvertes récentes", detail: "Entendus pour la première fois ces 30 derniers jours, et déjà réécoutés." },
  classics: { title: "Tes classiques", detail: "Les titres vers lesquels tu reviens toujours." },
  night: { title: "Tard le soir", detail: "Ce que tu écoutes le plus entre 22 h et 5 h." },
  unplayed: { title: "Jamais écoutés", detail: "Dans tes favoris ou tes playlists, mais pas encore écoutés." },
};

const DAY = 24 * 3_600_000;
/** « Ces 30 derniers jours », et l'âge à partir duquel un favori est oublié. */
const MONTH = 30 * DAY;
/** Ce que regarde « Tard le soir » : assez long pour avoir de la matière, assez court pour rester actuel. */
const NIGHT_WINDOW = 180 * DAY;
/** Au tout début du journal, chaque titre semble nouveau : on n'appelle « découverte » que ce qui vient après. */
const SETTLING = 7 * DAY;
/** En dessous, ce n'est pas encore une playlist. */
const MIN_TRACKS = 4;
const MAX_TRACKS = 50;

export interface Input {
  /** Toutes les écoutes connues. */
  events?: PlayEvent[];
  /** Les derniers ajoutés d'abord. */
  favorites?: Track[];
  /** Titres des playlists. */
  playlisted?: Track[];
  /** L'historique connaît des écoutes d'avant le journal. */
  history?: { track: Track; playedAt: number }[];
  /** Titres à ne plus recommander. */
  hidden?: ReadonlySet<string>;
}

/** Les playlists qui ont assez de titres. */
export function build({ events = [], favorites = [], playlisted = [], history = [], hidden = new Set() }: Input, now = Date.now()): Partial<Record<SmartKind, Track[]>> {
  const heard = new Map<string, { track: Track; first: number; last: number; plays: number; days: Set<string> }>();
  for (const e of events) {
    const h = heard.get(e.trackId) ?? { track: trackOf(e), first: e.playedAt, last: e.playedAt, plays: 0, days: new Set() };
    h.first = Math.min(h.first, e.playedAt);
    h.last = Math.max(h.last, e.playedAt);
    h.plays++;
    h.days.add(new Date(e.playedAt).toDateString());
    heard.set(e.trackId, h);
  }
  const lastAt = new Map([...heard].map(([id, h]) => [id, h.last]));
  for (const h of history) lastAt.set(h.track.id, Math.max(lastAt.get(h.track.id) ?? 0, h.playedAt));

  const month = events.filter((e) => e.playedAt >= now - MONTH);
  const start = [...heard.values()].reduce((first, h) => Math.min(first, h.first), now);
  const discoveredSince = Math.max(now - MONTH, start + SETTLING);
  const plays = (t: Track) => heard.get(t.id)?.plays ?? 0;

  const all: Record<SmartKind, Track[]> = {
    month: ranked(month),
    forgotten: favorites.filter((t) => lastAt.has(t.id) && now - lastAt.get(t.id)! > MONTH).sort((a, b) => plays(b) - plays(a) || lastAt.get(a.id)! - lastAt.get(b.id)!),
    discoveries: ranked(month.filter((e) => heard.get(e.trackId)!.first >= discoveredSince)),
    // Revenir un autre jour en dit plus que d'écouter en boucle le même soir.
    classics: [...heard.values()].filter((h) => h.plays >= 2 && h.days.size >= 3).sort((a, b) => b.plays - a.plays || b.last - a.last).map((h) => h.track),
    night: ranked(events.filter((e) => e.playedAt >= now - NIGHT_WINDOW && isNight(e.playedAt))),
    unplayed: [...favorites, ...playlisted].filter((t) => !lastAt.has(t.id)),
  };
  const found: Partial<Record<SmartKind, Track[]>> = {};
  for (const kind of KINDS) {
    const songs = new Set<string>();
    // Le clip et l'album d'un même morceau ne font qu'un.
    const kept = all[kind].filter((t) => { const k = songKey(t); return !hidden.has(t.id) && !songs.has(k) && songs.add(k); }).slice(0, MAX_TRACKS);
    if (kept.length >= MIN_TRACKS) found[kind] = kept;
  }
  return found;
}

const trackOf = (e: PlayEvent): Track => ({ id: e.trackId, title: e.title, artist: e.artist, album: e.album, cover: e.cover, durationMs: e.durationMs, explicit: false });

/** Titres écoutés au moins deux fois, les plus écoutés d'abord, puis les plus récents. */
function ranked(events: PlayEvent[]): Track[] {
  const by = new Map<string, { last: PlayEvent; n: number }>();
  for (const e of events) {
    const seen = by.get(e.trackId);
    by.set(e.trackId, { last: seen && seen.last.playedAt > e.playedAt ? seen.last : e, n: (seen?.n ?? 0) + 1 });
  }
  return [...by.values()].filter((x) => x.n >= 2).sort((a, b) => b.n - a.n || b.last.playedAt - a.last.playedAt).map((x) => trackOf(x.last));
}

/** Entre 22 h et 5 h, à l'heure d'ici. */
function isNight(at: number) {
  const h = new Date(at).getHours();
  return h >= 22 || h < 5;
}

// --- Reconnaître un même morceau, comme ImportMatch et Recommend sur Android ---

const EXTRAS = /\s*[([][^)\]]*(feat|ft\.|with|avec|con |mit |remaster|radio|edit|version|live|mono|stereo|deluxe|bonus)[^)\]]*[)\]]/gi;
const DASH_EXTRAS = /\s+-\s+.*(remaster|radio edit|version|live|mono|stereo).*$/i;
const FEAT_TAIL = /\s+(feat\.?|ft\.?|featuring|avec)\s+.*$/i;
const VERSION_NOTE = /\s*[([][^)\]]*\b(?:clip|vid[eé]o|visuali[sz]er|lyrics?|paroles|live|remix|mix[eé]|edit|sped ?up|slowed|nightcore|reverb|karaok[eé]|cover|reprise|instrumental|acousti\w*|a ?cap+el+a|demo|session|behind the scenes|re-?recorded|orchestral\w*|bootleg|mashup|1 ?h(?:eure|our)?)\b[^)\]]*[)\]]/gi;

const plain = (s: string) => s.normalize("NFD").replace(/\p{M}/gu, "");
const norm = (s: string) => plain(s).replace(EXTRAS, "").replace(DASH_EXTRAS, "").replace(FEAT_TAIL, "").toLowerCase().replace(/[^\p{L}\p{N}]+/gu, "");
const mainArtist = (t: Track) => t.artist.split(/\s*[,;&/]\s*|\s+(?:x|et|and|with|avec|feat\.?|ft\.?|featuring)\s+/i).map(norm).find(Boolean) ?? "";

/** Le même morceau sous un autre identifiant (clip, réédition) reste le même morceau. */
export const songKey = (t: Track) => `${norm(t.title.replace(VERSION_NOTE, ""))}|${mainArtist(t)}`;
