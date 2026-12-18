<script lang="ts">
  import { Heart, ListMusic, Download, Smartphone, Sparkles, Trophy, ChevronRight, Search, Plus } from "@lucide/svelte";
  import { goto } from "$app/navigation";
  import * as api from "$lib/api";
  import { player } from "$lib/player.svelte";
  import { plural } from "$lib/format";
  import { ios } from "$lib/platform";
  import Cover from "$lib/components/Cover.svelte";
  import Card from "$lib/components/Card.svelte";
  import Shelf from "$lib/components/Shelf.svelte";
  import type { PlaylistSummary, Saved, Subscription } from "$lib/types";

  // L'onglet Bibliothèque du téléphone, comme sur Android : les listes de l'appli, les playlists, les artistes suivis
  // et ce qui est enregistré. Sur ordinateur, ces entrées sont dans la barre latérale.
  let favs = $state(0);
  let dls = $state({ done: 0, pending: 0 });
  let lists = $state<PlaylistSummary[]>([]);
  let saved = $state<Saved[]>([]);
  let artists = $state<Subscription[]>([]);
  let naming = $state(false);
  let name = $state("");

  $effect(() => {
    player.libraryVersion;
    api.favorites().then((v) => (favs = v.length)).catch(() => {});
    api.playlists().then((v) => (lists = v)).catch(() => {});
    api.saved().then((v) => (saved = v)).catch(() => {});
    api.subscriptions().then((v) => (artists = v)).catch(() => {});
    api.downloads().then((v) => {
      const done = v.filter((d) => d.state === 3).length;
      dls = { done, pending: v.filter((d) => d.state < 3).length };
    }).catch(() => {});
  });

  async function create() {
    if (!name.trim()) return;
    const pid = await api.createPlaylist(name.trim());
    name = ""; naming = false;
    goto(`/playlist/${pid}`);
  }

  // Pochettes dessinées des listes de l'appli : mêmes dégradés que sur Android.
  const FAV = "linear-gradient(135deg, #7a4dff, #2a1b5e)";
  const DL = "linear-gradient(135deg, #2f80ed, #0f2a4d)";
  const FILES = "linear-gradient(135deg, #d9822b, #4a2408)";
  const LIST = "linear-gradient(135deg, #4a4f6a, #1b1d2a)";
  const WRAPPED = "linear-gradient(135deg, #5b3df5, #c43d8c)";
  const BLIND = "linear-gradient(135deg, #1fa39a, #0e3b46)";
</script>

{#snippet row(href: string, title: string, subtitle: string, bg: string, Icon: typeof Heart)}
  <a class="row" {href}>
    <span class="gen" style="background:{bg}"><Icon size={24} fill={Icon === Heart || Icon === Sparkles ? "currentColor" : "none"} /></span>
    <span class="tx"><b class="ellipsis">{title}</b><span class="ellipsis muted">{subtitle}</span></span>
    <ChevronRight size={18} class="chev" />
  </a>
{/snippet}

<div class="page">
  <header>
    <h1>Bibliothèque</h1>
    <a class="circle" href="/search" aria-label="Rechercher"><Search size={22} /></a>
  </header>

  {@render row("/library/favorites", "Favoris", plural(favs, "titre", "titres"), FAV, Heart)}
  {@render row("/library/downloads", "Téléchargements", plural(dls.done, "titre", "titres") + (dls.pending ? ` · ${dls.pending} en cours` : ""), DL, Download)}
  {@render row("/library/files", "Mes fichiers", ios ? "Fichiers › Sur mon iPhone › Unison" : "La musique de cet appareil", FILES, Smartphone)}

  <div class="sec">
    <h2>Playlists</h2>
    <button class="circle small" onclick={() => (naming = !naming)} aria-label="Nouvelle playlist"><Plus size={20} /></button>
  </div>
  {#if naming}
    <form class="naming" onsubmit={(e) => { e.preventDefault(); create(); }}>
      <!-- svelte-ignore a11y_autofocus -->
      <input placeholder="Nom de la playlist" bind:value={name} autofocus enterkeyhint="done" />
      <button class="btn primary" type="submit" disabled={!name.trim()}>Créer</button>
    </form>
  {/if}
  {#each lists as p (p.pid)}
    <a class="row" href="/playlist/{p.pid}">
      {#if p.cover}<Cover src={p.cover} size={54} radius={10} />{:else}<span class="gen" style="background:{LIST}"><ListMusic size={24} /></span>{/if}
      <span class="tx"><b class="ellipsis">{p.name}</b><span class="ellipsis muted">{plural(p.count, "titre", "titres")}</span></span>
      <ChevronRight size={18} class="chev" />
    </a>
  {:else}
    {#if !naming}<p class="muted hint">Crée une playlist pour ranger tes titres.</p>{/if}
  {/each}

  {#if artists.length}
    <Shelf title="Artistes">
      {#each artists as a (a.browseId)}<Card title={a.name} image={a.thumbnail} round width={96} href="/artist/{encodeURIComponent(a.browseId)}" />{/each}
    </Shelf>
  {/if}

  {#if saved.length}
    <div class="sec"><h2>Albums et playlists enregistrés</h2></div>
    {#each saved as s (s.browseId)}
      <a class="row" href="/collection/{encodeURIComponent(s.browseId)}">
        <Cover src={s.thumbnail} size={54} radius={10} />
        <span class="tx"><b class="ellipsis">{s.title}</b><span class="ellipsis muted">{s.subtitle}</span></span>
        <ChevronRight size={18} class="chev" />
      </a>
    {/each}
  {/if}

  <div class="sec"><h2>Pour s'amuser</h2></div>
  {@render row("/wrapped", "Wrapped", "Ton mois et ton année en musique", WRAPPED, Sparkles)}
  {@render row("/blind", "Blind test", "Devine les titres, seul ou à plusieurs", BLIND, Trophy)}
</div>

<style>
  header { display: flex; align-items: center; gap: 12px; margin-bottom: 12px; }
  h1 { flex: 1; font-size: 30px; letter-spacing: -0.025em; }
  .circle { width: 44px; height: 44px; border-radius: 50%; display: grid; place-items: center; background: rgba(255,255,255,0.07); color: var(--text); flex-shrink: 0; }
  .circle.small { width: 40px; height: 40px; }
  .circle:active { transform: scale(0.92); }
  .row { display: flex; align-items: center; gap: 14px; height: 72px; margin: 0 -4px; padding: 0 4px; border-radius: 14px; }
  .row:active { background: var(--surface); transform: scale(0.985); }
  .row :global(.cover) { flex-shrink: 0; }
  .gen { width: 54px; height: 54px; border-radius: 10px; display: grid; place-items: center; color: #fff; flex-shrink: 0; }
  .tx { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 1px; }
  .tx b { font-size: 15.5px; font-weight: 550; } .tx span { font-size: 14px; }
  .row :global(.chev) { color: var(--faint); flex-shrink: 0; }
  .sec { display: flex; align-items: center; justify-content: space-between; margin: 24px 0 6px; }
  .sec h2 { font-size: 22px; letter-spacing: -0.02em; }
  .hint { font-size: 14px; }
  .naming { display: flex; gap: 8px; margin: 4px 0 8px; }
  .naming input { flex: 1; min-width: 0; background: var(--surface); border: 1px solid var(--line); border-radius: 12px; padding: 10px 14px; outline: none; color: var(--text); user-select: text; }
  .naming input:focus { border-color: var(--c1); }
</style>
