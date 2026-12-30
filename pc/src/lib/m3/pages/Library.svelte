<script lang="ts">
  import { type Key, tr } from "../../i18n";
  import * as api from "$lib/api";
  import { libraryMix, smartPlaylists } from "$lib/collected";
  import { player } from "$lib/player.svelte";
  import { plural } from "$lib/format";
  import { KINDS, SMART } from "$lib/smart";
  import type { PlaylistSummary, Saved, Subscription, Track } from "$lib/types";
  import Deck from "../Deck.svelte";
  import Head from "../Head.svelte";
  import Icon from "../Icon.svelte";
  import People from "../People.svelte";
  import Shape from "../Shape.svelte";
  import { SMART_LOOK } from "../smartLook";
  import type { IconName } from "../icons";
  import type { ShapeName } from "../shapes";

  let lists = $state.raw<PlaylistSummary[]>([]);
  let albums = $state.raw<Saved[]>([]);
  let artists = $state.raw<Subscription[]>([]);
  let saved = $state(0);
  let smart = $state.raw<Awaited<ReturnType<typeof smartPlaylists>> | null>(null);
  let mixing = $state(false);
  function load() {
    api.playlists().then((v) => (lists = v)).catch(() => {});
    api.saved().then((v) => (albums = v)).catch(() => {});
    api.subscriptions().then((v) => (artists = v)).catch(() => {});
    api.downloads().then((v) => (saved = v.filter((d) => d.state === 3).length)).catch(() => {});
    smartPlaylists().then((v) => (smart = v)).catch(() => {});
  }
  $effect(() => { player.libraryVersion; load(); });

  async function startMix() {
    if (mixing) return;
    mixing = true;
    try {
      const tracks = await libraryMix();
      if (tracks.length) { await player.playAll(tracks); player.toast(tr("Mix de {tracks}", { tracks: plural(tracks.length, "titre", "titres") })); }
      else player.toast(tr("Ajoute des favoris ou une playlist pour lancer un mix"));
    } catch (e) { player.toast(String(e)); }
    mixing = false;
  }

  const count = (n: number, one: Key, many: Key, none: string) => (n ? plural(n, one, many) : none);
  const tiles = $derived<[string, string, string, IconName, ShapeName][]>([
    ["favorites", tr("Favoris"), count(player.favIds.size, "titre", "titres", tr("Aucun titre")), "favorite_fill", "cookie12"],
    ["playlists", tr("Playlists"), count(lists.length, "playlist", "playlists", tr("Aucune playlist")), "queue_music", "clover4"],
    ["albums", tr("Albums"), count(albums.length, "enregistré", "enregistrés", tr("Rien d'enregistré")), "album_fill", "sunny"],
    ["artists", tr("Artistes"), count(artists.length, "suivi", "suivis", tr("Aucun artiste suivi")), "mic", "cookie6"],
    ["downloads", tr("Téléchargements"), count(saved, "titre sur ce PC", "titres sur ce PC", tr("Aucun titre")), "download_done", "cookie9"],
    ["files", tr("Mes fichiers"), tr("La musique de tes dossiers"), "computer", "pentagon"],
  ]);
</script>

<Head title={tr("Bibliothèque")} shape="clover4" />
<div class="top">
<button class="mix" onclick={startMix} aria-busy={mixing}>
  <span class="flower"><Shape shape="softBurst" color="color-mix(in srgb, var(--md-on-primary) 12%, transparent)" spin={40} /></span>
  <span class="say"><b>{tr("Ton mix")}</b><small>{tr("Tes favoris, playlists et albums, mélangés")}</small></span>
  <span class="go"><Shape shape="cookie9" size="92px" color="var(--md-on-primary)"><span class="play"><Icon name="play_arrow" size={46} /></span></Shape></span>
</button>
<a class="tile c1" href="/library/history"><span class="mark"><Shape shape="cookie6" size="66px" color="var(--fill)"><span class="g"><Icon name="history" size={30} /></span></Shape></span><span><b>{tr("Historique")}</b><small>{tr("Tes dernières écoutes")}</small></span></a>
</div>
<div class="tiles">
  {#each tiles as [tab, name, note, icon, shape], i (tab)}
    <a class="tile c{i}" href="/library/{tab}"><span class="mark"><Shape {shape} size="66px" color="var(--fill)"><span class="g"><Icon name={icon} size={30} /></span></Shape></span><span><b>{name}</b><small>{note}</small></span></a>
  {/each}
</div>
{#if smart}
  {@const found = KINDS.filter((k) => smart?.[k])}
  <section>
    <h2>{tr("Playlists intelligentes")}</h2>
    {#if found.length}
      <div class="smart">
        {#each found as k (k)}
          <a class="morph" href="/library/smart/{k}"><Shape shape={SMART_LOOK[k].shape} size="58px" color="var(--md-tertiary-container)"><span class="ink"><Icon name={SMART_LOOK[k].icon} size={28} /></span></Shape><span><b>{tr(SMART[k].title)}</b><small>{plural(smart[k]?.length ?? 0, "titre", "titres")}</small></span></a>
        {/each}
      </div>
    {:else}<p>{tr("Elles se composent toutes seules d'après tes écoutes. Écoute encore quelques titres et elles apparaîtront ici.")}</p>{/if}
  </section>
{/if}
{#if lists.length}<Deck title={tr("Tes playlists")} items={lists.map((p) => ({ key: `${p.pid}`, title: p.name, subtitle: plural(p.count, "titre", "titres"), cover: p.cover ?? "", href: `/playlist/${p.pid}` }))} />{/if}
{#if albums.length}<Deck title={tr("Tes albums")} items={albums.map((a) => ({ key: a.browseId, title: a.title, subtitle: a.subtitle, cover: a.thumbnail, href: `/collection/${encodeURIComponent(a.browseId)}` }))} />{/if}
{#if artists.length}<People title={tr("Tes artistes")} items={artists.map((a) => ({ id: a.browseId, name: a.name, cover: a.thumbnail }))} />{/if}

<style>
  .top { display: grid; grid-template-columns: minmax(0, 2fr) minmax(0, 1fr); gap: 5px; margin-bottom: 5px; } .top .tile { border-radius: 36px; } .top .tile:is(:hover, :focus-visible) { border-radius: 64px; }
  .mix { position: relative; display: flex; align-items: center; gap: 20px; height: 172px; padding: 26px 34px; border-radius: 40px; overflow: hidden; text-align: left; background: var(--md-primary); color: var(--md-on-primary); transition: border-radius 0.45s var(--spring); }
  .mix:is(:hover, :focus-visible) { border-radius: 86px; } .mix:focus-visible { outline-offset: -5px; }
  .flower { position: absolute; right: -40px; top: 50%; width: 380px; height: 380px; margin-top: -190px; pointer-events: none; }
  .say { position: relative; flex: 1; min-width: 0; } .say b { font: 800 clamp(38px, 6cqw, 60px)/1 var(--brand); letter-spacing: -0.035em; } .say small { display: block; margin-top: 8px; font-size: 16px; font-weight: 500; }
  .go { position: relative; transition: transform 0.5s var(--spring); } .mix:hover .go { transform: scale(1.1); } .mix[aria-busy="true"] .go { animation: turn 1.6s linear infinite; } @keyframes turn { to { transform: rotate(1turn); } } .play { color: var(--md-primary); }
  section { margin-top: 36px; } section h2 { margin-bottom: 14px; } section p { max-width: 560px; color: var(--md-on-surface-variant); }
  .smart { display: flex; flex-wrap: wrap; gap: 4px; border-radius: 30px; overflow: hidden; }
  .smart a { flex: 1 1 30%; min-width: 220px; display: flex; align-items: center; gap: 14px; min-height: 88px; padding: 14px 18px; border-radius: 8px; background: var(--md-surface-container-high); transition: border-radius 0.4s var(--spring), background-color 0.25s; }
  .smart a:is(:hover, :focus-visible) { border-radius: 44px; background: var(--md-surface-container-highest); } .smart a:focus-visible { outline-offset: -4px; }
  .smart b { font-size: 17px; line-height: 1.2; } .smart small { color: var(--md-on-surface-variant); } .ink { color: var(--md-on-tertiary-container); }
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
