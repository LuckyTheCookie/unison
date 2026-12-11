<script lang="ts">
  import { SkipBack, SkipForward, Play, Pause, X } from "@lucide/svelte";
  import * as api from "$lib/api";
  import Cover from "$lib/components/Cover.svelte";
  import Slider from "$lib/components/Slider.svelte";
  import { duration } from "$lib/format";

  let {
    device,
    others,
    onpick,
    onclose,
  }: {
    device: api.RemoteDevice & { track: NonNullable<api.RemoteDevice["track"]> };
    /** Les appareils qu'on peut piloter, celui-ci compris : un sélecteur apparaît s'il y en a plusieurs. */
    others: { id: string; name: string }[];
    onpick: (id: string) => void;
    onclose: () => void;
  } = $props();
  let scrub = $state<number | null>(null);

  const send = (action: api.RemoteAction) => api.remoteSend(device.id, action);
  const listenHere = () => api.resumePlay({ device: device.id, track: device.track, positionMs: device.positionMs });
</script>

<div class="remote glass">
  {#if others.length > 1}
    <div class="devices">
      {#each others as o (o.id)}
        <button class="chip small-chip" class:active={o.id === device.id} onclick={() => onpick(o.id)}>{o.name}</button>
      {/each}
    </div>
  {/if}
  <div class="head">
    <Cover src={device.track.cover} size="46px" radius={12} />
    <div class="text">
      <div class="muted small">{device.playing ? "En cours" : "En pause"} sur {device.name}</div>
      <div class="title">{device.track.title} <span class="muted">· {device.track.artist}</span></div>
    </div>
    <button class="icon-btn close" aria-label="Masquer" onclick={onclose}><X size={18} /></button>
  </div>
  <div class="progress">
    <span class="time">{duration(scrub ?? device.positionMs)}</span>
    <Slider value={device.positionMs} max={device.track.durationMs || 1} oninput={(v) => (scrub = v)}
      onchange={(v) => { scrub = null; send({ action: "seek", positionMs: Math.round(v) }); }} />
    <span class="time r">{duration(device.track.durationMs)}</span>
  </div>
  <div class="buttons">
    <button class="icon-btn" aria-label="Précédent" onclick={() => send({ action: "previous" })}><SkipBack size={20} fill="currentColor" /></button>
    <button class="icon-btn" aria-label={device.playing ? "Pause" : "Lecture"} onclick={() => send({ action: device.playing ? "pause" : "play" })}>
      {#if device.playing}<Pause size={22} fill="currentColor" />{:else}<Play size={22} fill="currentColor" />{/if}
    </button>
    <button class="icon-btn" aria-label="Suivant" onclick={() => send({ action: "next" })}><SkipForward size={20} fill="currentColor" /></button>
    <!-- A file on the other device's disk cannot be played here; it can still be controlled. -->
    {#if !device.track.id.startsWith("local:")}<button class="btn primary" onclick={listenHere}>Écouter ici</button>{/if}
  </div>
</div>

<style>
  .remote { position: fixed; z-index: 31; right: 16px; bottom: calc(var(--player-h) + 28px); width: min(380px, calc(100vw - var(--sidebar) - 40px)); display: flex; flex-direction: column; gap: 10px; padding: 12px; border-radius: 20px; }
  .devices { display: flex; gap: 6px; flex-wrap: wrap; }
  .small-chip { font-size: 12px; padding: 4px 10px; }
  .head { display: flex; align-items: center; gap: 12px; }
  .text { min-width: 0; flex: 1; }
  .close { align-self: flex-start; }
  .small { font-size: 12px; }
  .title { font-weight: 650; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .progress { display: flex; align-items: center; gap: 10px; }
  .time { font-size: 12px; font-variant-numeric: tabular-nums; color: var(--muted); width: 36px; }
  .r { text-align: right; }
  .buttons { display: flex; align-items: center; gap: 8px; }
  .buttons .btn { margin-left: auto; }
</style>
