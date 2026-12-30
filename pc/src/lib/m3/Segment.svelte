<script lang="ts">
  import Art from "./Art.svelte";
  import Icon from "./Icon.svelte";
  import Shape from "./Shape.svelte";
  import { shapeFor } from "./shapes";
  import { player } from "../player.svelte";
  import { menu } from "../ui.svelte";
  import { duration } from "../format";
  import type { Track } from "../types";
  /** Un titre dans un bloc segmenté : plein et découpé dans sa forme quand c'est lui qui joue. */
  let { track, onplay }: { track: Track; onplay: () => void } = $props();
  const now = $derived(player.current?.id === track.id);
  const fav = $derived(player.isFav(track.id));
</script>

<div class="seg" class:now role="group" aria-label="{track.title}, {track.artist}" oncontextmenu={(e) => menu.show(e, track)}>
  <button class="main" onclick={onplay} aria-label="Lire {track.title}">
    {#if now}<Shape shape={shapeFor(track.id)} size="52px"><Art src={track.cover} size={120} /></Shape>{:else}<span class="art"><Art src={track.cover} size={120} /></span>{/if}
    <span class="n"><b class="ellipsis">{track.title}</b><small class="ellipsis">{track.artist}</small></span>
  </button>
  <button class="m3-round act" class:fav aria-pressed={fav} aria-label="Favori" onclick={() => player.toggleFav(track)}><Icon name={fav ? "favorite_fill" : "favorite"} size={22} /></button>
  <button class="m3-round act" aria-label="Plus d'actions pour {track.title}" onclick={(e) => menu.show(e, track)}><Icon name="more_vert" size={22} /></button>
  {#if track.durationMs > 0}<time>{duration(track.durationMs)}</time>{/if}
</div>

<style>
  .seg { display: flex; align-items: center; gap: 2px; height: 68px; padding: 0 16px 0 10px; background: var(--md-surface-container-high); transition: background-color 0.2s, border-radius 0.35s var(--soft); }
  .seg:hover { background: var(--md-surface-container-highest); }
  :global(.m3-list) > .seg.now { background: var(--md-primary-container); color: var(--md-on-primary-container); border-radius: 34px; }
  .main { display: flex; align-items: center; gap: 14px; flex: 1; min-width: 0; height: 100%; text-align: left; border-radius: 24px; }
  .art { width: 48px; height: 48px; margin: 0 2px; border-radius: 14px; overflow: hidden; flex: none; }
  .n { min-width: 0; display: flex; flex-direction: column; } b { font-weight: 600; font-size: 16px; } small { font-size: 14px; color: var(--md-on-surface-variant); }
  time { min-width: 40px; text-align: right; font-size: 14px; font-weight: 700; font-feature-settings: "tnum"; color: var(--md-on-surface-variant); }
  .now small, .now time { color: inherit; }
  .act { width: 40px; height: 40px; opacity: 0; } .seg:is(:hover, :focus-within) .act, .fav { opacity: 1; } .fav { color: var(--md-primary); } .now .fav { color: inherit; }
</style>
