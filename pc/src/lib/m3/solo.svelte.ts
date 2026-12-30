import { invoke } from "@tauri-apps/api/core";
import { listen } from "@tauri-apps/api/event";
import * as api from "../api";
import * as blind from "../blind";
import { tr } from "../i18n";
import { lyricRound } from "../lyricRound";
import { player } from "../player.svelte";
import type { Track, UiEvent } from "../types";

/** Temps laissé à un extrait pour démarrer avant de passer au suivant. */
const LOAD_TIMEOUT_MS = 20_000;

interface Source { name: string; favorite: boolean; tracks: Track[] }

/** Le réglage d'un blind test et le déroulé d'une partie en solo ; les parties à plusieurs se jouent dans Arena. */
export class Solo {
  private library = $state.raw<Source[] | null>(null);
  picked = $state(0);
  count = $state(10);
  seconds = $state(20);
  mode = $state("Titres");
  faster = $state(false);
  death = $state(false);
  teams = $state(false);
  /** Les paroles des manches à venir se cherchent. */
  preparing = $state(false);

  phase = $state<"setup" | "loading" | "guess" | "reveal" | "done">("setup");
  rounds = $state.raw<blind.Round[]>([]);
  at = $state(0);
  chosen = $state<number | null>(null);
  /** Ce qu'on écrit en mode Expert. */
  input = $state("");
  results = $state.raw<blind.Result[]>([]);
  left = $state(0);
  record = $state(0);

  challenge = $derived({ Blitz: "blitz", Pixel: "pixel", Survie: "survival" }[this.mode] ?? "");
  expert = $derived(this.mode === "Expert" || this.mode === "Paroles + Expert");
  private lyrics = $derived(this.mode === "Paroles" || this.mode === "Paroles + Expert");
  hosting = $derived(player.together.state === "hosting");
  guest = $derived(player.together.state === "guest");
  /** Où piocher. À plusieurs, la file commune en plus, et aucun fichier local. */
  sources = $derived.by(() => {
    let all = this.library;
    if (all && this.hosting) {
      const group = [player.snap.anchor.item, ...player.snap.queue].flatMap((i) => (i && i.addedBy !== "auto" && i.addedBy !== "blind" ? [i.track] : []));
      all = [...all, { name: tr("File commune"), favorite: false, tracks: group }].map((s) => ({ ...s, tracks: s.tracks.filter((t) => !t.id.startsWith("local:")) }));
    }
    return this.mode === "Artistes" ? all?.map((s) => ({ ...s, tracks: blind.artistPool(s.tracks, this.seconds * 1000) })) : all;
  });
  private source = $derived(this.sources?.[this.picked]);
  playable = $derived(this.source ? this.available(this.source.tracks) : 0);
  round = $derived(this.rounds[this.at]);
  total = $derived(blind.summary(this.results));
  duration = $derived(blind.duration(this.seconds, this.at, this.faster));
  last = $derived(!(this.at + 1 < this.rounds.length) || (this.death && this.phase === "reveal" && this.results.at(-1)?.ok === false));

  private generation = 0;
  private request = 0;
  private uid = "";
  private startedAt = 0;
  private timer?: ReturnType<typeof setTimeout>;
  private ticker?: ReturnType<typeof setInterval>;

  available(tracks: Track[]) {
    return this.challenge === "pixel" ? blind.albums(blind.pool(tracks, this.seconds * 1000)).length : blind.pool(tracks, (this.challenge === "blitz" ? 10 : this.seconds) * 1000).length;
  }

  /** À l'ouverture de la page ; rend ce qu'il faut faire en la quittant. */
  open() {
    // Une partie restée ouverte (page rechargée) est refermée.
    invoke("blind_end").catch(() => {});
    const off = listen<UiEvent>("unison", ({ payload: e }) => {
      // Le chronomètre part quand on entend vraiment l'extrait.
      if (this.phase === "loading" && e.type === "position" && e.uid === this.uid && !e.loading) this.guess();
    });
    this.load();
    return () => {
      this.generation++;
      this.request++;
      this.stop();
      off.then((f) => f());
      invoke("blind_end").catch(() => {});
    };
  }

  private async load() {
    try {
      const [favorites, lists] = await Promise.all([api.favorites(), api.playlists()]);
      const playlists = await Promise.all(lists.map(async (p) => ({ name: p.name, favorite: false, tracks: (await api.playlistTracks(p.pid)).map((r) => r.track) })));
      this.library = [{ name: tr("Favoris"), favorite: true, tracks: favorites }, ...playlists];
      this.picked = Math.max(0, this.library.findIndex((s) => blind.pool(s.tracks).length >= blind.MIN_TRACKS));
    } catch (e) {
      player.toast(String(e));
      this.library = [];
    }
  }

  private stop() {
    clearTimeout(this.timer);
    clearInterval(this.ticker);
  }

  cancel() {
    this.request++;
    this.preparing = false;
  }

  /** Remplace chaque manche par son texte à trou ; un titre sans paroles exploitables laisse sa place à un autre. */
  private async withLyrics(next: blind.Round[]): Promise<blind.Round[] | null> {
    this.phase = "setup";
    const session = player.snap.sessionId;
    const token = ++this.request;
    this.preparing = true;
    const questions: blind.Round[] = [];
    for (let i = 0; i < next.length && questions.length < this.count; i += 3) {
      const batch = await Promise.all(next.slice(i, i + 3).map(async (r) => lyricRound(r, await api.lyrics(r.track).catch(() => null), this.seconds * 1000)));
      if (token !== this.request) return null;
      for (const q of batch) if (q && questions.length < this.count) questions.push(q);
    }
    this.preparing = false;
    if (session !== player.snap.sessionId || this.guest) return null;
    if (questions.length) return questions;
    player.toast(tr("Aucune parole exploitable dans cette sélection"));
    return null;
  }

  async start() {
    if (this.preparing || !this.source) return;
    const { mode, count, challenge, hosting, seconds } = this;
    const { tracks } = this.source;
    if (mode === "Imposteur" && (!hosting || player.snap.members.length < 3)) return player.toast(tr("Invite au moins deux autres joueurs"));
    let next = challenge === "pixel" ? blind.pixelRounds(blind.pool(tracks, seconds * 1000), count)
      : challenge === "blitz" ? blind.rounds(tracks, 50, 10_000)
      : (mode === "Artistes" ? blind.artistRounds : blind.rounds)(tracks, this.lyrics ? count * blind.LYRIC_TRIES : count, seconds * 1000);
    if (this.lyrics) {
      const questions = await this.withLyrics(next);
      if (!questions) return;
      next = questions;
    }
    if (!next.length) return player.toast(mode === "Artistes" ? tr("Choisis au moins quatre artistes avec des extraits assez longs") : tr("Pas assez de titres"));
    if (hosting || challenge) {
      try {
        await invoke("shared_blind_start", { rounds: next, config: {
          rounds: next.length, clipSeconds: challenge === "blitz" ? 10 : seconds, expert: this.expert, challenge,
          impostor: mode === "Imposteur", artistOnly: mode === "Artistes", faster: !challenge && this.faster, teams: hosting && this.teams && player.snap.members.length >= 4,
        } });
      } catch (e) { player.toast(String(e)); }
      return;
    }
    const token = ++this.generation;
    try { await invoke("blind_start"); } catch (e) { return player.toast(String(e)); }
    if (token !== this.generation) return;
    this.rounds = next;
    this.results = [];
    this.play(0);
  }

  private async play(i: number) {
    this.stop();
    const token = ++this.generation;
    this.at = i;
    this.chosen = null;
    this.input = "";
    this.uid = "";
    this.phase = "loading";
    try {
      const clip = await invoke<string>("blind_clip", { track: this.rounds[i].track, offsetMs: this.rounds[i].offsetMs });
      if (token !== this.generation) return;
      this.uid = clip;
    } catch (e) {
      if (token !== this.generation) return;
      player.toast(String(e));
      return this.quit();
    }
    this.timer = setTimeout(() => {
      player.toast(tr("Extrait illisible, manche sautée"));
      this.advance();
    }, LOAD_TIMEOUT_MS);
  }

  private guess() {
    this.stop();
    this.phase = "guess";
    this.startedAt = performance.now();
    this.left = this.duration;
    this.ticker = setInterval(() => (this.left = Math.max(0, this.duration - (performance.now() - this.startedAt))), 100);
    this.timer = setTimeout(() => this.reveal(null), this.duration);
  }

  /** La réponse écrite en mode Expert. */
  write() {
    if (!this.input.trim()) return;
    const r = this.round;
    this.reveal(blind.matchesTitle(this.input, r.prompt ? r.choices[r.correct] : r.track.title) ? r.correct : -1);
  }

  reveal(choice: number | null) {
    if (this.phase !== "guess") return;
    this.stop();
    this.chosen = choice;
    const elapsedMs = performance.now() - this.startedAt;
    const ok = choice === this.round.correct;
    this.results = [...this.results, { ok, elapsedMs, points: ok ? blind.points(elapsedMs, this.duration) : 0 }];
    this.phase = "reveal";
    // La musique continue pendant la révélation.
    this.timer = setTimeout(() => this.advance(), blind.REVEAL_MS);
  }

  advance() {
    this.stop();
    if (!this.last) return void this.play(this.at + 1);
    this.phase = "done";
    this.record = this.total.points;
    const key = ["blind", this.mode, this.count, this.seconds, this.faster, this.death].join("-");
    try {
      this.record = Math.max(this.record, Number(localStorage.getItem(key)) || 0);
      localStorage.setItem(key, String(this.record));
    } catch { /* Le jeu marche aussi sans stockage. */ }
    invoke("blind_end").catch(() => {});
  }

  quit() {
    this.generation++;
    this.stop();
    this.phase = "setup";
    invoke("blind_end").catch(() => {});
  }
}
