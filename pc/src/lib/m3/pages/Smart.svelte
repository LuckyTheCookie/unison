<script lang="ts">
  import { tr } from "../../i18n";
  import { page } from "$app/state";
  import { smartPlaylists } from "$lib/collected";
  import { longDuration, plural } from "$lib/format";
  import { player } from "$lib/player.svelte";
  import { SMART, type SmartKind } from "$lib/smart";
  import type { Track } from "$lib/types";
  import Empty from "../Empty.svelte";
  import Icon from "../Icon.svelte";
  import Loading from "../Loading.svelte";
  import Poster from "../Poster.svelte";
  import TrackList from "../TrackList.svelte";
  import { SMART_LOOK } from "../smartLook";

  const kind = $derived(page.params.kind as SmartKind);
  const about = $derived(SMART[kind]);
  let tracks = $state.raw<Track[] | null>(null);
  // Composée à l'ouverture : elle ne bouge pas sous la souris pendant qu'on l'écoute.
  $effect(() => { const k = kind; smartPlaylists().then((all) => { if (k === kind) tracks = all[k] ?? []; }).catch((e) => player.toast(String(e))); });
  const total = $derived((tracks ?? []).reduce((sum, t) => sum + t.durationMs, 0));
</script>

{#if about && tracks?.length}
  {@const all = tracks}
  <Poster title={tr(about.title)} key="smart:{kind}" glyph={SMART_LOOK[kind].icon} back>
    {#snippet info()}{tr(about.detail)}<br />{plural(all.length, "titre", "titres")}{total ? ` · ${longDuration(total)}` : ""}{/snippet}
    <button class="m3-btn main huge" onclick={() => player.playAll(all)}><Icon name="play_arrow" size={28} />{tr("Lire")}</button>
    <button class="m3-btn huge" onclick={() => player.playAll(all, true)}><Icon name="shuffle" />{tr("Aléatoire")}</button>
    <button class="m3-btn low huge icon" onclick={() => player.download(all)} aria-label={tr("Télécharger")} title={tr("Télécharger")}><Icon name="download" size={26} /></button>
  </Poster>
  <TrackList tracks={all} search showAlbum keyOf={(i) => all[i].id} />
{:else if tracks || !about}
  <Empty icon="auto_awesome" title={tr("Rien ici pour l'instant")} text={tr("Cette playlist se compose toute seule d'après tes écoutes. Écoute encore quelques titres et elle apparaîtra.")}><a class="m3-btn main" href="/library">{tr("Voir la bibliothèque")}</a></Empty>
{:else}<Loading />{/if}
