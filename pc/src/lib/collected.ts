/** Rassemble ce que l'appareil sait de la bibliothèque, pour le Mix et les playlists intelligentes. */
import { invoke } from "@tauri-apps/api/core";
import * as api from "./api";
import { mix, type Entry, type Origin } from "./mix";
import { build } from "./smart";
import type { Track } from "./types";
import { events } from "./wrapped/data";

/** Les titres de l'historique gardés par la bibliothèque. */
export const HISTORY_SIZE = 500;

const playlistTracks = async () => (await Promise.all((await api.playlists()).map((p) => api.playlistTracks(p.pid)))).flat().map((r) => r.track);

export async function smartPlaylists() {
  const [log, favorites, playlisted, history, hidden] = await Promise.all([events(), api.favorites(), playlistTracks(), api.history(HISTORY_SIZE), api.hiddenRecommendations()]);
  return build({ events: log, favorites, playlisted, history, hidden: new Set(hidden) });
}

/** Les titres des albums et playlists enregistrés, demandés une seule fois au catalogue. */
const pages = new Map<string, Track[]>();
const PATIENCE = 8_000;

async function savedTracks(): Promise<Track[]> {
  const wanted = (await api.saved()).map((s) => s.browseId);
  const missing = wanted.filter((id) => !pages.has(id));
  const fetchNext = async () => {
    for (let id = missing.shift(); id; id = missing.shift()) {
      const late = new Promise<null>((ok) => setTimeout(ok, PATIENCE, null));
      const page = await Promise.race([api.collection(id).catch(() => null), late]);
      if (page) pages.set(id, page.tracks);
    }
  };
  await Promise.all([1, 2, 3, 4].map(fetchNext));
  return wanted.flatMap((id) => pages.get(id) ?? []);
}

/** « Ton mix » : tout ce qui est gardé, mélangé ; si rien ne l'est, les titres déjà écoutés. */
export async function libraryMix(): Promise<Track[]> {
  const from = async (origin: Origin, tracks: Promise<Track[]>): Promise<Entry[]> => (await tracks).map((track) => ({ track, from: origin }));
  const entries = (await Promise.all([
    from("favorite", api.favorites()),
    from("playlist", playlistTracks()),
    from("saved", savedTracks()),
    from("download", api.downloads().then((rows) => rows.filter((d) => d.state === 3).map((d) => d.track))),
    from("local", invoke<{ tracks: Track[] }>("local_view").then((v) => v.tracks)),
  ])).flat();
  if (entries.length) return mix(entries);
  return mix(await from("favorite", api.history(HISTORY_SIZE).then((rows) => rows.map((h) => h.track))));
}
