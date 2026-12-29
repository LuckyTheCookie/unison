<script lang="ts" module>
  import type { Track } from "../types";
  export type DeckItem = { key: string; title: string; subtitle: string; cover?: string; track?: Track; href?: string; open?: () => void };
</script>

<script lang="ts">
  import Art from "./Art.svelte";
  import Icon from "./Icon.svelte";
  import Row from "./Row.svelte";
  import Shape from "./Shape.svelte";
  import { menu } from "../ui.svelte";
  import { goto } from "$app/navigation";
  /** Des cartes dont une seule est ouverte : celle qu'on survole, les autres se serrent. */
  let { title, items }: { title: string; items: DeckItem[] } = $props();
  let on = $state("");
  const go = (i: DeckItem) => (i.href ? goto(i.href) : i.open?.());
</script>

<Row {title} count={items.length} min={118} gap={8} max={8}>
  {#snippet children(from, to)}
    {@const shown = items.slice(from, to)}
    {@const open = shown.some((i) => i.key === on) ? on : shown[0]?.key}
    <div class="deck">
      {#each shown as i (i.key)}
        <button class="card" class:on={i.key === open} aria-label="{i.href ? 'Ouvrir' : 'Lire'} {i.title}, {i.subtitle}" onpointerenter={() => (on = i.key)} onfocus={() => (on = i.key)} onclick={() => go(i)}
          oncontextmenu={(e) => i.track && menu.show(e, i.track)}>
          <Art src={i.cover} size={544} empty={i.href ? "album" : "music_note"} />
          <span class="txt"><span class="n"><b class="ellipsis">{i.title}</b><span class="ellipsis">{i.subtitle}</span></span>
            <Shape shape="cookie9" size="64px" color="var(--md-primary)"><span style="color:var(--md-on-primary)"><Icon name={i.href ? "chevron_right" : "play_arrow"} size={30} /></span></Shape></span>
        </button>
      {/each}
    </div>
  {/snippet}
</Row>

<style>
  .deck { display: flex; gap: 8px; height: 288px; }
  .card { flex: 1 1 0; min-width: 0; max-width: 420px; position: relative; border-radius: 32px; overflow: hidden; text-align: left; background: var(--md-surface-container-high); transition: flex-grow 0.5s var(--soft); }
  .card.on { flex-grow: 3.1; }
  .card:focus-visible { outline-offset: -4px; }
  .card :global(img) { position: absolute; inset: 0; }
  .card::after { content: ""; position: absolute; inset: 0; background: linear-gradient(transparent 35%, color-mix(in srgb, var(--md-surface) 94%, transparent)); opacity: 0; transition: opacity 0.3s; } .card.on::after { opacity: 1; }
  .txt { position: absolute; z-index: 1; left: 20px; right: 18px; bottom: 18px; display: flex; align-items: end; gap: 12px; opacity: 0; transition: opacity 0.15s; } .card.on .txt { opacity: 1; transition: opacity 0.25s 0.18s; }
  .n { flex: 1; min-width: 0; display: flex; flex-direction: column; font-weight: 600; } b { font: 800 26px/1.15 var(--brand); font-variation-settings: "opsz" 48; letter-spacing: -0.025em; }
</style>
