import { locale, plural, tr } from "./i18n/index.ts";

export { plural };

export function duration(ms: number): string {
  if (!ms || ms < 0) return "0:00";
  const s = Math.floor(ms / 1000);
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const ss = String(s % 60).padStart(2, "0");
  return h ? `${h}:${String(m).padStart(2, "0")}:${ss}` : `${m}:${ss}`;
}

export function longDuration(ms: number): string {
  const m = Math.round(ms / 60000);
  if (m < 60) return tr("{m} min", { m });
  return tr("{h} h {m}", { h: Math.floor(m / 60), m: String(m % 60).padStart(2, "0") });
}

export function hexToRgb(hex: string): [number, number, number] {
  const h = hex.replace("#", "");
  return [parseInt(h.slice(0, 2), 16), parseInt(h.slice(2, 4), 16), parseInt(h.slice(4, 6), 16)];
}

export function colorInt(hex: string): number {
  const [r, g, b] = hexToRgb(hex);
  return ((0xff << 24) | (r << 16) | (g << 8) | b) | 0;
}

export function intColor(n: number): string {
  const v = n >>> 0;
  return "#" + (v & 0xffffff).toString(16).padStart(6, "0");
}

/** Vrai pour un titre de YouTube Music : un fichier local ou d'une autre source n'y a pas de page. */
export function onYouTube(id: string): boolean {
  return !id.includes(":");
}

/** Vrai si le titre peut être enregistré : pas un fichier déjà sur le disque, ni celui d'une source ajoutée. Un titre de l'ancienne source JioSaavn s'enregistre depuis YouTube Music. */
export function downloadable(id: string): boolean {
  return onYouTube(id) || id.startsWith("src:saavn::");
}

export function ytLink(id: string): string {
  return `https://music.youtube.com/watch?v=${id}`;
}

/** Quand un titre a été écouté : « à l'instant », « il y a 3 h », « hier », « lundi », « 4 déc. », « 4 déc. 2025 ». */
export function ago(at: number, now = Date.now()): string {
  const minutes = Math.floor((now - at) / 60_000);
  if (minutes < 1) return tr("à l'instant");
  if (minutes < 60) return tr("il y a {n} min", { n: minutes });
  const then = new Date(at), today = new Date(now);
  // Des jours de calendrier : hier à 23 h reste hier, même au lendemain d'un changement d'heure.
  const day = (d: Date) => Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) / 86_400_000;
  const days = day(today) - day(then);
  if (days <= 0) return tr("il y a {n} h", { n: Math.floor(minutes / 60) });
  if (days === 1) return tr("hier");
  if (days < 7) return then.toLocaleDateString(locale(), { weekday: "long" });
  return then.toLocaleDateString(locale(), { day: "numeric", month: "short", year: then.getFullYear() === today.getFullYear() ? undefined : "numeric" });
}
