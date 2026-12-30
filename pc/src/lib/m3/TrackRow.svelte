<script lang="ts">
  import { clipCovers } from "$lib/clipCovers.svelte";
  import { tr } from "../i18n";
  import type { Snippet } from "svelte";
  import Art from "./Art.svelte";
  import Icon from "./Icon.svelte";
  import Shape from "./Shape.svelte";
  import { shapeFor } from "./shapes";
  import { player } from "../player.svelte";
  import { menu } from "../ui.svelte";
  import { selection, type Removal } from "../selection.svelte";
  import { duration } from "../format";
  import type { Track } from "../types";

  /** Un titre dans un bloc segmenté (.m3-list). Le titre en cours est en couleur pleine, sa pochette dans sa forme. */
  let { track, index, onplay, showAlbum = false, showCover = true, showPlayNext = false, extra = [], removal, note = "", end }: {
    track: Track; index?: number; onplay: () => void; showAlbum?: boolean; showCover?: boolean; showPlayNext?: boolean;
    extra?: { label: string; run: () => void; danger?: boolean }[];
    /** Retrait en lot quand plusieurs titres sont sélectionnés. */
    removal?: Removal;
    /** Remplace la durée (par exemple la date d'une écoute). */
    note?: string;
    end?: Snippet;
  } = $props();
  const now = $derived(player.current?.id === track.id);
  const fav = $derived(player.isFav(track.id));

  let key = $state(0);
  const selected = $derived(selection.keys.has(key));

  function selectable(el: HTMLElement) {
    const row = selection.register({ el, track: () => track, removal: () => removal });
    key = row.key;
    return { destroy: row.remove };
  }

  const picking = (e: MouseEvent) => !!selection.count || e.ctrlKey || e.metaKey || e.shiftKey;

  /** Tant qu'une sélection est en cours (ou avec Ctrl / Maj), un clic sur la ligne la coche au lieu d'agir. */
  function pick(e: MouseEvent) {
    if (!picking(e)) return;
    e.preventDefault();
    e.stopPropagation();
    menu.close();
    if (e.shiftKey) selection.extend(key);
    else selection.toggle(key);
  }

  function showMenu(e: MouseEvent) {
    menu.show(e, track, [{ label: selected ? tr("Désélectionner") : tr("Sélectionner"), run: () => selection.toggle(key) }, ...extra]);
  }
</script>

<!-- svelte-ignore a11y_click_events_have_key_events -->
<div class="row" class:now class:selected role="row" tabindex="-1" aria-selected={selected} use:selectable
  onclickcapture={pick} ondblclick={(e) => !picking(e) && !(e.target as HTMLElement).closest(".act") && onplay()} oncontextmenu={showMenu}>
  <button class="lead" onclick={onplay} aria-label={tr("Lire {title}", { title: track.title })}>
    {#if selection.count}<Shape shape={selected ? "cookie9" : "circle"} size="34px" color={selected ? "var(--md-tertiary)" : "var(--md-surface-container-highest)"}>{#if selected}<span class="tick"><Icon name="check" size={20} /></span>{/if}</Shape>
    {:else}
      {#if showCover}<Shape shape={now ? shapeFor(track.id) : "square"} size={now ? "54px" : "48px"}><Art src={clipCovers.of(track)} size={120} /></Shape>{:else}<span class="num">{index !== undefined ? index + 1 : ""}</span>{/if}
      <span class="over" class:on={now && player.playing}>{#if now && player.playing}<i></i><i></i><i></i>{:else}<Icon name="play_arrow" size={26} />{/if}</span>
    {/if}
  </button>
  <span class="n"><b class="ellipsis">{track.title}{#if track.explicit}<em title={tr("Contenu explicite")}>E</em>{/if}</b><small class="ellipsis">{track.artist}</small></span>
  {#if showAlbum}<span class="alb ellipsis">{track.album}</span>{/if}
  {#if showPlayNext && !selection.count}<button class="m3-round act" title={tr("Écouter juste après")} aria-label={tr("Écouter juste après : {title}", { title: track.title })} onclick={() => player.addNext(track)}><Icon name="queue_play_next" size={22} /></button>{/if}
  <button class="m3-round act" class:fav aria-pressed={fav} aria-label={tr("Favori")} onclick={() => player.toggleFav(track)}><Icon name={fav ? "favorite_fill" : "favorite"} size={22} /></button>
  <button class="m3-round act" aria-label={tr("Plus d'actions pour {title}", { title: track.title })} onclick={showMenu}><Icon name="more_vert" size={22} /></button>
  {#if end}{@render end()}{:else if note || track.durationMs > 0}<time class:note={!!note}>{note || duration(track.durationMs)}</time>{/if}
</div>

<style>
  .row { display: flex; align-items: center; gap: 4px; height: 68px; padding: 0 18px 0 8px; background: var(--md-surface-container-high); transition: background-color 0.2s, border-radius 0.35s var(--soft); }
  .row:hover { background: var(--md-surface-container-highest); }
  :global(.m3-list) > .row.now { background: var(--md-primary-container); color: var(--md-on-primary-container); border-radius: 34px; }
  :global(.m3-list) > .row.selected { background: var(--md-secondary-container); color: var(--md-on-secondary-container); border-radius: 20px; }
  .lead { position: relative; display: grid; place-items: center; flex: none; width: 56px; height: 56px; margin-right: 10px; border-radius: 18px; }
  .num { font-weight: 700; font-size: 16px; font-feature-settings: "tnum"; color: var(--md-on-surface-variant); } .now .num { color: inherit; }
  .tick { color: var(--md-on-tertiary); }
  .over { position: absolute; inset: 4px; display: flex; align-items: center; justify-content: center; gap: 3px; border-radius: 14px; color: #fff; background: rgb(0 0 0 / 0.5); opacity: 0; transition: opacity 0.15s; }
  .row:hover .over, .lead:focus-visible .over { opacity: 1; } .num + .over { background: var(--md-primary); color: var(--md-on-primary); }
  .over i { width: 4px; height: 20px; border-radius: 2px; background: currentColor; animation: eq 0.9s ease-in-out infinite alternate; } .over i:nth-child(2) { animation-delay: -0.5s; } .over i:nth-child(3) { animation-delay: -0.8s; }
  .row:not(:hover) .over i { animation-play-state: paused; }
  @keyframes eq { from { transform: scaleY(0.3); } }
  .n { flex: 1.5; min-width: 0; display: flex; flex-direction: column; } b { font-weight: 600; font-size: 16px; } small { font-size: 14px; color: var(--md-on-surface-variant); }
  em { font: 700 10px/1 inherit; font-style: normal; font-size: 10px; padding: 1px 5px; margin-left: 8px; border-radius: 5px; vertical-align: 2px; background: color-mix(in srgb, currentColor 22%, transparent); }
  .alb { flex: 1; min-width: 0; padding: 0 12px; font-size: 14px; color: var(--md-on-surface-variant); }
  time { min-width: 46px; text-align: right; font-size: 14px; font-weight: 700; font-feature-settings: "tnum"; color: var(--md-on-surface-variant); } .note { font-weight: 600; white-space: nowrap; }
  :is(.now, .selected) :is(small, time, .alb) { color: inherit; }
  /* Sans place tant qu'on ne survole pas la ligne : le titre a toute la largeur. */
  .act { width: 0; height: 40px; margin-right: -4px; overflow: hidden; opacity: 0; } .row:is(:hover, :focus-within) .act, .fav.act { width: 40px; margin-right: 0; opacity: 1; } .fav { color: var(--md-primary); } :is(.now, .selected) .fav { color: inherit; }
  @container (max-width: 760px) { .alb { display: none; } }
</style>
