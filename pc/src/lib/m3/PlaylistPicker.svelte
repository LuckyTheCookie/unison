<script lang="ts">
  import { tr } from "../i18n";
  import * as api from "../api";
  import Icon from "./Icon.svelte";
  import { player } from "../player.svelte";
  import { plural } from "../format";
  import type { PlaylistSummary, Track } from "../types";

  /** Le bouton « Ajouter à une playlist » d'un album ou d'une sélection, et la liste qu'il ouvre. */
  let { tracks, album, above = false, big = false, onchoose }: { tracks: Track[]; album?: string; above?: boolean; big?: boolean; onchoose?: () => void } = $props();
  let root: HTMLDivElement;
  let lists = $state<Promise<PlaylistSummary[]> | null>(null);
  const label = $derived(album ? tr("Ajouter l'album à une playlist") : tr("Ajouter à une playlist"));

  async function choose(pid?: number) {
    const items = tracks;
    const name = (album || items[0].title).slice(0, 40);
    lists = null;
    onchoose?.();
    try {
      const target = pid ?? (await api.createPlaylist(name));
      const n = await api.addToPlaylist(target, items);
      if (pid === undefined) player.toast(tr("Playlist « {name} » créée", { name }));
      else player.toast(n ? tr("{tracks} dans la playlist", { tracks: plural(n, "titre", "titres") }) : tr("Déjà dans la playlist"));
    } catch (e) { player.toast(String(e)); }
  }
</script>

<svelte:window onpointerdown={(e) => { if (lists && !root.contains(e.target as Node)) lists = null; }} onkeydown={(e) => { if (e.key === "Escape") lists = null; }} />

<div class="picker" bind:this={root}>
  <button class={big ? "m3-btn low huge icon" : "m3-round"} onclick={() => (lists = lists ? null : api.playlists())} aria-label={label} title={label} aria-expanded={!!lists} disabled={!tracks.length}><Icon name="playlist_add" size={big ? 26 : 24} /></button>
  {#if lists}
    <div class="m3-menu" class:above>
      <button onclick={() => choose()}><Icon name="add" size={22} />{tr("Nouvelle playlist")}</button>
      {#await lists}<p>{tr("Chargement…")}</p>
      {:then all}{#each all as p (p.pid)}<button onclick={() => choose(p.pid)}><Icon name="queue_music" size={22} /><span class="ellipsis">{p.name}</span><small>{p.count}</small></button>{/each}
      {:catch}<p>{tr("Impossible de charger les playlists.")}</p>{/await}
    </div>
  {/if}
</div>

<style>
  .picker { position: relative; }
  .m3-menu { position: absolute; z-index: 30; top: calc(100% + 8px); left: 0; width: 280px; max-height: 320px; } .above { top: auto; bottom: calc(100% + 16px); left: 50%; translate: -50%; }
  p { padding: 12px 16px; color: var(--md-on-surface-variant); }
</style>
