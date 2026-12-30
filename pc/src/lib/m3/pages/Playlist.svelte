<script lang="ts">
  import { tr } from "../../i18n";
  import { goto } from "$app/navigation";
  import { page } from "$app/state";
  import * as api from "$lib/api";
  import { longDuration, plural } from "$lib/format";
  import { player } from "$lib/player.svelte";
  import type { PlayContext, PlaylistSummary, PlaylistTrack } from "$lib/types";
  import Empty from "../Empty.svelte";
  import Icon from "../Icon.svelte";
  import Loading from "../Loading.svelte";
  import Poster from "../Poster.svelte";
  import TrackList from "../TrackList.svelte";
  import { dialog } from "../question.svelte";

  const pid = $derived(Number(page.params.pid));
  let info = $state.raw<PlaylistSummary | null>(null);
  let rows = $state.raw<PlaylistTrack[]>([]);
  let ready = $state(false);

  async function load() {
    try {
      const [all, r] = await Promise.all([api.playlists(), api.playlistTracks(pid)]);
      info = all.find((p) => p.pid === pid) ?? null;
      rows = r;
    } catch (e) { player.toast(String(e)); }
    ready = true;
  }
  $effect(() => { player.libraryVersion; load(); });

  const tracks = $derived(rows.map((r) => r.track));
  const total = $derived(tracks.reduce((a, t) => a + t.durationMs, 0));
  const ctx = $derived<PlayContext>({ key: `p:${pid}`, kind: "playlist", title: info?.name ?? "", subtitle: plural(rows.length, "titre", "titres"), thumbnail: info?.cover ?? "" });

  async function rename() {
    const name = await dialog.write({ title: tr("Renommer la playlist"), field: tr("Nom de la playlist"), yes: tr("Renommer") }, info?.name);
    if (name) { await api.renamePlaylist(pid, name); await load(); }
  }
  async function remove() {
    if (await dialog.ask({ title: tr("Supprimer « {name} » ?", { name: info?.name ?? "" }), text: tr("Ses titres restent dans tes favoris et tes autres playlists."), yes: tr("Supprimer"), danger: true })) {
      await api.deletePlaylist(pid);
      goto("/library/playlists", { replaceState: true });
    }
  }
  async function drop(ids: number[]) {
    for (const id of ids) await api.removePlaylistTrack(id);
    await load();
  }
</script>

{#if info}
  <Poster title={info.name} cover={info.cover ?? ""} key="p:{pid}" note="{plural(rows.length, 'titre', 'titres')}{total ? ` · ${longDuration(total)}` : ''}" back>
    <button class="m3-btn main huge" onclick={() => player.playAll(tracks, false, ctx)} disabled={!rows.length}><Icon name="play_arrow" size={28} />{tr("Lire")}</button>
    <button class="m3-btn huge icon" onclick={() => player.playAll(tracks, true, ctx)} disabled={!rows.length} aria-label={tr("Lire en aléatoire")} title={tr("Aléatoire")}><Icon name="shuffle" size={26} /></button>
    <button class="m3-btn low huge icon" onclick={() => player.download(tracks)} disabled={!rows.length} aria-label={tr("Télécharger")} title={tr("Télécharger")}><Icon name="download" size={26} /></button>
    <button class="m3-btn low huge icon" onclick={rename} aria-label={tr("Renommer")} title={tr("Renommer")}><Icon name="edit" size={26} /></button>
    <button class="m3-btn low huge icon" onclick={remove} aria-label={tr("Supprimer la playlist")} title={tr("Supprimer")}><Icon name="delete" size={26} /></button>
  </Poster>
  {#if rows.length}
    <TrackList {tracks} {ctx} search showAlbum keyOf={(i) => rows[i].rowId} extra={(i) => [{ label: tr("Retirer de la playlist"), danger: true, run: () => drop([rows[i].rowId]) }]} removal={(i) => ({ label: tr("Retirer de la playlist"), item: rows[i].rowId, run: drop })} />
  {:else}<Empty icon="playlist_add" title={tr("Cette playlist est vide")} text={tr("Ajoute des titres avec le menu de n'importe quel morceau.")} />{/if}
{:else if ready}<Empty icon="queue_music" title={tr("Cette playlist n'existe plus")}><a class="m3-btn main" href="/library/playlists">{tr("Voir tes playlists")}</a></Empty>
{:else}<Loading />{/if}
