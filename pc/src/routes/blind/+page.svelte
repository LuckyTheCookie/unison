<script lang="ts">
  import { decimal, tr } from "$lib/i18n";
  import { onDestroy, onMount } from "svelte";
  import { invoke } from "@tauri-apps/api/core";
  import { listen } from "@tauri-apps/api/event";
  import { X, Heart, ListMusic, Trophy } from "@lucide/svelte";
  import * as api from "$lib/api";
  import { lyricRound } from "$lib/lyricRound";
  import * as blind from "$lib/blind";
  import { player } from "$lib/player.svelte";
  import Cover from "$lib/components/Cover.svelte";
  import { plural } from "$lib/format";
  import type { Track, UiEvent } from "$lib/types";

  /** Temps laissé à un extrait pour démarrer avant de passer au suivant. */
  const LOAD_TIMEOUT_MS = 20_000;

  let library = $state<{ name: string; favorite: boolean; tracks: Track[] }[] | null>(null);
  let picked = $state(0);
  let count = $state(10);
  let seconds = $state(20);
  const MODES = ["Titres", "Artistes", "Expert", "Paroles", "Paroles + Expert", "Blitz", "Pixel", "Survie", "Imposteur"] as const;
  const modes = $derived(MODES.filter((m) => m !== "Imposteur" || hosting));
  /** Gardé en français : il sert de clé pour les records. */
  let mode = $state<(typeof MODES)[number]>("Titres");
  const challenge = $derived(mode === "Blitz" ? "blitz" : mode === "Pixel" ? "pixel" : mode === "Survie" ? "survival" : "");
  const expert = $derived(mode === "Expert" || mode === "Paroles + Expert");
  const lyrics = $derived(mode === "Paroles" || mode === "Paroles + Expert");
  let faster = $state(false);
  let death = $state(false);
  let teams = $state(false);
  const hosting = $derived(player.together.state === "hosting");
  const guest = $derived(player.together.state === "guest");
  const group = $derived([player.snap.anchor.item, ...player.snap.queue]
    .flatMap(item => item && item.addedBy !== "auto" && item.addedBy !== "blind" ? [item.track] : []));
  const options = $derived(hosting && library
    ? [...library, { name: tr("File commune"), favorite: false, tracks: group }].map(s => ({
        ...s, tracks: s.tracks.filter(t => !t.id.startsWith("local:"))
      })) : library);
  let input = $state("");
  let record = $state(0);
  const recordKey = $derived(["blind", mode, count, seconds, faster, death].join("-"));

  let phase = $state<"setup" | "loading" | "guess" | "reveal" | "done">("setup");
  let rounds = $state<blind.Round[]>([]);
  let at = $state(0);
  let chosen = $state<number | null>(null);
  let results = $state<blind.Result[]>([]);
  let left = $state(0);

  let generation = 0;
  let uid = "";
  let startedAt = 0;
  let timer: ReturnType<typeof setTimeout> | undefined;
  let ticker: ReturnType<typeof setInterval> | undefined;
  let unlisten: (() => void) | undefined;

  const sources = $derived(mode === "Artistes"
    ? options?.map(s => ({ ...s, tracks: blind.artistPool(s.tracks, seconds * 1000) })) : options);
  const round = $derived(rounds[at]);
  const total = $derived(blind.summary(results));
  const duration = $derived(blind.duration(seconds, at, faster));
  const eliminated = $derived(death && phase === "reveal" && results.at(-1)?.ok === false);
  const source = $derived(sources?.[picked]);
  function available(tracks: Track[]) {
    return challenge === "pixel" ? blind.albums(blind.pool(tracks, seconds * 1000)).length : blind.pool(tracks, (challenge === "blitz" ? 10 : seconds) * 1000).length;
  }
  const playable = $derived(source ? available(source.tracks) : 0);

  onMount(async () => {
    // Une partie restée ouverte (page rechargée) est refermée.
    await invoke("blind_end").catch(() => {});
    unlisten = await listen<UiEvent>("unison", (e) => {
      const ev = e.payload;
      // Le chronomètre part quand on entend vraiment l'extrait.
      if (phase === "loading" && ev.type === "position" && ev.uid === uid && !ev.loading) guess();
    });
    try {
      const [favorites, lists] = await Promise.all([api.favorites(), api.playlists()]);
      const playlists = await Promise.all(lists.map(async (p) => ({ name: p.name, favorite: false, tracks: (await api.playlistTracks(p.pid)).map((r) => r.track) })));
      library = [{ name: tr("Favoris"), favorite: true, tracks: favorites }, ...playlists];
      picked = Math.max(0, library.findIndex((s) => blind.pool(s.tracks).length >= blind.MIN_TRACKS));
    } catch (e) {
      player.toast(String(e));
      library = [];
    }
  });

  onDestroy(() => {
    generation++;
    stopTimers();
    unlisten?.();
    invoke("blind_end").catch(() => {});
  });

  function stopTimers() {
    clearTimeout(timer);
    clearInterval(ticker);
  }

  let preparing = $state(false);
  let request = 0;
  onDestroy(() => { request++; });

  async function start() {
    if (preparing) return;
    if (mode === "Imposteur" && (!hosting || player.snap.members.length < 3)) {
      player.toast(tr("Invite au moins deux autres joueurs"));
      return;
    }
    const next = challenge === "pixel" ? blind.pixelRounds(blind.pool(source!.tracks, seconds * 1000), count)
      : challenge === "blitz" ? blind.rounds(source!.tracks, 50, 10000)
      : (mode === "Artistes" ? blind.artistRounds : blind.rounds)(source!.tracks, lyrics ? count * blind.LYRIC_TRIES : count, seconds * 1000);
    if (lyrics) {
      phase = "setup";
      const session = player.snap.sessionId;
      const token = ++request;
      preparing = true;
      const questions: blind.Round[] = [];
      // Un titre sans paroles exploitables est remplacé par un autre.
      for (let i = 0; i < next.length && questions.length < count; i += 3) {
        const batch = await Promise.all(next.slice(i, i + 3).map(async r =>
          lyricRound(r, await api.lyrics(r.track).catch(() => null), seconds * 1000)));
        if (token !== request) return;
        for (const q of batch) if (q && questions.length < count) questions.push(q);
      }
      preparing = false;
      if (session !== player.snap.sessionId || guest) return;
      if (!questions.length) {
        player.toast(tr("Aucune parole exploitable dans cette sélection"));
        return;
      }
      next.splice(0, next.length, ...questions);
    }
    if (!next.length) {
      player.toast(mode === "Artistes" ? tr("Choisis au moins quatre artistes avec des extraits assez longs") : tr("Pas assez de titres"));
      return;
    }
    if (hosting || challenge) {
      try {
        await invoke("shared_blind_start", { rounds: next, config: {
          rounds: next.length, clipSeconds: challenge === "blitz" ? 10 : seconds, expert, challenge,
          impostor: mode === "Imposteur", artistOnly: mode === "Artistes", faster: !challenge && faster, teams: hosting && teams && player.snap.members.length >= 4
        } });
      } catch (e) { player.toast(String(e)); }
      return;
    }
    const token = ++generation;
    try { await invoke("blind_start"); }
    catch (e) { player.toast(String(e)); return; }
    if (token !== generation) return;
    rounds = next;
    results = [];
    play(0);
  }

  async function play(i: number) {
    stopTimers();
    const token = ++generation;
    at = i;
    chosen = null;
    input = "";
    phase = "loading";
    uid = "";
    try {
      const clip = await invoke<string>("blind_clip", { track: rounds[i].track, offsetMs: rounds[i].offsetMs });
      if (token !== generation) return;
      uid = clip;
    } catch (e) {
      if (token !== generation) return;
      player.toast(String(e));
      return quit();
    }
    timer = setTimeout(() => {
      player.toast(tr("Extrait illisible, manche sautée"));
      advance();
    }, LOAD_TIMEOUT_MS);
  }

  function guess() {
    stopTimers();
    phase = "guess";
    startedAt = performance.now();
    left = duration;
    ticker = setInterval(() => (left = Math.max(0, duration - (performance.now() - startedAt))), 100);
    timer = setTimeout(() => reveal(null), duration);
  }

  function reveal(choice: number | null) {
    if (phase !== "guess") return;
    stopTimers();
    chosen = choice;
    const elapsedMs = performance.now() - startedAt;
    const ok = choice === round.correct;
    results = [...results, { ok, elapsedMs, points: ok ? blind.points(elapsedMs, duration) : 0 }];
    phase = "reveal";
    // La musique continue pendant la révélation.
    timer = setTimeout(advance, blind.REVEAL_MS);
  }

  function advance() {
    stopTimers();
    if (!eliminated && at + 1 < rounds.length) play(at + 1);
    else {
      phase = "done";
      record = total.points;
      try {
        record = Math.max(record, Number(localStorage.getItem(recordKey)) || 0);
        localStorage.setItem(recordKey, String(record));
      } catch { /* The game also works when storage is disabled. */ }
      invoke("blind_end");
    }
  }

  function quit() {
    generation++;
    stopTimers();
    phase = "setup";
    invoke("blind_end");
  }

  function key(e: KeyboardEvent) {
    if (phase === "setup") return;
    if (e.key === "Escape") quit();
    else if (!expert && phase === "guess" && ["1", "2", "3", "4"].includes(e.key) && Number(e.key) <= round.choices.length) reveal(Number(e.key) - 1);
  }

  /** Les pages sont dans un conteneur animé, qui bornerait le plein écran : on remonte le jeu à côté de lui. */
  function fullscreen(el: HTMLElement) {
    document.querySelector("main")?.parentElement?.appendChild(el);
    return { destroy: () => el.remove() };
  }
</script>

<svelte:window onkeydown={key} />

<div class="page">
  <div class="page-head"><h1>{tr("Blind test")}</h1></div>

  {#if guest}
    <p>{tr("La partie s'ouvrira automatiquement dès que l'hôte la lancera.")}</p>
  {:else if preparing}
    <p>{tr("Préparation des paroles…")}</p>
    <button class="btn" onclick={() => { request++; preparing = false; }}>{tr("Annuler")}</button>
  {:else if sources}
    {#if hosting}
      <p>{tr("Ensemble · {players}", { players: plural(player.snap.members.length, "joueur", "joueurs") })} · {player.shared ? tr("Les invités répondront sur leur appareil.") : tr("Invite au moins un autre joueur.")}</p>
      <p class="muted">{tr("Les fichiers locaux restent réservés au mode solo.")}</p>
    {:else}
      <a class="btn" href="/together">{tr("Jouer à plusieurs")}</a>
    {/if}
    <p class="muted">{tr("Devine le titre à partir d'un extrait. Plus tu réponds vite, plus tu marques.")}</p>
    <h3>{tr("Mode")}</h3>
    <div class="chips">
      {#each modes as name}
        <button class="chip" class:active={mode === name} onclick={() => (mode = name)}>{tr(name)}</button>
      {/each}
      {#if !challenge}<button class="chip" class:active={faster} aria-pressed={faster} onclick={() => (faster = !faster)}>{tr("−2 s par manche")}</button>{/if}
      {#if !hosting && !challenge}
        <button class="chip" class:active={death} aria-pressed={death} onclick={() => (death = !death)}>{tr("Mort subite")}</button>
      {:else if player.snap.members.length >= 4}
        <button class="chip" class:active={teams} aria-pressed={teams} onclick={() => (teams = !teams)}>{tr("Deux équipes")}</button>
      {/if}
    </div>
    {#if mode === "Paroles + Expert"}<p>{tr("Écris le mot manquant, sans proposition de réponse.")}</p>{/if}
    {#if mode === "Paroles"}<p>{tr("Complète le dernier mot. Les morceaux sans paroles utilisables seront ignorés.")}</p>{/if}
    {#if mode === "Imposteur"}<p>{tr("Au moins trois joueurs, chacun au casque. Discutez puis votez pour la personne qui entend un autre morceau.")}</p>{/if}
    {#if mode === "Artistes"}<p>{tr("Un extrait par artiste · {n} disponibles. Il faut quatre artistes différents.", { n: playable })}</p>{/if}
    {#if mode === "Expert"}<p>{tr("Écris le titre. Tu peux ignorer les accents, la ponctuation et les mentions entre parenthèses.")}</p>{/if}
    {#if challenge === "blitz"}<p>{tr("30 secondes de jeu au total, 5 secondes maximum par titre. Les pauses ne comptent pas.")}</p>{/if}
    {#if challenge === "survival"}<p>{tr("Trois vies. Une erreur ou un délai dépassé coûte une vie. Les extraits raccourcissent à chaque manche.")}</p>{/if}
    {#if challenge === "pixel"}<p>{tr("Identifie l'album avec l'extrait et sa pochette de moins en moins pixelisée.")}</p>{/if}
    <h3>{tr("Sur quoi ?")}</h3>
    <div class="sources">
      {#each sources as s, i}
        <button class="source" class:on={picked === i} onclick={() => (picked = i)} disabled={available(s.tracks) < blind.MIN_TRACKS}>
          {#if s.favorite}<Heart size={19} />{:else}<ListMusic size={19} />{/if}
          <span class="ellipsis">{s.name}</span>
          <small>{challenge === "pixel" ? plural(available(s.tracks), "album", "albums") : plural(available(s.tracks), "titre", "titres")}</small>
        </button>
      {/each}
    </div>
    {#if challenge !== "blitz"}
    <h3>{tr("Durée d'un extrait")}</h3>
    <div class="chips">{#each [10, 20, 30] as n}<button class="chip" class:active={seconds === n} onclick={() => (seconds = n)}>{tr("{s} s", { s: n })}</button>{/each}</div>
    {/if}
    {#if playable >= blind.MIN_TRACKS}
      {#if challenge !== "blitz"}
      <h3>{tr("Nombre de manches")}</h3>
      <div class="chips">{#each [5, 10, 15, 20] as n}<button class="chip" class:active={count === n} onclick={() => (count = n)}>{n}</button>{/each}</div>
      {/if}
      <button class="btn primary start" disabled={hosting && !player.shared} onclick={start}><Trophy size={18} />{tr("Lancer {what}", { what: challenge === "blitz" ? tr("le Blitz") : plural(Math.min(count, playable), "manche", "manches") })}</button>
    {:else if challenge === "pixel"}
      <p>{tr("Il faut quatre albums avec des pochettes différentes.")}</p>
    {:else}
      <p class="muted">{tr("Il faut au moins {n} titres différents assez longs. Essaie un extrait plus court.", { n: blind.MIN_TRACKS })}</p>
    {/if}
  {/if}
</div>

<div>
  {#if phase !== "setup"}
    <div class="game" use:fullscreen>
      <header>
        {#if phase !== "done"}<span>{tr("Manche {n} / {total}", { n: at + 1, total: rounds.length })}</span><b>{tr("{n} points", { n: total.points })}</b>{:else}<span></span>{/if}
        <button class="icon-btn" onclick={quit} aria-label={tr("Quitter le blind test")}><X size={22} /></button>
      </header>

      <div class="body">
        {#if phase === "loading"}
          <h2>{tr("Écoute bien…")}</h2>
          <p class="muted">{tr("Chargement de l'extrait")}</p>
        {:else if phase === "guess"}
          <div class="count">{Math.ceil(left / 1000)}</div>
          <div class="time"><i style="width:{(left / duration) * 100}%"></i></div>
          <h2>{round.prompt || (mode === "Artistes" ? tr("Qui chante ?") : tr("Quel est ce titre ?"))}</h2>
          {#if expert}
            <form onsubmit={(e) => {
              e.preventDefault();
              if (input.trim()) reveal(blind.matchesTitle(input, round.prompt ? round.choices[round.correct] : round.track.title) ? round.correct : -1);
            }}>
              <input aria-label={round.prompt ? tr("Mot manquant") : tr("Titre")} placeholder={round.prompt ? tr("Mot manquant") : tr("Titre")} maxlength="256" bind:value={input} autocomplete="off" />
              <button class="btn primary" disabled={!input.trim()}>{tr("Valider")}</button>
            </form>
          {:else}
          <div class="choices">
            {#each round.choices as c, i}<button onclick={() => reveal(i)}><kbd>{i + 1}</kbd>{c}</button>{/each}
          </div>
          {/if}
        {:else if phase === "reveal"}
          {@const r = results[results.length - 1]}
          <Cover src={round.track.cover} size={200} radius={20} />
          <h2>{round.track.title}</h2>
          <p class="muted">{round.track.artist}</p>
          {#if round.prompt}<h3>{round.choices[round.correct]}</h3>{/if}
          <p class="verdict" class:ok={r.ok}>{r.ok ? tr("Bien joué ! +{n} points", { n: r.points }) : chosen === null ? tr("Temps écoulé") : tr("Raté : {answer}", { answer: chosen === -1 ? input : round.choices[chosen] })}</p>
          <button class="btn primary" onclick={advance}>{!eliminated && at + 1 < rounds.length ? tr("Manche suivante") : tr("Voir le score")}</button>
        {:else}
          <Trophy size={54} />
          <div class="count">{total.points}</div>
          <p>{tr("Record personnel · {n} pts", { n: record })}</p>
          <h2>{tr("{n} / {total} bonnes réponses", { n: total.correct, total: total.total })}</h2>
          <p class="muted">
            {tr("Meilleure série : {n}", { n: total.bestStreak })}{#if total.averageMs !== null}{" · "}{tr("réponse en {s} s en moyenne", { s: decimal(total.averageMs / 1000) })}{/if}
          </p>
          <div class="row"><button class="btn primary" onclick={start}>{tr("Rejouer")}</button><button class="btn" onclick={quit}>{tr("Terminer")}</button></div>
        {/if}
      </div>
    </div>
  {/if}
</div>

<style>
  h3 { margin: 22px 0 10px; }
  .sources { display: grid; grid-template-columns: repeat(auto-fill, minmax(200px, 1fr)); gap: 10px; }
  .source { display: flex; align-items: center; gap: 10px; padding: 14px 16px; border-radius: 16px; background: var(--surface); border: 2px solid transparent; font-weight: 700; text-align: left; }
  .source.on { border-color: var(--c1); background: var(--surface-2); }
  .source:disabled { opacity: 0.4; cursor: default; }
  .source span { flex: 1; min-width: 0; } .source small { color: var(--muted); font-weight: 500; }
  form { display: flex; gap: 12px; }
  form input { padding: 12px; background: var(--surface-2); color: inherit; border-radius: 12px; }
  .chips { display: flex; flex-wrap: wrap; gap: 8px; }
  .start { margin-top: 28px; }
  .game { position: fixed; inset: 0; z-index: 60; display: flex; flex-direction: column; background: radial-gradient(120% 100% at 50% 0%, #3b2393, #0b0b14 70%); }
  header { display: flex; align-items: center; justify-content: space-between; gap: 16px; padding: 18px 26px; }
  .body { flex: 1; min-height: 0; overflow-y: auto; display: flex; flex-direction: column; align-items: center; justify-content: safe center; gap: 14px; padding: 20px; text-align: center; }
  .count { font-size: 72px; font-weight: 800; line-height: 1; font-variant-numeric: tabular-nums; }
  .time { width: min(560px, 100%); height: 8px; border-radius: 8px; background: var(--surface-2); overflow: hidden; }
  .time i { display: block; height: 100%; background: linear-gradient(90deg, var(--c2), var(--c1)); transition: width 0.1s linear; }
  .choices { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; width: min(720px, 100%); }
  .choices button { display: flex; align-items: center; gap: 12px; padding: 18px; border-radius: 18px; background: var(--surface-2); font-weight: 700; text-align: left; transition: background 0.15s; }
  .choices button:hover { background: var(--surface-3); }
  kbd { font: inherit; font-size: 12px; opacity: 0.6; border: 1px solid var(--line); border-radius: 6px; padding: 1px 7px; }
  .verdict { font-size: 18px; font-weight: 750; color: #ff7a8a; } .verdict.ok { color: #3ecf8e; }
  .row { display: flex; gap: 10px; }
</style>
