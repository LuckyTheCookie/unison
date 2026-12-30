<script lang="ts">
  import { tr } from "../i18n";
  import Icon from "./Icon.svelte";
  import { player } from "../player.svelte";
  let { big = false }: { big?: boolean } = $props();
  const busy = $derived(player.loading && player.playing);
</script>

<!-- Un groupe de boutons : celui qu'on presse s'élargit, ses voisins s'écrasent. -->
<div class="keys" class:big class:playing={player.playing}>
  <button class="side" aria-pressed={player.snap.shuffle} aria-label={tr("Aléatoire")} onclick={() => player.cmd({ t: "shuffle", on: !player.snap.shuffle })}><Icon name="shuffle" size={big ? 26 : 22} /></button>
  <button aria-label={tr("Précédent")} onclick={() => player.cmd({ t: "previous" })}><Icon name="skip_previous" size={big ? 36 : 26} /></button>
  <button class="play" aria-label={player.playing ? tr("Pause") : tr("Lecture")} disabled={!player.current} onclick={() => player.toggle()}>
    {#if busy}<span class="wait"></span>{:else}<Icon name={player.playing ? "pause" : "play_arrow"} size={big ? 50 : 32} />{/if}
  </button>
  <button aria-label={tr("Suivant")} onclick={() => player.cmd({ t: "skip" })}><Icon name="skip_next" size={big ? 36 : 26} /></button>
  <button class="side" aria-pressed={player.snap.repeat !== "OFF"} aria-label={tr("Répéter")} onclick={() => player.cycleRepeat()}><Icon name={player.snap.repeat === "ONE" ? "repeat_one" : "repeat"} size={big ? 26 : 22} /></button>
</div>

<style>
  .keys { display: flex; gap: 5px; width: 100%; max-width: 390px; --h: 50px; --ink: var(--md-on-primary-container); --paper: var(--md-primary-container); }
  button { flex: 1 1 0; min-width: 0; height: var(--h); border-radius: calc(var(--h) / 2); display: grid; place-items: center; color: inherit;
    background: color-mix(in srgb, var(--ink) 14%, transparent); transition: flex-grow 0.4s var(--spring), border-radius 0.4s var(--spring), background-color 0.2s; }
  button:hover { background: color-mix(in srgb, var(--ink) 24%, transparent); }
  .side { flex-grow: 0.72; }
  .side[aria-pressed="true"] { background: var(--ink); color: var(--paper); border-radius: 15px; }
  .play { flex-grow: 1.7; background: var(--ink); color: var(--paper); }
  .play:hover { background: color-mix(in srgb, var(--ink) 88%, var(--paper)); }
  .playing .play { border-radius: 16px; }
  .play:disabled { opacity: 0.4; pointer-events: none; }
  button:active { flex-grow: 1.45; border-radius: 12px; } .play:active { flex-grow: 2.1; }

  .big { gap: 7px; max-width: 540px; --h: 84px; }
  .big button { background: var(--md-secondary-container); color: var(--md-on-secondary-container); }
  .big button:hover { background: color-mix(in srgb, var(--md-secondary-container) 86%, white); }
  .big .side { background: var(--md-surface-container-high); color: var(--md-on-surface-variant); }
  .big .side[aria-pressed="true"] { background: var(--md-tertiary); color: var(--md-on-tertiary); border-radius: 22px; }
  .big .play { background: var(--md-primary); color: var(--md-on-primary); }
  .big .play:hover { background: color-mix(in srgb, var(--md-primary) 88%, white); }
  .big.playing .play { border-radius: 28px; }
  .big button:active { border-radius: 18px; }
  @media (max-height: 760px) { .big { --h: 68px; } }

  .wait { width: 24px; height: 24px; background: currentColor; animation: wait 2.4s linear infinite; border-radius: 30%; }
  @keyframes wait { 25% { border-radius: 50%; } 50% { transform: rotate(180deg); border-radius: 30%; } 75% { border-radius: 50%; } 100% { transform: rotate(360deg); } }
</style>
