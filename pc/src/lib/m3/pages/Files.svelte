<script lang="ts">
  import { tr } from "../../i18n";
  import { onMount } from "svelte";
  import { invoke } from "@tauri-apps/api/core";
  import { open } from "@tauri-apps/plugin-dialog";
  import { longDuration, plural } from "$lib/format";
  import { player } from "$lib/player.svelte";
  import type { PlayContext, Track } from "$lib/types";
  import Empty from "../Empty.svelte";
  import Icon from "../Icon.svelte";
  import Loading from "../Loading.svelte";
  import Poster from "../Poster.svelte";
  import Sections from "../Sections.svelte";
  import TrackList from "../TrackList.svelte";

  interface View { folders: string[]; excluded: string[]; tracks: Track[]; hidden: number }
  let view = $state.raw<View | null>(null);
  let busy = $state(false);
  const ctx: PlayContext = { key: "local", kind: "local", title: "Mes fichiers", subtitle: "", thumbnail: "" };

  async function call(command: string, args: Record<string, unknown> = {}) {
    busy = true;
    try { view = await invoke<View>(command, args); } catch (e) { player.toast(String(e)); }
    busy = false;
  }

  /** La liste connue s'affiche tout de suite, puis les dossiers sont relus. */
  onMount(async () => {
    await call("local_view");
    await call("local_scan");
  });

  async function choose(command: "local_add_folder" | "local_exclude_folder", title: string) {
    const path = await open({ directory: true, title });
    if (typeof path === "string") await call(command, { path });
  }
  const hide = (ids: string[]) => call("local_hide", { ids });
  const total = $derived(view?.tracks.reduce((n, t) => n + Math.max(0, t.durationMs), 0) ?? 0);
</script>

{#snippet add(main: boolean)}<button class="m3-btn" class:main class:huge={main} onclick={() => choose("local_add_folder", tr("Dossier de musique à ajouter"))} disabled={busy}><Icon name="create_new_folder" />{tr("Ajouter un dossier")}</button>{/snippet}

<Sections />
{#if view}
  {@const v = view}
  {#if v.tracks.length}
    <Poster title={tr("Mes fichiers")} key="local" glyph="computer" note="{plural(v.tracks.length, 'titre', 'titres')}{total ? ` · ${longDuration(total)}` : ''}">
      <button class="m3-btn main huge" onclick={() => player.playAll(v.tracks, false, ctx)}><Icon name="play_arrow" size={28} />{tr("Lire")}</button>
      <button class="m3-btn huge" onclick={() => player.playAll(v.tracks, true, ctx)}><Icon name="shuffle" />{tr("Aléatoire")}</button>
    </Poster>
  {:else}
    <Empty icon="computer" shape="pentagon" title={busy ? tr("Analyse des dossiers…") : v.folders.length ? tr("Aucun fichier audio trouvé") : tr("Écoute ta propre musique")} text={tr("Ajoute un dossier contenant des fichiers MP3, M4A, FLAC, OGG ou WAV. Rien n'est copié ni modifié.")}>{#if !v.folders.length}{@render add(true)}{/if}</Empty>
  {/if}

  {#if v.folders.length}
    <div class="m3-list folders">
      {#each v.folders as f (f)}
        <div><Icon name="folder" /><span class="ellipsis">{f}</span><button class="m3-round" onclick={() => call("local_remove_folder", { path: f })} aria-label={tr("Retirer le dossier {folder}", { folder: f })} title={tr("Retirer (les fichiers restent sur le disque)")}><Icon name="close" size={22} /></button></div>
      {/each}
      {#each v.excluded as f (f)}
        <div class="off"><Icon name="folder_off" /><span class="ellipsis">{tr("Ignoré : {folder}", { folder: f })}</span><button class="m3-round" onclick={() => call("local_include_folder", { path: f })} aria-label={tr("Ne plus ignorer {folder}", { folder: f })} title={tr("Ne plus ignorer")}><Icon name="close" size={22} /></button></div>
      {/each}
    </div>
    <div class="tools">
      {@render add(false)}
      <button class="m3-btn low" onclick={() => choose("local_exclude_folder", tr("Sous-dossier à ignorer"))} disabled={busy}><Icon name="folder_off" size={22} />{tr("Ignorer un sous-dossier")}</button>
      <button class="m3-btn low" onclick={() => call("local_scan")} disabled={busy}><Icon name="refresh" size={22} />{busy ? tr("Analyse…") : tr("Actualiser")}</button>
      {#if v.hidden}<button class="m3-btn low" onclick={() => call("local_restore")}><Icon name="visibility" size={22} />{tr("Réafficher {tracks}", { tracks: plural(v.hidden, "titre retiré", "titres retirés") })}</button>{/if}
    </div>
  {/if}
  {#if v.tracks.length}
    <TrackList tracks={v.tracks} {ctx} search showAlbum keyOf={(i) => v.tracks[i].id} extra={(i) => [{ label: tr("Retirer de Mes fichiers"), danger: true, run: () => hide([v.tracks[i].id]) }]} removal={(i) => ({ label: tr("Retirer de Mes fichiers"), item: v.tracks[i].id, run: hide })} />
  {/if}
{:else}<Loading />{/if}

<style>
  .folders div { display: flex; align-items: center; gap: 16px; min-height: 60px; padding: 0 10px 0 22px; background: var(--md-surface-container-high); } .folders span { flex: 1; font-weight: 600; user-select: text; } .off { color: var(--md-on-surface-variant); }
  .tools { display: flex; flex-wrap: wrap; gap: 6px; margin: 12px 0 28px; }
</style>
