<script lang="ts">
  import * as api from "$lib/api";
  import { player } from "$lib/player.svelte";
  import { plural } from "$lib/format";
  import type { PlaylistSummary, Saved, Subscription } from "$lib/types";
  import Deck from "../Deck.svelte";
  import Head from "../Head.svelte";
  import Icon from "../Icon.svelte";
  import People from "../People.svelte";
  import Shape from "../Shape.svelte";
  import type { IconName } from "../icons";
  import type { ShapeName } from "../shapes";

  let lists = $state.raw<PlaylistSummary[]>([]);
  let albums = $state.raw<Saved[]>([]);
  let artists = $state.raw<Subscription[]>([]);
  let saved = $state(0);
  function load() {
    api.playlists().then((v) => (lists = v)).catch(() => {});
    api.saved().then((v) => (albums = v)).catch(() => {});
    api.subscriptions().then((v) => (artists = v)).catch(() => {});
    api.downloads().then((v) => (saved = v.filter((d) => d.state === 3).length)).catch(() => {});
  }
  $effect(() => { player.libraryVersion; load(); });

  const count = (n: number, one: string, many: string, none: string) => (n ? plural(n, one, many) : none);
  const tiles = $derived<[string, string, string, IconName, ShapeName][]>([
    ["favorites", "Favoris", count(player.favIds.size, "titre", "titres", "Aucun titre"), "favorite_fill", "cookie12"],
    ["playlists", "Playlists", count(lists.length, "playlist", "playlists", "Aucune playlist"), "queue_music", "clover4"],
    ["albums", "Albums", count(albums.length, "enregistré", "enregistrés", "Rien d'enregistré"), "album_fill", "sunny"],
    ["artists", "Artistes", count(artists.length, "suivi", "suivis", "Aucun artiste suivi"), "mic", "cookie6"],
    ["downloads", "Téléchargements", count(saved, "titre sur ce PC", "titres sur ce PC", "Aucun titre"), "download_done", "cookie9"],
    ["files", "Mes fichiers", "La musique de tes dossiers", "computer", "pentagon"],
  ]);
</script>

<Head title="Bibliothèque" shape="clover4" />
<div class="tiles">
  {#each tiles as [tab, name, note, icon, shape], i (tab)}
    <a class="tile c{i}" href="/library/{tab}"><span class="mark"><Shape {shape} size="66px" color="var(--fill)"><span class="g"><Icon name={icon} size={30} /></span></Shape></span><span><b>{name}</b><small>{note}</small></span></a>
  {/each}
</div>
{#if lists.length}<Deck title="Tes playlists" items={lists.map((p) => ({ key: `${p.pid}`, title: p.name, subtitle: plural(p.count, "titre", "titres"), cover: p.cover ?? "", href: `/playlist/${p.pid}` }))} />{/if}
{#if albums.length}<Deck title="Tes albums" items={albums.map((a) => ({ key: a.browseId, title: a.title, subtitle: a.subtitle, cover: a.thumbnail, href: `/collection/${encodeURIComponent(a.browseId)}` }))} />{/if}
{#if artists.length}<People title="Tes artistes" items={artists.map((a) => ({ id: a.browseId, name: a.name, cover: a.thumbnail }))} />{/if}

<style>
  .tiles { position: relative; display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 5px; border-radius: 36px; overflow: hidden; }
  .tile { display: flex; flex-direction: column; justify-content: space-between; align-items: start; height: 172px; padding: 22px 24px; border-radius: 12px; transition: border-radius 0.45s var(--spring); }
  .tile:is(:hover, :focus-visible) { border-radius: 52px; } .tile:focus-visible { outline-offset: -5px; }
  .mark { transition: transform 0.7s var(--spring); } .tile:hover .mark { transform: rotate(40deg) scale(1.08); } .g { color: var(--ink); transition: transform 0.7s var(--spring); } .tile:hover .g { transform: rotate(-40deg); }
  b { display: block; font-size: 21px; font-stretch: 112%; font-weight: 700; } small { font-size: 14px; }
  .c0 { background: var(--md-primary-container); color: var(--md-on-primary-container); --fill: var(--md-primary); --ink: var(--md-on-primary); }
  .c1 { background: var(--md-tertiary-container); color: var(--md-on-tertiary-container); --fill: var(--md-tertiary); --ink: var(--md-on-tertiary); }
  .c2 { background: var(--md-secondary-container); color: var(--md-on-secondary-container); --fill: var(--md-secondary); --ink: var(--md-on-secondary); }
  .c3 { background: var(--md-surface-container-highest); --fill: var(--md-on-surface); --ink: var(--md-surface); }
  .c4 { background: var(--md-primary); color: var(--md-on-primary); --fill: var(--md-on-primary); --ink: var(--md-primary); }
  .c5 { background: var(--md-surface-container-high); --fill: var(--md-primary); --ink: var(--md-on-primary); }
  @container (max-width: 700px) { .tiles { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
</style>
