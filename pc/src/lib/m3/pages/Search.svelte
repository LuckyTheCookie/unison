<script lang="ts" module>
  import { clipCovers } from "$lib/clipCovers.svelte";
  import type { Track, YtItem } from "$lib/types";
  interface Found { items: YtItem[]; mine: Track[]; artists: YtItem[] }
  /** Les dernières réponses : revenir à une recherche la retrouve sans rien redemander. */
  const known = new Map<string, Found>();
</script>

<script lang="ts">
  import { native, tr } from "../../i18n";
  import { untrack } from "svelte";
  import { goto } from "$app/navigation";
  import { page } from "$app/state";
  import * as api from "$lib/api";
  import { songs } from "$lib/nav";
  import { player } from "$lib/player.svelte";
  import { menu } from "$lib/ui.svelte";
  import type { SearchFilter } from "$lib/types";
  import Art from "../Art.svelte";
  import Cards from "../Cards.svelte";
  import Empty from "../Empty.svelte";
  import Head from "../Head.svelte";
  import Icon from "../Icon.svelte";
  import Loading from "../Loading.svelte";
  import People from "../People.svelte";
  import Shape from "../Shape.svelte";
  import TrackList from "../TrackList.svelte";
  import { mixedCards, peopleOf } from "../items";
  import { shapeFor } from "../shapes";

  const FILTERS: [SearchFilter, string][] = [["songs", tr("Titres")], ["albums", tr("Albums")], ["artists", tr("Artistes")], ["playlists", tr("Playlists")]];
  // La recherche est dans l'adresse : chaque retour en arrière retrouve la sienne.
  const params = $derived(page.url.searchParams);
  const asked = $derived(params.get("q") ?? "");
  const filter = $derived((params.get("f") ?? "songs") as SearchFilter);
  const source = $derived(params.get("s"));
  const key = $derived(JSON.stringify([source, source ? "" : filter, asked]));

  let text = $state("");
  let found = $state.raw<Found | null>(null);
  let failed = $state("");
  let sources = $state.raw<api.SourceCfg[]>([]);
  let sugg = $state.raw<string[]>([]);
  let pick = $state(-1);
  let focused = $state(false);
  let recent = $state.raw<string[]>(JSON.parse(localStorage.getItem("recent-searches") ?? "[]"));
  let timer: ReturnType<typeof setTimeout>;
  let input: HTMLInputElement;
  const drop = $derived(focused ? (text.trim() ? sugg : recent) : []);

  api.sources().then((v) => (sources = v)).catch(() => {});
  $effect(() => { if (!untrack(() => asked)) input.focus({ preventScroll: true }); return () => clearTimeout(timer); });
  $effect(() => { key; untrack(load); });

  async function load() {
    const cur = key;
    text = asked;
    failed = "";
    found = known.get(cur) ?? null;
    if (!asked || found) return;
    const artists = !source && filter === "songs" ? api.search(asked, "artists").catch(() => []) : [];
    const mine = api.searchLibrary(asked).catch(() => []);
    try {
      const items = source ? (await api.searchSource(source, asked)).map((t) => ({ type: "song" as const, ...t })) : await api.search(asked, filter);
      const all = { items, mine: (await mine).slice(0, 6), artists: await artists };
      known.set(cur, all);
      if (known.size > 20) known.delete(known.keys().next().value!);
      // La réponse d'une recherche dépassée ne remplace pas la suivante.
      if (cur === key) found = all;
    } catch (e) { if (cur === key) failed = native(String(e)); }
  }

  /** Cherche [q] ; les filtres relancent la recherche en cours. */
  function go(q: string, f = filter, s = source) {
    q = q.trim();
    clearTimeout(timer);
    sugg = []; pick = -1; focused = false;
    if (q) {
      recent = [q, ...recent.filter((r) => r !== q)].slice(0, 8);
      localStorage.setItem("recent-searches", JSON.stringify(recent));
    }
    const next = new URLSearchParams({ ...(q && { q }), ...(s ? { s } : f !== "songs" && { f }) }).toString();
    if (failed && next === params.toString()) load();
    else goto(next ? `/search?${next}` : "/search", { replaceState: true, keepFocus: true, noScroll: true });
  }

  function typing() {
    clearTimeout(timer);
    focused = true; pick = -1;
    const q = text;
    if (!q.trim()) { sugg = []; return; }
    timer = setTimeout(async () => { try { const list = (await api.suggestions(q)).slice(0, 7); if (q === text) sugg = list; } catch {} }, 180);
  }

  function press(e: KeyboardEvent) {
    const by = { ArrowDown: 1, ArrowUp: -1 }[e.key];
    if (e.key === "Enter") go(drop[pick] ?? text);
    else if (e.key === "Escape") focused = false;
    else if (by && drop.length) { e.preventDefault(); pick = pick + by < -1 ? drop.length - 1 : pick + by >= drop.length ? -1 : pick + by; }
  }

  function clear() { text = ""; go(""); input.focus(); focused = true; }

  const tracks = $derived(found ? songs(found.items) : []);
  const best = $derived(tracks[0]);
</script>

<Head title={tr("Rechercher")} shape="clover8" />
<div class="bar">
  <label class="find"><Icon name="search" size={30} />
    <input bind:this={input} bind:value={text} placeholder={tr("Titres, albums, artistes, playlists…")} aria-label={tr("Rechercher")} autocomplete="off" spellcheck="false" oninput={typing} onfocus={() => (focused = true)} onclick={() => (focused = true)} onblur={() => (focused = false)} onkeydown={press} />
    {#if text}<button class="m3-round" onclick={clear} aria-label={tr("Effacer")}><Icon name="close" /></button>{/if}
  </label>
  {#if drop.length}
    <div class="m3-menu">{#each drop as s, i}<button class:pick={i === pick} tabindex="-1" onpointerdown={(e) => { e.preventDefault(); go(s); }}><Icon name={text.trim() ? "search" : "history"} size={22} /><span class="ellipsis">{s}</span></button>{/each}</div>
  {/if}
</div>
<div class="m3-chips">
  {#each FILTERS as [id, label]}<button class="m3-chip" aria-pressed={!source && filter === id} onclick={() => go(text || asked, id, null)}>{label}</button>{/each}
  {#each sources as s (s.id)}<button class="m3-chip" aria-pressed={source === s.id} onclick={() => go(text || asked, "songs", s.id)}>{s.name}</button>{/each}
</div>

{#if failed}
  <Empty icon="wifi" shape="softBurst" title={source ? tr("Cette source ne répond pas") : tr("Recherche impossible")} text={failed}><button class="m3-btn main" onclick={load}>{tr("Réessayer")}</button></Empty>
{:else if !asked}
  <Empty icon="search" shape="sunny" title={tr("Que veux-tu écouter ?")} text={tr("Cherche un titre, un album, un artiste ou une playlist sur YouTube Music.")} />
{:else if !found}<Loading />
{:else}
  {#if best}
    <h2>{tr("Meilleur résultat")}</h2>
    <div class="best" class:alone={tracks.length === 1}>
      <!-- svelte-ignore a11y_no_static_element_interactions -->
      <div class="top" oncontextmenu={(e) => menu.show(e, best)}>
        <div class="pose"><div class="d1"><Shape shape="sunny" color="var(--md-primary)" spin={24} /></div><div class="pic"><Shape shape={shapeFor(best.id)}><Art src={clipCovers.of(best)} size={360} zoom={1.1} /></Shape></div></div>
        <div class="txt"><h2 class="clamp3">{best.title}</h2><b class="clamp2">{best.artist}</b><button class="m3-btn" onclick={() => player.play(tracks, 0)}><Icon name="play_arrow" />{tr("Lire")}</button></div>
      </div>
      <TrackList tracks={tracks.slice(1, 5)} showPlayNext onplay={(i) => player.play(tracks, i + 1)} />
    </div>
  {:else if found.items.length}
    <div class="cards"><Cards items={mixedCards(found.items)} /></div>
  {:else}<Empty icon="search" title={source ? tr("Aucun résultat dans cette source") : tr("Aucun résultat pour « {query} »", { query: asked })} text={tr("Essaie avec moins de mots, ou une autre orthographe.")} />{/if}
  {#if found.mine.length}<h2>{tr("Dans ta bibliothèque")}</h2><TrackList tracks={found.mine} showAlbum showPlayNext />{/if}
  {#if tracks.length > 5}<h2>{tr("Autres titres")}</h2><TrackList tracks={tracks.slice(5)} showAlbum showPlayNext onplay={(i) => player.play(tracks, i + 5)} />{/if}
  {#if found.artists.length}<People title={tr("Artistes")} items={peopleOf(found.artists)} />{/if}
{/if}

<style>
  .bar { position: relative; z-index: 5; margin-bottom: 16px; }
  .find { display: flex; align-items: center; gap: 16px; height: 84px; padding: 0 20px 0 30px; border-radius: 42px; background: var(--md-surface-container-highest); color: var(--md-primary); cursor: text; }
  .find:focus-within { box-shadow: inset 0 0 0 3px var(--md-primary); }
  .find input { flex: 1; min-width: 0; height: 100%; border: 0; background: none; outline: 0; font-size: 23px; font-weight: 500; color: var(--md-on-surface); user-select: text; } .find input::placeholder { color: var(--md-on-surface-variant); } .find button { color: var(--md-on-surface); }
  .m3-menu { position: absolute; top: calc(100% + 8px); left: 0; right: 0; transform-origin: top; } .pick { background: var(--md-secondary-container); color: var(--md-on-secondary-container); }
  h2 { margin: 34px 0 14px; } .cards { margin-top: 30px; }
  .best { display: grid; grid-template-columns: minmax(0, 1.05fr) minmax(0, 1fr); gap: 16px; } .best.alone { grid-template-columns: 1fr; }
  .top { display: flex; align-items: center; gap: 26px; min-height: 281px; padding: 26px; border-radius: 36px; background: var(--md-primary-container); color: var(--md-on-primary-container); }
  .pose { position: relative; flex: none; width: min(210px, 38%); aspect-ratio: 1; } .d1 { position: absolute; inset: 0; } .pic { position: absolute; inset: 11%; }
  .txt { min-width: 0; } .txt h2 { margin: 0 0 6px; font-size: clamp(28px, 3.6cqw, 40px); line-height: 1.02; padding-bottom: 3px; } .clamp3 { display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 3; line-clamp: 3; overflow: hidden; } .txt b { font-weight: 600; font-size: 17px; } .txt button { margin-top: 18px; background: var(--md-on-primary-container); color: var(--md-primary-container); }
  @container (max-width: 860px) { .best { grid-template-columns: 1fr; } .top { min-height: 0; } }
</style>
