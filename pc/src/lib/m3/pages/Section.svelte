<script lang="ts">
  import { decimal, tr } from "../../i18n";
  import { onMount } from "svelte";
  import { goto } from "$app/navigation";
  import { page } from "$app/state";
  import { listen } from "@tauri-apps/api/event";
  import * as api from "$lib/api";
  import { longDuration, plural } from "$lib/format";
  import { player } from "$lib/player.svelte";
  import type { PlayContext, PlaylistSummary, Saved, Subscription, Track } from "$lib/types";
  import Cards from "../Cards.svelte";
  import Empty from "../Empty.svelte";
  import Head from "../Head.svelte";
  import Icon from "../Icon.svelte";
  import Loading from "../Loading.svelte";
  import Poster from "../Poster.svelte";
  import Sections from "../Sections.svelte";
  import TrackList from "../TrackList.svelte";
  import { dialog } from "../question.svelte";

  const tab = $derived(page.params.tab ?? "favorites");
  let favs = $state.raw<Track[] | null>(null);
  let lists = $state.raw<PlaylistSummary[] | null>(null);
  let albums = $state.raw<Saved[] | null>(null);
  let artists = $state.raw<Subscription[] | null>(null);
  let dls = $state.raw<api.DownloadRow[] | null>(null);

  $effect(() => {
    player.libraryVersion;
    const oops = (e: unknown) => player.toast(String(e));
    if (tab === "favorites") api.favorites().then((v) => (favs = v)).catch(oops);
    else if (tab === "playlists") api.playlists().then((v) => (lists = v)).catch(oops);
    else if (tab === "albums") api.saved().then((v) => (albums = v)).catch(oops);
    else if (tab === "artists") api.subscriptions().then((v) => (artists = v)).catch(oops);
    else api.downloads().then((v) => (dls = v)).catch(oops);
  });

  onMount(() => {
    const un = listen<{ id: string; state: number; bytes: number; total: number }>("downloads", ({ payload: p }) => {
      if (dls) dls = dls.map((d) => (d.track.id === p.id ? { ...d, state: p.state, bytes: p.bytes, totalBytes: p.total || d.totalBytes } : d));
      if (p.state === 3 || p.state === 4) api.downloads().then((v) => (dls = v)).catch(() => {});
    });
    return () => void un.then((f) => f());
  });

  const time = (t: Track[]) => t.reduce((sum, x) => sum + Math.max(0, x.durationMs), 0);
  const about = (t: Track[]) => plural(t.length, "titre", "titres") + (time(t) ? ` · ${longDuration(time(t))}` : "");
  const favCtx: PlayContext = { key: "fav", kind: "favorites", title: "Favoris", subtitle: "", thumbnail: "" };
  const dlCtx: PlayContext = { key: "dl", kind: "downloads", title: "Téléchargements", subtitle: "", thumbnail: "" };
  const done = $derived((dls ?? []).filter((d) => d.state === 3).map((d) => d.track));

  async function unfavorite(tracks: Track[]) {
    for (const t of tracks) if (player.isFav(t.id)) await api.toggleFavorite(t);
    await player.refreshFavorites();
    favs = await api.favorites();
    player.toast(tr("Retiré des favoris"));
  }

  async function create() {
    const name = await dialog.write({ title: tr("Nouvelle playlist"), field: tr("Nom de la playlist"), yes: tr("Créer") });
    if (name) goto(`/playlist/${await api.createPlaylist(name)}`);
  }

  async function forget(ids: string[]) {
    for (const id of ids) await api.deleteDownload(id);
    dls = (dls ?? []).filter((d) => !ids.includes(d.track.id));
  }
  const mb = (n: number) => tr("{n} Mo", { n: decimal(n / 1048576) });
</script>

{#snippet play(tracks: Track[], ctx: PlayContext)}
  <button class="m3-btn main huge" onclick={() => player.playAll(tracks, false, ctx)} disabled={!tracks.length}><Icon name="play_arrow" size={28} />{tr("Lire")}</button>
  <button class="m3-btn huge" onclick={() => player.playAll(tracks, true, ctx)} disabled={!tracks.length}><Icon name="shuffle" />{tr("Aléatoire")}</button>
{/snippet}

<Sections />
{#if tab === "favorites"}
  {#if favs?.length}
    {@const all = favs}
    <Poster title={tr("Favoris")} key="fav" glyph="favorite_fill" note={about(all)}>{@render play(all, favCtx)}</Poster>
    <TrackList tracks={all} ctx={favCtx} search showAlbum keyOf={(i) => all[i].id} extra={(i) => [{ label: tr("Retirer des favoris"), danger: true, run: () => unfavorite([all[i]]) }]} removal={(i) => ({ label: tr("Retirer des favoris"), item: all[i], run: unfavorite })} />
  {:else if favs}<Empty icon="favorite_fill" shape="cookie12" title={tr("Aucun favori pour l'instant")} text={tr("Appuie sur le cœur d'un titre pour le retrouver ici.")} />
  {:else}<Loading />{/if}
{:else if tab === "playlists"}
  <Head title={tr("Playlists")} shape="clover4"><div class="acts"><button class="m3-btn main huge" onclick={create}><Icon name="add" size={28} />{tr("Nouvelle playlist")}</button></div></Head>
  {#if lists?.length}<Cards items={lists.map((p) => ({ key: `${p.pid}`, title: p.name, subtitle: plural(p.count, "titre", "titres"), cover: p.cover ?? "", href: `/playlist/${p.pid}` }))} />
  {:else if lists}<Empty icon="queue_music" shape="clover4" title={tr("Pas encore de playlist")} text={tr("Crée-en une pour ranger tes titres préférés.")} />{:else}<Loading />{/if}
{:else if tab === "albums"}
  <Head title={tr("Albums")} shape="sunny" />
  {#if albums?.length}<Cards items={albums.map((a) => ({ key: a.browseId, title: a.title, subtitle: a.subtitle, cover: a.thumbnail, href: `/collection/${encodeURIComponent(a.browseId)}` }))} />
  {:else if albums}<Empty icon="album_fill" shape="sunny" title={tr("Rien d'enregistré")} text={tr("Enregistre un album ou une playlist depuis sa page.")} />{:else}<Loading />{/if}
{:else if tab === "artists"}
  <Head title={tr("Artistes")} shape="cookie6" />
  {#if artists?.length}<Cards items={artists.map((a) => ({ key: a.browseId, title: a.name, subtitle: "", cover: a.thumbnail, artist: true, href: `/artist/${encodeURIComponent(a.browseId)}` }))} />
  {:else if artists}<Empty icon="mic" shape="cookie6" title={tr("Aucun artiste suivi")} text={tr("Suis un artiste depuis sa page pour nourrir ton accueil et la radio.")} />{:else}<Loading />{/if}
{:else if dls?.length}
  {@const rows = dls}
  <Poster title={tr("Téléchargements")} key="dl" glyph="download_done" note="{about(done)} · {mb(rows.reduce((n, d) => n + (d.state === 3 ? d.totalBytes : 0), 0))}">{@render play(done, dlCtx)}</Poster>
  <TrackList tracks={rows.map((d) => d.track)} search showAlbum keyOf={(i) => rows[i].track.id} onplay={(i) => rows[i].state === 3 && player.play(done, done.findIndex((t) => t.id === rows[i].track.id), dlCtx)}
    removal={(i) => ({ label: tr("Supprimer les téléchargements"), item: rows[i].track.id, run: forget })}>
    {#snippet end(i)}
      {@const d = rows[i]}
      <span class="st" class:bad={d.state === 4}>{#if d.state === 3}{mb(d.totalBytes)}{:else if d.state === 4}{tr("Échec")}{:else if d.state === 0}{tr("En attente")}{:else}<i style="--p:{d.totalBytes ? Math.round((d.bytes / d.totalBytes) * 100) : 5}"></i>{mb(d.bytes)}{/if}</span>
      <button class="m3-round" aria-label={tr("Supprimer le téléchargement de {title}", { title: d.track.title })} title={tr("Supprimer le téléchargement")} onclick={() => forget([d.track.id])}><Icon name="delete" size={22} /></button>
    {/snippet}
  </TrackList>
{:else if dls}<Empty icon="download" title={tr("Aucun téléchargement")} text={tr("Le menu d'un titre et la page d'un album permettent de les écouter hors ligne.")} />
{:else}<Loading />{/if}

<style>
  .acts { margin-top: 22px; }
  .st { display: flex; align-items: center; justify-content: flex-end; gap: 8px; min-width: 84px; font-size: 14px; font-weight: 700; font-feature-settings: "tnum"; } .bad { color: var(--md-error); }
  i { width: 20px; height: 20px; border-radius: 50%; background: conic-gradient(var(--md-primary) calc(var(--p) * 1%), var(--md-surface-container-low) 0); mask: radial-gradient(circle, transparent 5px, #000 6px); }
</style>
