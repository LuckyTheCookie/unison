<script lang="ts">
  import { tr } from "../i18n";
  import * as api from "../api";
  import { player } from "../player.svelte";
  import Icon from "./Icon.svelte";
  import Shape from "./Shape.svelte";

  const PRESETS = [5, 15, 30, 45, 60];
  const MAX = 720;
  let custom = $state("");
  let now = $state(Date.now());
  const timer = $derived(player.sleep);
  const left = $derived(timer?.endsAtMs ? Math.max(0, timer.endsAtMs - now) : null);
  // À plusieurs, une pause couperait tout le monde.
  const alone = $derived(!player.shared && player.together.state === "idle");

  $effect(() => {
    if (!timer?.endsAtMs) return;
    now = Date.now();
    const id = setInterval(() => (now = Date.now()), 1000);
    return () => clearInterval(id);
  });

  function clock(ms: number) {
    const s = Math.ceil(ms / 1000), h = Math.floor(s / 3600);
    return `${h ? `${h}:` : ""}${String(Math.floor((s % 3600) / 60)).padStart(h ? 2 : 1, "0")}:${String(s % 60).padStart(2, "0")}`;
  }

  async function start(minutes: number | null) {
    if (!(await api.setSleepTimer(minutes))) return player.toast(tr("Le minuteur n'est disponible qu'en écoute seul"));
    player.toast(minutes === null ? tr("La musique s'arrêtera à la fin du titre") : tr("La musique s'arrêtera dans {m} min", { m: minutes }));
  }
  function submit(e: SubmitEvent) {
    e.preventDefault();
    const m = Math.min(MAX, Math.floor(Number(custom)));
    if (m >= 1) { start(m); custom = ""; }
  }
  function stop() { api.cancelSleepTimer(); player.toast(tr("Minuteur désactivé")); }
</script>

<div class="sleep">
  {#if !alone}
    <p>{tr("Le minuteur n'est disponible qu'en écoute seul : une pause couperait la musique de tout le monde.")}</p>
  {:else}
    <div class="clock"><Shape shape={timer ? "cookie12" : "cookie9"} size="190px" color={timer ? "var(--md-primary)" : "var(--md-surface-container-highest)"} spin={timer ? 40 : 0} steady>
      <span class="face" class:on={!!timer}>{#if timer}{#if left === null}<small>{tr("Fin du titre")}</small>{:else}{clock(left)}{/if}{:else}<Icon name="bedtime" size={64} />{/if}</span>
    </Shape></div>
    <div class="presets">
      {#each PRESETS as m}<button class="m3-btn low" onclick={() => start(m)}>{m === 60 ? tr("1 heure") : tr("{m} min", { m })}</button>{/each}
      <button class="m3-btn low" onclick={() => start(null)}>{tr("Fin du titre")}</button>
    </div>
    <form onsubmit={submit}><input type="number" min="1" max={MAX} bind:value={custom} placeholder={tr("Autre durée (min)")} aria-label={tr("Durée en minutes")} /><button class="m3-btn main" type="submit">{tr("Lancer")}</button></form>
    {#if timer}<button class="m3-btn" onclick={stop}>{tr("Désactiver le minuteur")}</button>{/if}
  {/if}
</div>

<style>
  .sleep { height: 100%; overflow: hidden auto; scrollbar-width: none; display: flex; flex-direction: column; gap: 14px; }
  .clock { display: grid; place-items: center; padding: 8px 0; }
  .face { display: grid; place-items: center; width: 100%; height: 100%; color: var(--md-on-surface-variant); font: 800 46px/1 var(--brand); letter-spacing: -0.03em; font-feature-settings: "tnum"; } .face.on { color: var(--md-on-primary); } .face small { font-size: 26px; }
  .presets { display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 6px; } .presets button { padding: 0 8px; }
  form { display: flex; gap: 6px; } input { flex: 1; min-width: 0; height: 48px; border: 0; outline-offset: 0; border-radius: 24px; padding: 0 20px; background: var(--md-surface-container-highest); user-select: text; appearance: textfield; } input:focus { box-shadow: inset 0 0 0 3px var(--md-primary); } input::-webkit-inner-spin-button { appearance: none; } input::placeholder { color: var(--md-on-surface-variant); }
  p { padding: 0 6px; color: var(--md-on-surface-variant); }
</style>
