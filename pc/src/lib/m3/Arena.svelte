<script lang="ts">
  import { native, tr } from "../i18n";
  import { onMount } from "svelte";
  import { invoke } from "@tauri-apps/api/core";
  import { togetherLeave } from "../api";
  import PixelCover from "../components/PixelCover.svelte";
  import { player } from "../player.svelte";
  import type { BlindScore, SharedGame } from "../types";
  import Answers from "./Answers.svelte";
  import Art from "./Art.svelte";
  import Countdown from "./Countdown.svelte";
  import Game from "./Game.svelte";
  import Icon from "./Icon.svelte";
  import Loading from "./Loading.svelte";
  import Shape from "./Shape.svelte";
  import { dialog } from "./question.svelte";
  import { shapeFor } from "./shapes";

  /** Une partie de blind test à plusieurs, ou un défi (Blitz, Pixel, Survie) : l'hôte décide de tout, on affiche et on répond. */
  let { game }: { game: SharedGame } = $props();
  let me = $state("");
  let now = $state(0);
  let input = $state("");
  let pending = $state<number | null>(null);
  const hosting = $derived(player.together.state === "hosting" || player.together.state === "idle");
  const round = $derived(game.rounds[game.round]);
  const mine = $derived(game.guesses.find((g) => g.memberId === me));
  const lives = $derived(3 - (game.scores.find((s) => s.memberId === me)?.history.filter((ok) => !ok).length ?? 0));
  const out = $derived(game.config.challenge === "survival" && lives <= 0);
  const ready = $derived(!out && game.phase === "GUESS" && now >= game.roundStartMs && now < game.deadlineMs);
  const remaining = $derived(Math.max(0, game.deadlineMs - now));
  const clip = $derived(game.deadlineMs - game.roundStartMs);
  const average = (s: BlindScore) => (s.correct ? Math.floor(s.correctTimeMs / s.correct) : Infinity);
  const ranking = $derived([...game.scores].sort((a, b) => b.points - a.points || b.correct - a.correct || average(a) - average(b)));
  const teams = $derived(["A", "B"].map((label, index) => {
    const members = game.scores.filter((_, i) => i % 2 === index);
    return { label, members, points: members.reduce((sum, s) => sum + s.points, 0) / Math.max(1, members.length) };
  }).sort((a, b) => b.points - a.points));

  onMount(() => {
    let offset = 0;
    async function sync() {
      const [id, hostTime] = await invoke<[string, number]>("blind_context");
      me = id;
      offset = hostTime - performance.now();
      now = hostTime;
    }
    player.nowPlayingOpen = false;
    sync();
    const clock = setInterval(() => { if (me) now = performance.now() + offset; }, 80);
    const refresh = setInterval(sync, 3000);
    return () => { clearInterval(clock); clearInterval(refresh); };
  });

  $effect(() => { if (game.roundStartMs) { input = ""; pending = null; } });
  const focus = (el: HTMLInputElement) => el.focus();

  async function answer(choice: number) {
    if (!ready || !me || mine || pending !== null) return;
    const text = game.config.expert ? input.trim() : undefined;
    if (game.config.expert && !text) return;
    pending = choice;
    try { await player.cmd({ t: "blindAnswer", round: game.round, choice, text }); } catch (e) { pending = null; player.toast(String(e)); }
  }
  function key(e: KeyboardEvent) {
    if (!game.config.expert && !e.repeat && !e.ctrlKey && !e.altKey && !e.metaKey && /^[1-9]$/.test(e.key) && Number(e.key) <= (round?.choices.length ?? 0)) answer(Number(e.key) - 1);
  }
  async function leave() {
    const title = !hosting ? tr("Quitter la session ?") : player.shared ? tr("Arrêter la partie pour tout le monde ?") : tr("Arrêter la partie ?");
    if (game.phase !== "DONE" && !(await dialog.ask({ title, yes: hosting ? tr("Arrêter") : tr("Quitter") }))) return;
    if (hosting) await invoke("shared_blind_end");
    else await togetherLeave();
  }
</script>

<svelte:window onkeydown={key} />

<div class="arena">
  <Game>
    {#snippet header()}
      <span class="who"><Icon name="group_fill" />{player.shared ? `${tr("Ensemble")} · ${player.snap.members.length}` : tr("Solo")}</span>
      <span>{game.phase === "DONE" ? tr("Résultats") : tr("Manche {n} / {total}", { n: game.round + 1, total: game.rounds.length })}</span>
      <button class="m3-btn low" onclick={leave}>{hosting ? (game.phase === "DONE" ? tr("Terminer") : tr("Arrêter")) : tr("Quitter la session")}</button>
    {/snippet}

    {#if game.phase === "DONE"}
      <Shape shape="verySunny" size="min(260px, 34vh)" color="var(--md-primary)" spin={30} steady><span class="cup"><Icon name="trophy" size={96} /></span></Shape>
      {#if game.config.teams}
        <h1>{tr("Équipe {team}", { team: teams[0].label })}</h1>
        {#each teams as t}<p><b>{tr("Équipe {team} · {n} points en moyenne", { team: t.label, n: Math.floor(t.points) })}</b><br />{t.members.map((s) => s.name).join(", ")}</p>{/each}
      {:else if ranking.length}<h1>{ranking[0].name}</h1><p>{tr("{n} points", { n: ranking[0].points })}</p>{/if}
      {#if !hosting}<p>{tr("L'hôte peut relancer une partie.")}</p>{/if}
    {:else if !round || !me}<Loading /><h1>{tr("Synchronisation…")}</h1>
    {:else if game.phase === "GUESS"}
      {#if now < game.roundStartMs}<Countdown left={game.roundStartMs - now} total={0} size={240} /><h1>{tr("Prêt à jouer ?")}</h1>
      {:else}
        {#if game.config.challenge === "survival"}<span class="tag">{#if out}{tr("Éliminé · spectateur")}{:else}{#each [1, 2, 3] as l}<Icon name={l <= lives ? "favorite_fill" : "favorite"} size={22} />{/each}{/if}</span>{/if}
        {#if game.config.challenge === "blitz"}<span class="tag">{tr("Blitz · {s} s", { s: Math.max(0, Math.ceil((30000 - game.blitzUsedMs - clip + remaining) / 1000)) })}</span>{/if}
        <div class="line">{#if game.config.challenge === "pixel"}<PixelCover src={round.track.cover} progress={1 - remaining / clip} />{/if}<Countdown left={remaining} total={clip} size={game.config.challenge === "pixel" ? 130 : 170} /></div>
        <h1>{game.config.challenge === "pixel" ? tr("Quel album ?") : native(round.prompt ?? "") || (game.config.artistOnly ? tr("Qui chante ?") : tr("Quel est ce titre ?"))}</h1>
        {#if game.config.expert}
          {@const ask = round.prompt ? tr("Mot manquant") : tr("Titre")}
          {#if ready && !mine}<form onsubmit={(e) => { e.preventDefault(); answer(-1); }}><label class="m3-field"><input use:focus bind:value={input} maxlength="256" placeholder={ask} aria-label={ask} autocomplete="off" /></label><button class="m3-btn main" disabled={!input.trim() || pending !== null}>{tr("Valider")}</button></form>{/if}
        {:else}<Answers choices={round.choices} chosen={mine?.choice ?? pending} disabled={!ready || !!mine || pending !== null} onpick={answer} />{/if}
        <p aria-live="polite">{mine ? `${tr("Réponse envoyée")} · ` : ""}{tr("{n} / {total} réponses", { n: game.guesses.length, total: player.snap.members.length })}</p>
      {/if}
    {:else}
      <Shape shape={shapeFor(round.track.id)} size="min(230px, 30vh)"><Art src={round.track.cover} size={360} zoom={1.08} /></Shape>
      {#if game.config.challenge === "pixel"}<h2>{round.track.album}</h2>{/if}
      <h1>{round.track.title}</h1><p>{round.track.artist}</p>{#if round.prompt}<h2>{round.choices[round.correct]}</h2>{/if}
      <span class="tag" class:bad={!mine?.points}>{mine?.points ? tr("+{n} points", { n: mine.points }) : mine ? tr("Raté") : tr("Temps écoulé")}</span>
      <p>{tr("Suite dans {s} s", { s: Math.ceil(remaining / 1000) })}</p>
    {/if}

    {#snippet side()}
      <h2>{tr("Classement")}</h2>
      <div class="m3-list">
        {#each ranking as s, i (s.memberId)}
          <div class="score" class:self={s.memberId === me}><Shape shape={i ? "circle" : "sunny"} size="44px" color={i ? "var(--md-surface-container-highest)" : "var(--md-tertiary)"}><b class:first={!i}>{i + 1}</b></Shape>
            <span class="n"><span class="ellipsis">{s.name}{s.memberId === me ? ` ${tr("(toi)")}` : ""}</span><small>{#if game.config.teams}{tr("Équipe {team}", { team: game.scores.indexOf(s) % 2 ? "B" : "A" })} · {/if}{tr("{n} / {total} correctes", { n: s.correct, total: s.history.length })}</small></span><strong>{s.points}</strong></div>
        {/each}
      </div>
    {/snippet}
  </Game>
</div>

<style>
  .arena :global(.game) { z-index: 150; } .who { display: flex; align-items: center; gap: 10px; }
  .cup { display: grid; place-items: center; height: 100%; color: var(--md-on-primary); } .line { display: flex; align-items: center; justify-content: center; gap: 30px; width: 100%; } .line :global(.count) { width: auto; flex: 0 1 560px; }
  .tag { display: flex; align-items: center; gap: 6px; padding: 10px 22px; border-radius: 24px; font-weight: 700; font-size: 17px; background: var(--md-tertiary-container); color: var(--md-on-tertiary-container); } .bad { background: var(--md-error); color: var(--md-on-error); }
  form { display: flex; gap: 8px; width: min(560px, 100%); } form .m3-field { flex: 1; min-width: 0; }
  h2 + .m3-list { margin-top: 14px; } .score { display: flex; align-items: center; gap: 14px; padding: 12px 18px 12px 12px; background: var(--md-surface-container-high); } .self { background: var(--md-primary-container); color: var(--md-on-primary-container); } .score b { font: 800 18px/1 var(--brand); color: var(--md-on-surface); } .score .first { color: var(--md-on-tertiary); }
  .n { flex: 1; min-width: 0; display: flex; flex-direction: column; font-weight: 600; } small { font-weight: 500; opacity: 0.8; } strong { font: 800 22px/1 var(--brand); }
</style>
