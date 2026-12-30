<script lang="ts">
  import { decimal, type Phrase, tr } from "../../i18n";
  import { onMount } from "svelte";
  import { MIN_TRACKS } from "$lib/blind";
  import { plural } from "$lib/format";
  import { player } from "$lib/player.svelte";
  import Answers from "../Answers.svelte";
  import Art from "../Art.svelte";
  import Countdown from "../Countdown.svelte";
  import Empty from "../Empty.svelte";
  import Game from "../Game.svelte";
  import Head from "../Head.svelte";
  import Icon from "../Icon.svelte";
  import Loading from "../Loading.svelte";
  import Shape from "../Shape.svelte";
  import { shapeFor } from "../shapes";
  import { Solo } from "../solo.svelte";

  const g = new Solo();
  onMount(() => g.open());

  const RULES: Partial<Record<Phrase, string>> = {
    Titres: tr("Devine le titre à partir d'un extrait. Plus tu réponds vite, plus tu marques."),
    Artistes: tr("Un extrait par artiste. Il faut quatre artistes différents."),
    Expert: tr("Écris le titre. Tu peux ignorer les accents, la ponctuation et les mentions entre parenthèses."),
    Paroles: tr("Complète le dernier mot. Les morceaux sans paroles utilisables seront ignorés."),
    "Paroles + Expert": tr("Écris le mot manquant, sans proposition de réponse."),
    Blitz: tr("30 secondes de jeu au total, 5 secondes maximum par titre. Les pauses ne comptent pas."),
    Pixel: tr("Identifie l'album avec l'extrait et sa pochette de moins en moins pixelisée."),
    Survie: tr("Trois vies. Une erreur ou un délai dépassé coûte une vie. Les extraits raccourcissent à chaque manche."),
    Imposteur: tr("Au moins trois joueurs, chacun au casque. Discutez puis votez pour la personne qui entend un autre morceau."),
  };
  const modes = $derived((Object.keys(RULES) as Phrase[]).filter((m) => m !== "Imposteur" || g.hosting));
  const focus = (el: HTMLInputElement) => el.focus();

  function key(e: KeyboardEvent) {
    if (g.phase === "setup") return;
    if (e.key === "Escape") g.quit();
    else if (!g.expert && g.phase === "guess" && ["1", "2", "3", "4"].includes(e.key) && Number(e.key) <= g.round.choices.length) g.reveal(Number(e.key) - 1);
  }
</script>

<svelte:window onkeydown={key} />

{#snippet pick(values: number[], now: number, set: (n: number) => void, unit = "")}
  <div class="join">{#each values as n}<button aria-pressed={now === n} onclick={() => set(n)}>{n}{unit}</button>{/each}</div>
{/snippet}

<Head title={tr("Blind test")} shape="sunny" />
{#if g.guest}<Empty icon="trophy" shape="sunny" title={tr("En attente de l'hôte")} text={tr("La partie s'ouvrira automatiquement dès que l'hôte la lancera.")} />
{:else if g.preparing}<Loading /><div class="wait"><h2>{tr("Préparation des paroles…")}</h2><button class="m3-btn low" onclick={() => g.cancel()}>{tr("Annuler")}</button></div>
{:else if !g.sources}<Loading />
{:else}
  <div class="party"><Icon name="group_fill" />{#if g.hosting}<span><b>{tr("Ensemble · {players}", { players: plural(player.snap.members.length, "joueur", "joueurs") })}</b><small>{player.shared ? tr("Les invités répondront sur leur appareil.") : tr("Invite au moins un autre joueur.")} {tr("Les fichiers locaux restent réservés au mode solo.")}</small></span>{:else}<span><b>{tr("Tu joues en solo")}</b><small>{tr("Ouvre une session pour affronter tes amis.")}</small></span><a class="m3-btn" href="/together">{tr("Jouer à plusieurs")}</a>{/if}</div>

  <h2>{tr("Mode")}</h2>
  <div class="m3-chips">{#each modes as m}<button class="m3-chip" aria-pressed={g.mode === m} onclick={() => (g.mode = m)}>{tr(m)}</button>{/each}</div>
  <p class="rule">{RULES[g.mode as Phrase]}</p>
  {#if !g.challenge || player.snap.members.length >= 4}
    <div class="m3-chips">
      {#if !g.challenge}<button class="m3-chip" aria-pressed={g.faster} onclick={() => (g.faster = !g.faster)}><Icon name="timer" size={20} />{tr("−2 s par manche")}</button>{/if}
      {#if !g.hosting && !g.challenge}<button class="m3-chip" aria-pressed={g.death} onclick={() => (g.death = !g.death)}><Icon name="local_fire_department" size={20} />{tr("Mort subite")}</button>
      {:else if player.snap.members.length >= 4}<button class="m3-chip" aria-pressed={g.teams} onclick={() => (g.teams = !g.teams)}><Icon name="group" size={20} />{tr("Deux équipes")}</button>{/if}
    </div>
  {/if}

  <h2>{tr("Sur quoi ?")}</h2>
  <div class="sources">
    {#each g.sources as s, i}
      {@const n = g.available(s.tracks)}
      <button class="morph" aria-pressed={g.picked === i} onclick={() => (g.picked = i)} disabled={n < MIN_TRACKS}>
        <Shape shape={s.favorite ? "cookie12" : shapeFor(s.name)} hover="sunny" size="54px" color="var(--mark)"><span class="g"><Icon name={s.favorite ? "favorite_fill" : "queue_music"} size={26} /></span></Shape>
        <span class="n"><b class="ellipsis">{s.name}</b><small>{g.challenge === "pixel" ? plural(n, "album", "albums") : plural(n, "titre", "titres")}</small></span>
      </button>
    {/each}
  </div>

  {#if g.challenge !== "blitz"}
    <div class="two">
      <div><h2>{tr("Durée d'un extrait")}</h2>{@render pick([10, 20, 30], g.seconds, (n) => (g.seconds = n), " s")}</div>
      <div><h2>{tr("Nombre de manches")}</h2>{@render pick([5, 10, 15, 20], g.count, (n) => (g.count = n))}</div>
    </div>
  {/if}
  {#if g.playable >= MIN_TRACKS}
    <button class="m3-btn main huge start" disabled={g.hosting && !player.shared} onclick={() => g.start()}><Icon name="play_arrow" size={28} />{tr("Lancer {what}", { what: g.challenge === "blitz" ? tr("le Blitz") : plural(Math.min(g.count, g.playable), "manche", "manches") })}</button>
  {:else}<p class="rule start">{g.challenge === "pixel" ? tr("Il faut quatre albums avec des pochettes différentes.") : tr("Il faut au moins {n} titres différents assez longs. Essaie un extrait plus court.", { n: MIN_TRACKS })}</p>{/if}
{/if}

{#if g.phase !== "setup"}
  {@const round = g.round}
  <Game>
    {#snippet header()}
      <span>{#if g.phase !== "done"}{tr("Manche {n} / {total} · {points} points", { n: g.at + 1, total: g.rounds.length, points: g.total.points })}{/if}</span>
      <button class="m3-round quit" onclick={() => g.quit()} aria-label={tr("Quitter le blind test")} title={tr("Quitter (Échap)")}><Icon name="close" /></button>
    {/snippet}
    {#if g.phase === "loading"}<Loading /><h1>{tr("Écoute bien…")}</h1><p>{tr("Chargement de l'extrait")}</p>
    {:else if g.phase === "guess"}
      <Countdown left={g.left} total={g.duration} />
      <h1>{round.prompt || (g.mode === "Artistes" ? tr("Qui chante ?") : tr("Quel est ce titre ?"))}</h1>
      {#if g.expert}
        {@const ask = round.prompt ? tr("Mot manquant") : tr("Titre")}
        <form onsubmit={(e) => { e.preventDefault(); g.write(); }}><label class="m3-field"><input use:focus bind:value={g.input} aria-label={ask} placeholder={ask} maxlength="256" autocomplete="off" /></label><button class="m3-btn main" disabled={!g.input.trim()}>{tr("Valider")}</button></form>
      {:else}<Answers choices={round.choices} onpick={(i) => g.reveal(i)} />{/if}
    {:else if g.phase === "reveal"}
      {@const r = g.results[g.results.length - 1]}
      <Shape shape={shapeFor(round.track.id)} size="min(260px, 32vh)"><Art src={round.track.cover} size={360} zoom={1.08} /></Shape>
      <h1>{round.track.title}</h1><p>{round.track.artist}</p>{#if round.prompt}<h2>{round.choices[round.correct]}</h2>{/if}
      <p class="verdict" class:ok={r.ok} role="status">{r.ok ? tr("Bien joué ! +{n} points", { n: r.points }) : g.chosen === null ? tr("Temps écoulé") : tr("Raté : {answer}", { answer: g.chosen === -1 ? g.input : round.choices[g.chosen] })}</p>
      <button class="m3-btn main huge" onclick={() => g.advance()}>{g.last ? tr("Voir le score") : tr("Manche suivante")}</button>
    {:else}
      <Shape shape="verySunny" size="min(320px, 40vh)" color="var(--md-primary)" spin={30} steady><span class="score">{g.total.points}</span></Shape>
      <h1>{tr("{n} / {total} bonnes réponses", { n: g.total.correct, total: g.total.total })}</h1>
      <p>{tr("Record personnel : {n} points", { n: g.record })} · {tr("meilleure série : {n}", { n: g.total.bestStreak })}{#if g.total.averageMs !== null}{" · "}{tr("réponse en {s} s en moyenne", { s: decimal(g.total.averageMs / 1000) })}{/if}</p>
      <div><button class="m3-btn main huge" onclick={() => g.start()}>{tr("Rejouer")}</button> <button class="m3-btn huge" onclick={() => g.quit()}>{tr("Terminer")}</button></div>
    {/if}
  </Game>
{/if}

<style>
  h2 { margin: 30px 0 14px; } .rule { margin: 14px 4px; color: var(--md-on-surface-variant); } .wait { display: flex; flex-direction: column; align-items: center; gap: 16px; } .wait h2 { margin: 0; }
  .party { display: flex; align-items: center; gap: 18px; padding: 16px 18px 16px 24px; border-radius: 34px; background: var(--md-tertiary-container); color: var(--md-on-tertiary-container); } .party span { flex: 1; } .party b { display: block; font-size: 17px; font-weight: 700; } .party a { background: var(--md-on-tertiary-container); color: var(--md-tertiary-container); }
  .sources { display: grid; grid-template-columns: repeat(auto-fill, minmax(230px, 1fr)); gap: 5px; border-radius: 34px; overflow: hidden; }
  .sources button { --mark: var(--md-secondary-container); --ink: var(--md-on-secondary-container); display: flex; align-items: center; gap: 16px; min-height: 90px; padding: 0 20px; border-radius: 10px; text-align: left; background: var(--md-surface-container-high); transition: border-radius 0.4s var(--spring), background-color 0.2s, color 0.2s; }
  .sources button:hover { border-radius: 30px; } .sources button[aria-pressed="true"] { --mark: var(--md-primary); --ink: var(--md-on-primary); border-radius: 45px; background: var(--md-primary-container); color: var(--md-on-primary-container); } .sources button:disabled { opacity: 0.45; pointer-events: none; } .sources button:focus-visible { outline-offset: -4px; }
  .g { color: var(--ink); } .n { min-width: 0; } .n b { display: block; font-weight: 600; font-size: 17px; } .n small { opacity: 0.85; }
  .two { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 22px; }
  .join { display: flex; gap: 3px; } .join button { flex: 1; height: 54px; border-radius: 10px; font-weight: 700; background: var(--md-surface-container-highest); transition: border-radius 0.4s var(--spring), background-color 0.25s; } .join button:first-child { border-radius: 27px 10px 10px 27px; } .join button:last-child { border-radius: 10px 27px 27px 10px; } .join button[aria-pressed="true"] { background: var(--md-primary); color: var(--md-on-primary); border-radius: 27px; }
  .start { margin-top: 30px; } form { display: flex; gap: 8px; width: min(560px, 100%); } form .m3-field { flex: 1; min-width: 0; }
  .quit { background: var(--md-surface-container-highest); } .verdict { padding: 12px 24px; border-radius: 26px; font-size: 18px; font-weight: 700; background: var(--md-error); color: var(--md-on-error); } .verdict.ok { background: var(--md-tertiary-container); color: var(--md-on-tertiary-container); }
  .score { display: grid; place-items: center; height: 100%; font: 800 min(92px, 13vh) / 1 var(--brand); letter-spacing: -0.05em; color: var(--md-on-primary); }
  @container (max-width: 620px) { .two { grid-template-columns: 1fr; gap: 0; } }
</style>
