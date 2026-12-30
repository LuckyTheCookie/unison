<script lang="ts">
  import { native, tr } from "../../i18n";
  import { page } from "$app/state";
  import * as api from "$lib/api";
  import { longDuration, plural } from "$lib/format";
  import { player } from "$lib/player.svelte";
  import type { CollectionPage, PlayContext } from "$lib/types";
  import Empty from "../Empty.svelte";
  import Icon from "../Icon.svelte";
  import Loading from "../Loading.svelte";
  import PlaylistPicker from "../PlaylistPicker.svelte";
  import Poster from "../Poster.svelte";
  import Shelves from "../Shelves.svelte";
  import TrackList from "../TrackList.svelte";

  const id = $derived(decodeURIComponent(page.params.id ?? ""));
  let data = $state.raw<CollectionPage | null>(null);
  let saved = $state(false);
  let error = $state("");

  function load() {
    const cur = id;
    data = null; error = "";
    api.collection(cur).then((d) => { if (cur === id) data = d; }).catch((e) => { if (cur === id) error = native(String(e)); });
    api.saved().then((s) => (saved = s.some((x) => x.browseId === cur))).catch(() => {});
  }
  $effect(load);

  const ctx = $derived<PlayContext | null>(data && { key: `c:${id}`, kind: data.isAlbum ? "album" : "ytplaylist", title: data.title, subtitle: data.subtitle, thumbnail: data.thumbnail });
  const total = $derived(data ? data.tracks.reduce((a, t) => a + t.durationMs, 0) : 0);

  const dots = (s: string) => s.replaceAll(" • ", " · ");

  async function toggleSave() {
    if (!data) return;
    try {
      if (saved) await api.unsaveItem(id);
      else await api.saveItem({ browseId: id, title: data.title, subtitle: data.subtitle, thumbnail: data.thumbnail, isAlbum: data.isAlbum, addedAt: 0 });
      saved = !saved;
      player.toast(saved ? tr("Ajouté à ta bibliothèque") : tr("Retiré de ta bibliothèque"));
    } catch (e) { player.toast(String(e)); }
  }
</script>

{#if error}<Empty icon="wifi" shape="softBurst" title={tr("Impossible de charger cette page")} text={error}><button class="m3-btn main" onclick={load}>{tr("Réessayer")}</button></Empty>
{:else if !data}<Loading />
{:else}
  {@const d = data}
  <Poster title={d.title} cover={d.thumbnail} key={id} empty={d.isAlbum ? "album_fill" : "queue_music"} back>
    {#snippet info()}
      {#if d.artistId}<a href="/artist/{encodeURIComponent(d.artistId)}">{d.artist}</a>{:else}{d.artist}{/if}{#if d.artist && d.subtitle}{" · "}{/if}{dots(d.subtitle)}<br />{d.info ? dots(native(d.info)) : plural(d.tracks.length, "titre", "titres") + (total ? ` · ${longDuration(total)}` : "")}
    {/snippet}
    <button class="m3-btn main huge" onclick={() => player.playAll(d.tracks, false, ctx)} disabled={!d.tracks.length}><Icon name="play_arrow" size={28} />{tr("Lire")}</button>
    <button class="m3-btn huge icon" onclick={() => player.playAll(d.tracks, true, ctx)} disabled={!d.tracks.length} aria-label={tr("Lire en aléatoire")} title={tr("Aléatoire")}><Icon name="shuffle" size={26} /></button>
    <button class="m3-btn huge icon" class:low={!saved} onclick={toggleSave} aria-pressed={saved} aria-label={saved ? tr("Retirer de la bibliothèque") : tr("Enregistrer dans la bibliothèque")} title={saved ? tr("Enregistré") : tr("Enregistrer")}><Icon name={saved ? "bookmark_added" : "bookmark"} size={26} /></button>
    <button class="m3-btn low huge icon" onclick={() => player.download(d.tracks)} disabled={!d.tracks.length} aria-label={tr("Télécharger")} title={tr("Télécharger")}><Icon name="download" size={26} /></button>
    <PlaylistPicker tracks={d.tracks} album={d.title} big />
    <button class="m3-btn low huge icon" disabled={!d.tracks.length} onclick={async () => { if (await player.cmd({ t: "addMany", tracks: d.tracks })) player.toast(tr("Ajouté à la file")); }} aria-label={tr("Ajouter à la file")} title={tr("Ajouter à la file")}><Icon name="queue_music" size={26} /></button>
  </Poster>
  <TrackList tracks={d.tracks} {ctx} search={d.tracks.length > 25} showAlbum={!d.isAlbum} showCover={!d.isAlbum} />
  <Shelves sections={d.related} />
{/if}

<style> a { color: var(--md-on-surface); font-weight: 700; } a:hover { text-decoration: underline; } </style>
