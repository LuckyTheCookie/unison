<script lang="ts">
  import { clipCovers } from "$lib/clipCovers.svelte";
  import { tr } from "../i18n";
  import Art from "./Art.svelte";
  import Icon from "./Icon.svelte";
  import Switch from "./Switch.svelte";
  import { player } from "../player.svelte";
  import { duration, longDuration, plural } from "../format";
  import { menu } from "../ui.svelte";
  import { Progressive } from "../progressive.svelte";

  let dragUid = $state<string | null>(null);
  let over = $state<number | null>(null);
  const q = $derived(player.snap.queue);
  const from = $derived(dragUid === null ? -1 : q.findIndex((i) => i.uid === dragUid));
  const total = $derived(q.reduce((a, i) => a + i.track.durationMs, 0));
  // Une file de milliers de titres : seul son début est dans la page, la suite arrive en défilant.
  const progressive = new Progressive();
  const shown = $derived(q.length > progressive.limit ? q.slice(0, progressive.limit) : q);

  function drop() {
    if (dragUid !== null && over !== null) player.cmd({ t: "move", uid: dragUid, toIndex: over });
    dragUid = null; over = null;
  }
  /** Alt + flèche déplace le titre au clavier. */
  function key(e: KeyboardEvent, uid: string, i: number) {
    const to = e.altKey ? { ArrowUp: i - 1, ArrowDown: i + 1 }[e.key] : undefined;
    if (to === undefined || to < 0 || to >= q.length) return;
    e.preventDefault();
    player.cmd({ t: "move", uid, toIndex: to });
  }
</script>

<div class="queue">
  {#if q.length}
    <div class="sum"><span>{plural(q.length, "titre", "titres")}{#if total}&nbsp;· {longDuration(total)}{/if}</span><button class="m3-btn low" onclick={() => player.removePending(null)}><Icon name="delete" size={20} />{tr("Vider")}</button></div>
  {/if}
  <div class="m3-list" role="list" ondragover={(e) => e.preventDefault()}>
    {#each shown as item, i (item.uid)}
      <div class="item" class:over={over === i && dragUid !== item.uid} class:below={i > from} class:lifted={dragUid === item.uid} role="listitem" draggable="true"
        ondragstart={() => (dragUid = item.uid)} ondragover={(e) => { e.preventDefault(); over = i; }} ondrop={drop} ondragend={() => { dragUid = null; over = null; }}
        oncontextmenu={(e) => menu.show(e, item.track)}>
        <button class="main" onclick={() => player.cmd({ t: "playNow", uid: item.uid })} onkeydown={(e) => key(e, item.uid, i)}>
          <span class="art"><Art src={clipCovers.of(item.track)} size={120} /></span>
          <span class="n"><b class="ellipsis">{item.track.title}</b><small class="ellipsis">{#if item.addedBy === "auto"}<span class="auto" title={tr("Ajouté par la radio")}><Icon name="auto_awesome" size={13} /></span>{/if}{item.track.artist}</small></span>
        </button>
        {#if item.track.durationMs > 0}<time>{duration(item.track.durationMs)}</time>{/if}
        <button class="m3-round rm" onclick={() => player.removePending(item.uid)} aria-label="{tr("Retirer")} {item.track.title}"><Icon name="close" size={20} /></button>
      </div>
    {/each}
  </div>
  {#if !q.length}<p class="empty">{tr("La file est vide.")}{#if player.snap.autoplay}{" "}{tr("La radio la remplira automatiquement.")}{/if}</p>{/if}
  {#if shown.length < q.length}<div style="height:1px" use:progressive.sentinel></div>{/if}
  <div class="radio"><span><b>{tr("Radio automatique")}</b><small>{tr("Prolonge la file avec des titres proches")}</small></span><Switch on={player.snap.autoplay} label={tr("Radio automatique")} onchange={(on) => player.cmd({ t: "autoplay", on })} /></div>
</div>

<style>
  .queue { height: 100%; overflow: hidden auto; scrollbar-width: none; border-radius: 26px; display: flex; flex-direction: column; gap: 12px; }
  .sum { display: flex; align-items: center; justify-content: space-between; color: var(--md-on-surface-variant); font-weight: 600; }
  .item { position: relative; display: flex; align-items: center; gap: 6px; height: 66px; padding: 0 10px; background: var(--md-surface-container-high); cursor: grab; transition: background-color 0.2s, border-radius 0.35s var(--soft); }
  .item:hover { background: var(--md-surface-container-highest); }
  .item.lifted { opacity: 0.45; border-radius: 33px; }
  .item.over::before { content: ""; position: absolute; left: 12px; right: 12px; top: -4px; height: 5px; border-radius: 3px; background: var(--md-primary); }
  .item.over.below::before { top: auto; bottom: -4px; }
  .main { display: flex; align-items: center; gap: 12px; flex: 1; min-width: 0; height: 100%; text-align: left; }
  .art { width: 46px; height: 46px; border-radius: 14px; overflow: hidden; flex: none; }
  .n { flex: 1; min-width: 0; display: flex; flex-direction: column; } b { font-weight: 600; } small { font-size: 13.5px; color: var(--md-on-surface-variant); }
  .auto { display: inline-block; vertical-align: -1px; margin-right: 4px; }
  time { font-size: 13px; font-weight: 700; font-feature-settings: "tnum"; color: var(--md-on-surface-variant); }
  .rm { width: 36px; height: 36px; display: none; } .item:is(:hover, :focus-within) .rm { display: grid; } .item:is(:hover, :focus-within) time { display: none; }
  .empty { padding: 26px 8px; text-align: center; color: var(--md-on-surface-variant); }
  .radio { display: flex; align-items: center; justify-content: space-between; gap: 14px; padding: 16px 18px; border-radius: 26px; background: var(--md-surface-container-high); } .radio span { display: flex; flex-direction: column; }
</style>
