<script lang="ts">
  import { tr } from "../i18n";
  import { afterNavigate } from "$app/navigation";
  import * as api from "../api";
  import Icon from "./Icon.svelte";
  import PlaylistPicker from "./PlaylistPicker.svelte";
  import type { IconName } from "./icons";
  import { player } from "../player.svelte";
  import { selection } from "../selection.svelte";
  import { plural } from "../format";
  import type { Track } from "../types";

  const removal = $derived(selection.count ? selection.removal() : null);
  afterNavigate(() => selection.clear());
  const titres = (n: number) => plural(n, "titre", "titres");

  /** Applique l'action aux titres choisis puis ferme la sélection. */
  async function run(action: (tracks: Track[]) => unknown, message?: (n: number) => string) {
    const tracks = selection.tracks();
    selection.clear();
    try {
      await action(tracks);
      if (message) player.toast(message(tracks.length));
    } catch (e) { player.toast(String(e)); }
  }

  async function remove() {
    const r = removal;
    selection.clear();
    try { await r?.run(); } catch (e) { player.toast(String(e)); }
  }

  function key(e: KeyboardEvent) {
    if (!selection.count || player.nowPlayingOpen) return;
    if (e.key === "Escape") selection.clear();
    else if (e.key.toLowerCase() === "a" && (e.ctrlKey || e.metaKey) && (e.target as HTMLElement).tagName !== "INPUT") {
      e.preventDefault();
      selection.all();
    }
  }

  const actions: [string, IconName, () => void][] = [
    [tr("Lire"), "play_arrow", () => run((t) => player.playAll(t))],
    [tr("Lire ensuite"), "queue_play_next", () => run((t) => player.cmd({ t: "addMany", tracks: t, playNext: true }), (n) => tr("{tracks} à la suite", { tracks: titres(n) }))],
    [tr("Ajouter à la file"), "queue_music", () => run((t) => player.cmd({ t: "addMany", tracks: t }), (n) => tr("{tracks} dans la file", { tracks: titres(n) }))],
    [tr("Ajouter aux favoris"), "favorite", () => run(async (t) => { await api.addFavorites(t); await player.refreshFavorites(); }, (n) => tr("{tracks} dans les favoris", { tracks: titres(n) }))],
    [tr("Télécharger"), "download", () => run((t) => player.download(t))],
  ];
</script>

<svelte:window onkeydown={key} />

{#if selection.count}
  <div class="sel" role="toolbar" aria-label={tr("Actions sur la sélection")}>
    <button class="m3-round" onclick={() => selection.clear()} aria-label={tr("Annuler la sélection")} title={tr("Annuler (Échap)")}><Icon name="close" /></button>
    <b>{titres(selection.count)}</b>
    {#each actions as [label, icon, act]}<button class="m3-round" onclick={act} aria-label={label} title={label}><Icon name={icon} /></button>{/each}
    <PlaylistPicker tracks={selection.tracks()} onchoose={() => selection.clear()} above />
    {#if removal}<button class="m3-round" onclick={remove} aria-label={removal.label} title={removal.label}><Icon name="delete" /></button>{/if}
  </div>
{/if}

<style>
  .sel { position: fixed; z-index: 40; bottom: calc(var(--player-h) + 24px); left: calc(50% + (var(--sidebar) - var(--panel, 0px)) / 2); translate: -50%; display: flex; align-items: center; gap: 2px; padding: 8px; border-radius: 32px; white-space: nowrap;
    background: var(--md-tertiary-container); color: var(--md-on-tertiary-container); box-shadow: 0 12px 36px -8px rgb(0 0 0 / 0.6); animation: up 0.45s var(--spring); }
  b { margin: 0 14px 0 6px; font-weight: 700; font-stretch: 112%; }
  @keyframes up { from { transform: translateY(40px) scale(0.9); opacity: 0; } }
  @media (max-width: 1200px) { .sel { left: calc(50% + var(--sidebar) / 2); } }
</style>
