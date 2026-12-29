<script lang="ts">
  import * as api from "$lib/api";
  import { HISTORY_SIZE } from "$lib/collected";
  import { ago, plural } from "$lib/format";
  import { player } from "$lib/player.svelte";
  import type { HistoryEntry } from "$lib/types";
  import Empty from "../Empty.svelte";
  import Icon from "../Icon.svelte";
  import Loading from "../Loading.svelte";
  import Poster from "../Poster.svelte";
  import Sections from "../Sections.svelte";
  import TrackList from "../TrackList.svelte";
  import { dialog } from "../question.svelte";

  let rows = $state.raw<HistoryEntry[] | null>(null);
  const load = () => api.history(HISTORY_SIZE).then((v) => (rows = v)).catch((e) => player.toast(String(e)));
  $effect(() => { player.libraryVersion; load(); });
  const tracks = $derived((rows ?? []).map((r) => r.track));

  async function clear() {
    const account = await api.accountEmail().catch(() => null);
    const text = `Ton historique d'écoute sera effacé de ce PC${account ? " et de ton compte Unison" : ""}. Ton Wrapped et tes playlists intelligentes repartiront de zéro. Tes favoris et tes playlists ne changent pas.`;
    if (!(await dialog.ask({ title: "Effacer l'historique ?", text, yes: "Effacer", danger: true }))) return;
    try { await api.clearHistory(); await load(); } catch (e) { player.toast(String(e)); }
  }
</script>

<Sections />
{#if rows?.length}
  {@const all = rows}
  <Poster title="Historique" key="history" glyph="history" note={plural(all.length, "titre", "titres")}>
    <button class="m3-btn main huge" onclick={() => player.playAll(tracks)}><Icon name="play_arrow" size={28} />Lire</button>
    <button class="m3-btn huge" onclick={() => player.playAll(tracks, true)}><Icon name="shuffle" />Aléatoire</button>
    <button class="m3-btn low huge icon" onclick={clear} aria-label="Effacer l'historique" title="Effacer l'historique"><Icon name="delete" size={26} /></button>
  </Poster>
  <TrackList {tracks} search showAlbum keyOf={(i) => all[i].track.id} note={(i) => ago(all[i].playedAt)} />
{:else if rows}<Empty icon="history" shape="cookie6" title="Rien pour l'instant" text="Les titres que tu écoutes apparaîtront ici." />
{:else}<Loading />{/if}
