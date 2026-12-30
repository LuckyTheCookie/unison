<script lang="ts">
  import { clipCovers } from "$lib/clipCovers.svelte";
  import Art from "./Art.svelte";
  import Icon from "./Icon.svelte";
  import Shape from "./Shape.svelte";
  import { hash, shapeFor } from "./shapes";
  import type { CardItem } from "./items";
  import { menu } from "../ui.svelte";
  /** Une grille de pochettes, qui prennent leur forme au survol. Les artistes l'ont toujours, et en changent. */
  let { items }: { items: CardItem[] } = $props();
</script>

<div class="grid">
  {#each items as i (i.key)}
    <a class="morph" class:artist={i.artist} href={i.href} oncontextmenu={(e) => i.track && menu.show(e, i.track)} onclick={(e) => { if (!i.href) { e.preventDefault(); i.open?.(); } }}>
      <span class="pic"><Shape shape={i.artist ? shapeFor(i.title) : "square"} hover={shapeFor(i.artist ? i.title + hash(i.title) : i.title)}><Art src={i.track ? clipCovers.of(i.track) : i.cover} size={360} empty={i.artist ? "person_fill" : "queue_music"} /></Shape></span>
      <b class="ellipsis">{i.title}</b>{#if i.subtitle}<small class="clamp2">{i.subtitle}</small>{/if}
    </a>
  {/each}
</div>

<style>
  .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(168px, 1fr)); gap: 26px 20px; }
  a { display: flex; flex-direction: column; min-width: 0; border-radius: 28px; } .pic { aspect-ratio: 1; margin-bottom: 10px; }
  b { font-weight: 600; font-size: 16px; } small { font-size: 14px; color: var(--md-on-surface-variant); }
  .artist { align-items: center; text-align: center; } .artist .pic { width: 100%; } .artist :is(b, small) { max-width: 100%; }
</style>
