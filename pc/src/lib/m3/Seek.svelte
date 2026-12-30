<script lang="ts">
  import { tr } from "../i18n";
  import { untrack } from "svelte";
  import { player } from "../player.svelte";
  import { duration } from "../format";
  /** Faux quand la barre n'est pas à l'écran : elle ne se met plus à jour. */
  let { active = true }: { active?: boolean } = $props();
  let bar: HTMLDivElement;
  let width = $state(400);
  let pos = $state(0);
  let drag = $state<number | null>(null);
  const total = $derived(player.current?.durationMs ?? 0);
  const at = $derived(drag ?? pos);
  const part = $derived(total > 0 ? Math.min(1, Math.max(0, at / total)) : 0);

  // La barre n'avance que d'une fraction de point à la fois : quelques mesures par seconde suffisent, la vague est animée par le CSS.
  $effect(() => {
    if (!active) return;
    player.current?.id;
    const update = () => { pos = player.position(); };
    untrack(update);
    const id = setInterval(update, 200);
    return () => clearInterval(id);
  });

  function read(e: PointerEvent) {
    const r = bar.getBoundingClientRect();
    return Math.min(1, Math.max(0, (e.clientX - r.left) / r.width)) * total;
  }
  function down(e: PointerEvent) { if (!total) return; bar.setPointerCapture(e.pointerId); drag = read(e); }
  function move(e: PointerEvent) { if (drag !== null) drag = read(e); }
  function up() { if (drag === null) return; pos = drag; player.seek(drag); drag = null; }
  function key(e: KeyboardEvent) {
    if (e.ctrlKey || e.altKey || e.metaKey) return;
    const by = { ArrowRight: 5000, ArrowUp: 5000, ArrowLeft: -5000, ArrowDown: -5000 }[e.key];
    if (!by || !total) return;
    e.preventDefault();
    pos = Math.min(total, Math.max(0, player.position() + by));
    player.seek(pos);
  }
  const WAVE = "M0 14" + "c7-11 13-11 20 0s13 11 20 0".repeat(60);
</script>

<div class="seek">
  <span class="time">{duration(at)}</span>
  <div class="bar" class:drag={drag !== null} class:flat={!player.playing || player.loading} bind:this={bar} bind:clientWidth={width} style="--x:{(part * width).toFixed(1)}px"
    role="slider" tabindex="0" aria-label={tr("Position")} aria-valuemin={0} aria-valuenow={Math.round(at)} aria-valuemax={total || 1} aria-valuetext={duration(at)}
    onpointerdown={down} onpointermove={move} onpointerup={up} onpointercancel={() => (drag = null)} onkeydown={key}>
    <span class="done"><svg viewBox="0 0 2400 28" width="2400" height="28"><path d={WAVE} /></svg></span>
    <span class="rest"></span>
    <span class="grip"></span>
  </div>
  <span class="time">{duration(total)}</span>
</div>

<style>
  .seek { display: flex; align-items: center; gap: 12px; width: 100%; font-size: 13px; font-weight: 700; font-feature-settings: "tnum"; }
  .time { min-width: 34px; } .time:last-child { text-align: right; }
  .bar { position: relative; flex: 1; min-width: 0; height: 28px; cursor: pointer; touch-action: none; }
  .done { position: absolute; inset: 0 auto 0 0; width: max(0px, calc(var(--x) - 7px)); overflow: hidden; }
  svg { position: absolute; left: 0; top: 0; fill: none; stroke: currentColor; stroke-width: 5; stroke-linecap: round; animation: flow 1.6s linear infinite; will-change: transform; }
  path { transform-origin: 0 14px; transition: transform 0.5s var(--soft); vector-effect: non-scaling-stroke; }
  .flat path, .drag path { transform: scaleY(0); }
  .flat svg { animation-play-state: paused; }
  @keyframes flow { to { transform: translateX(-40px); } }
  .rest { position: absolute; left: calc(var(--x) + 7px); right: 0; top: 11.5px; height: 5px; border-radius: 3px; background: currentColor; opacity: 0.28; }
  .grip { position: absolute; left: 0; top: 3px; width: 5px; height: 22px; margin-left: -2.5px; border-radius: 3px; background: currentColor; transform: translateX(var(--x)); transition: scale 0.3s var(--spring); }
  .bar:hover .grip, .drag .grip { scale: 1.4 1.2; }
</style>
