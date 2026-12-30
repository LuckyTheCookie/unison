<script lang="ts">
  import { tr } from "../i18n";
  import { tick, type Snippet } from "svelte";
  import Icon from "./Icon.svelte";
  import TrackRow from "./TrackRow.svelte";
  import { player } from "../player.svelte";
  import { Progressive } from "../progressive.svelte";
  import { selection, type Removal } from "../selection.svelte";
  import { matchingIndices } from "../trackSearch";
  import type { PlayContext, Track } from "../types";

  /**
   * Une liste de titres d'un seul bloc. Seul son début est dans la page, la suite arrive en défilant ; [search] ajoute
   * une recherche dans la liste. [keyOf] distingue deux fois le même titre.
   */
  let { tracks, ctx = null, search = false, showAlbum = false, showCover = true, showPlayNext = false, keyOf = (i) => tracks[i].id + i, extra, removal, note, onplay, end }: {
    tracks: Track[]; ctx?: PlayContext | null; search?: boolean; showAlbum?: boolean; showCover?: boolean; showPlayNext?: boolean; keyOf?: (i: number) => string | number;
    extra?: (i: number) => { label: string; run: () => void; danger?: boolean }[]; removal?: (i: number) => Removal; note?: (i: number) => string;
    onplay?: (i: number) => void; end?: Snippet<[number]>;
  } = $props();
  let query = $state("");
  let open = $state(false);
  let input = $state<HTMLInputElement>();
  let toggle = $state<HTMLButtonElement>();

  const indices = $derived(matchingIndices(tracks, query));
  const progressive = new Progressive();
  const shown = $derived(indices.length > progressive.limit ? indices.slice(0, progressive.limit) : indices);
  $effect(() => { query; progressive.reset(); });
  // « Tout sélectionner » demandé après l'ouverture de la liste : elle s'affiche en entier pour que tout soit choisi.
  let askedAll = selection.showAllRequests;
  $effect(() => {
    const n = selection.showAllRequests;
    if (n !== askedAll) { askedAll = n; progressive.showAll(); }
  });

  async function change(show: boolean) {
    open = show;
    query = "";
    await tick();
    if (show) input?.focus();
    else toggle?.focus();
  }
</script>

{#if search && tracks.length > 1}
  <div class="search">
    {#if open}
      <label class="m3-field"><Icon name="search" /><input bind:this={input} bind:value={query} placeholder={tr("Titre, artiste ou album")} aria-label={tr("Rechercher dans cette liste")} onkeydown={(e) => { if (e.key === "Escape") { e.stopPropagation(); change(false); } }} />
        <span aria-live="polite">{indices.length} / {tracks.length}</span><button class="m3-round" onclick={() => change(false)} aria-label={tr("Fermer la recherche")}><Icon name="close" size={22} /></button></label>
    {:else}<button class="m3-btn low" bind:this={toggle} onclick={() => change(true)}><Icon name="search" size={22} />{tr("Rechercher dans la liste")}</button>{/if}
  </div>
{/if}
{#if shown.length}
  <div class="m3-list" role="grid">
    {#each shown as i (keyOf(i))}
      {#snippet tail()}{@render end?.(i)}{/snippet}
      <TrackRow track={tracks[i]} index={i} {showAlbum} {showCover} {showPlayNext} extra={extra?.(i)} removal={removal?.(i)} note={note?.(i)} onplay={() => (onplay ? onplay(i) : player.play(tracks, i, ctx))} end={end ? tail : undefined} />
    {/each}
  </div>
{:else if tracks.length}<p>{tr("Aucun titre ne correspond à cette recherche.")}</p>{/if}
{#if shown.length < indices.length}<div style="height:1px" use:progressive.sentinel></div>{/if}

<style>
  .search { display: flex; margin-bottom: 14px; min-height: 52px; align-items: center; } .search .m3-field { width: min(560px, 100%); } span { font-weight: 600; font-size: 14px; white-space: nowrap; }
  p { padding: 24px 8px; color: var(--md-on-surface-variant); }
</style>
