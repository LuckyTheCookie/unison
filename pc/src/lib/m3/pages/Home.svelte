<script lang="ts">
  import { onMount } from "svelte";
  import * as api from "$lib/api";
  import { player } from "$lib/player.svelte";
  import { greeting, itemHref, songs, toTrack } from "$lib/nav";
  import { events, fresh } from "$lib/wrapped/data";
  import { periodKey, periodLabel, type Period } from "$lib/wrapped/stats";
  import type { HistoryEntry, PlayContext, Section, Subscription, Track, YtItem } from "$lib/types";
  import Art from "../Art.svelte";
  import Deck, { type DeckItem } from "../Deck.svelte";
  import Head from "../Head.svelte";
  import Icon from "../Icon.svelte";
  import People from "../People.svelte";
  import Segment from "../Segment.svelte";
  import Shape from "../Shape.svelte";
  import type { IconName } from "../icons";
  import { shapeFor } from "../shapes";

  let sections = $state.raw<Section[]>([]);
  let shortcuts = $state.raw<PlayContext[]>([]);
  let recent = $state.raw<HistoryEntry[]>([]);
  let personal = $state.raw<api.Personal | null>(null);
  let subs = $state.raw<Subscription[]>([]);
  let loading = $state(true);
  let error = $state("");
  let wrapped = $state<Period | null>(null);

  onMount(async () => {
    events().then((log) => (wrapped = fresh(log))).catch(() => {});
    api.homeShortcuts().then((s) => (shortcuts = s.items)).catch(() => {});
    api.history(24).then((h) => (recent = h)).catch(() => {});
    api.homePersonal().then((p) => (personal = p)).catch(() => {});
    api.subscriptions().then((v) => (subs = v)).catch(() => {});
    try { sections = await api.home(); } catch (e) { error = String(e); }
    loading = false;
  });

  const seen = (t: Track[]) => t.filter((x) => !player.hidden.has(x.id));
  const again = $derived(recent.map((r) => r.track).filter((t, i, a) => a.findIndex((x) => x.id === t.id) === i).slice(0, 16));
  const forYou = $derived(seen(personal?.forYou ?? []));
  const discover = $derived(seen(personal?.discover ?? []));
  const most = $derived(personal?.mostPlayed ?? []);
  const close = $derived((personal?.similarArtists ?? []).flatMap((a) => (a.type === "artist" ? [{ id: a.browseId, name: a.title, note: a.subtitle, cover: a.thumbnail }] : [])));
  const shown = $derived(sections.map((s) => ({ ...s, items: s.items.filter((i) => i.type !== "song" || !player.hidden.has(i.id)) })).filter((s) => s.items.length));

  const deck = (tracks: Track[]): DeckItem[] => tracks.map((t, i) => ({ key: t.id, title: t.title, subtitle: t.artist, cover: t.cover, track: t, open: () => player.play(tracks, i) }));
  function mixed(items: YtItem[]): DeckItem[] {
    const tracks = songs(items);
    return items.map((it, n) => it.type === "song"
      ? { key: `s${it.id}${n}`, title: it.title, subtitle: it.artist, cover: it.cover, track: toTrack(it), open: () => player.play(tracks, tracks.findIndex((x) => x.id === it.id)) }
      : { key: `${it.browseId}${n}`, title: it.title, subtitle: it.subtitle, cover: it.thumbnail, href: itemHref(it) });
  }
  const all = (items: YtItem[], type: YtItem["type"]) => items.every((i) => i.type === type);
  const artists = (items: YtItem[]) => items.flatMap((i) => (i.type === "artist" ? [{ id: i.browseId, name: i.title, note: i.subtitle, cover: i.thumbnail }] : []));
  /** Des colonnes de quatre titres, chacune d'un seul bloc. */
  const columns = (t: Track[]) => Array.from({ length: Math.ceil(t.length / 4) }, (_, c) => t.slice(c * 4, c * 4 + 4));

  function href(c: PlayContext) {
    const id = encodeURIComponent(c.key.slice(2));
    return c.key === "fav" ? "/library/favorites" : c.key.startsWith("p:") ? `/playlist/${id}` : c.key.startsWith("c:") ? `/collection/${id}` : c.key.startsWith("a:") ? `/artist/${id}` : "/";
  }
  async function play(c: PlayContext) {
    try {
      const t = c.key === "fav" ? await api.favorites() : c.key.startsWith("p:") ? (await api.playlistTracks(+c.key.slice(2))).map((r) => r.track) : c.key.startsWith("c:") ? (await api.collection(c.key.slice(2))).tracks : [];
      if (t.length) player.playAll(t, false, c);
    } catch (e) { player.toast(String(e)); }
  }
  const glyph = (c: PlayContext): IconName => (c.kind === "favorites" ? "favorite_fill" : c.kind === "playlist" ? "queue_music" : c.kind === "artist" ? "mic" : "album_fill");
</script>

<div class="home">
  <Head title="{greeting()}." note={new Date().toLocaleDateString("fr-FR", { weekday: "long", day: "numeric", month: "long" })} shape="softBurst" />

  {#if wrapped}
    <a class="wrapped" href="/wrapped/story?p={periodKey(wrapped)}"><Shape shape="verySunny" size="54px" color="#ffd84a" spin={24} steady><span style="display:grid;place-items:center;height:100%;color:#3b1fa8"><Icon name="auto_awesome" /></span></Shape>Ton Wrapped de {periodLabel(wrapped)} est prêt</a>
  {/if}

  {#if shortcuts.length}
    <div class="block" style="--n:{Math.min(4, shortcuts.length)}">
      {#each shortcuts as c (c.key)}
        <div class="short morph">
          <a href={href(c)}>
            <Shape shape={shapeFor(c.key)} hover="cookie4" size="58px" color="var(--mark, var(--md-secondary-container))">{#if c.thumbnail}<Art src={c.thumbnail} size={160} />{:else}<span class="glyph"><Icon name={glyph(c)} size={28} /></span>{/if}</Shape>
            <span class="clamp2">{c.title}</span>
          </a>
          {#if !c.key.startsWith("a:")}<button class="m3-round go" aria-label="Lire {c.title}" onclick={() => play(c)}><Icon name="play_arrow" size={26} /></button>{/if}
        </div>
      {/each}
    </div>
  {/if}

  {#if again.length}<Deck title="Réécouter" items={deck(again)} />{/if}
  {#if forYou.length}<Deck title="Pour toi" items={deck(forYou)} />{/if}
  {#if subs.length}<People title="Tes artistes" items={subs.map((a) => ({ id: a.browseId, name: a.name, cover: a.thumbnail }))} />{/if}
  {#if discover.length}<Deck title="À découvrir" items={deck(discover)} />{/if}
  {#if close.length}<People title="Artistes proches de tes goûts" items={close} />{/if}
  {#if most.length}<Deck title="Les plus écoutés" items={deck(most)} />{/if}

  {#if loading}
    <div class="wait" role="status" aria-label="Chargement"><span></span></div>
  {:else if error}
    <div class="err"><Shape shape="softBurst" size="72px" color="var(--md-secondary-container)"><span style="color:var(--md-on-secondary-container)"><Icon name="wifi" size={32} /></span></Shape><span><b>Impossible de charger l'accueil YouTube Music</b><small>{error}</small></span></div>
  {/if}

  {#each shown as s, n (s.title + n)}
    {#if all(s.items, "song")}
      {@const tr = songs(s.items).slice(0, 12)}
      <section><h2>{s.title}</h2><div class="cols">{#each columns(tr) as col, c}<div class="m3-list">{#each col as t, i (t.id)}<Segment track={t} onplay={() => player.play(tr, c * 4 + i)} />{/each}</div>{/each}</div></section>
    {:else if all(s.items, "artist")}
      <People title={s.title} items={artists(s.items)} />
    {:else}
      <Deck title={s.title} items={mixed(s.items)} />
    {/if}
  {/each}
</div>

<style>
  .block { display: grid; grid-template-columns: repeat(var(--n), minmax(0, 1fr)); gap: 4px; border-radius: 30px; overflow: hidden; }
  .short { position: relative; display: flex; align-items: center; height: 84px; border-radius: 8px; background: var(--md-surface-container-high); transition: border-radius 0.4s var(--spring), background-color 0.25s, color 0.2s; }
  .short:hover, .short:focus-within { border-radius: 42px; background: var(--md-secondary-container); color: var(--md-on-secondary-container); }
  .short a { display: flex; align-items: center; gap: 14px; flex: 1; min-width: 0; height: 100%; padding: 0 14px; font-weight: 600; font-size: 16px; line-height: 1.25; border-radius: 40px; }
  .short:is(:hover, :focus-within) { --mark: var(--md-primary); --glyph: var(--md-on-primary); }
  .glyph { color: var(--glyph, var(--md-on-secondary-container)); }
  .go { position: absolute; right: 14px; background: var(--md-primary); color: var(--md-on-primary); opacity: 0; transform: scale(0.6); transition: opacity 0.2s, transform 0.4s var(--spring), border-radius 0.35s var(--spring); } .go:hover { background: var(--md-primary); }
  .short:is(:hover, :focus-within) .go { opacity: 1; transform: none; } .short:is(:hover, :focus-within):has(.go) a { padding-right: 66px; }
  section { margin-top: 36px; } section h2 { margin-bottom: 14px; }
  .cols { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 330px), 1fr)); gap: 12px; align-items: start; }
  .wrapped { display: flex; align-items: center; gap: 16px; margin-bottom: 14px; padding: 14px 20px; border-radius: 32px; background: #5b2df5; color: #fff; font: 800 22px/1.2 var(--brand); letter-spacing: -0.02em; transition: border-radius 0.4s var(--spring); } .wrapped:hover { border-radius: 16px; }
  .wait { display: grid; place-items: center; padding: 60px; } .wait span { width: 52px; height: 52px; background: var(--md-primary); animation: wait 2.6s var(--soft) infinite; border-radius: 30%; }
  @keyframes wait { 25% { border-radius: 50%; } 50% { transform: rotate(180deg); border-radius: 30%; } 75% { border-radius: 50%; } 100% { transform: rotate(360deg); } }
  .err { display: flex; align-items: center; gap: 18px; margin-top: 36px; padding: 20px 24px; border-radius: 32px; background: var(--md-surface-container-high); } .err span { display: flex; flex-direction: column; } .err small { color: var(--md-on-surface-variant); user-select: text; }
  @container (max-width: 860px) { .block { grid-template-columns: repeat(min(2, var(--n)), minmax(0, 1fr)); } }
</style>
