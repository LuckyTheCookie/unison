<script lang="ts">
  import { tr } from "../i18n";
  import type { Snippet } from "svelte";
  import Art from "./Art.svelte";
  import Icon from "./Icon.svelte";
  import Shape from "./Shape.svelte";
  import type { IconName } from "./icons";
  import { decorFor, shapeFor } from "./shapes";
  /** L'en-tête d'un album, d'une playlist ou d'un artiste : l'image dans sa forme, sur une plus grande qui tourne. */
  let { title, cover, note = "", key = title, empty = "queue_music", glyph, back = false, info, children }: {
    title: string; cover?: string; note?: string; key?: string; empty?: IconName;
    /** Sans image : un grand symbole. */
    glyph?: IconName; back?: boolean; info?: Snippet; children?: Snippet;
  } = $props();
</script>

{#if back}<button class="m3-round back" onclick={() => history.back()} aria-label={tr("Retour")} title={tr("Retour")}><Icon name="arrow_back" /></button>{/if}
<header>
  <div class="pose">
    <div class="d1"><Shape shape={decorFor(key)[0]} color="var(--md-primary-container)" spin={60} /></div>
    <div class="pic"><Shape shape={shapeFor(key)} color={glyph ? "var(--md-primary)" : "transparent"}>{#if glyph}<span class="glyph"><Icon name={glyph} size={104} /></span>{:else}<Art src={cover} size={544} zoom={1.1} {empty} />{/if}</Shape></div>
  </div>
  <div class="txt">
    <h1 class:long={title.length > 16} class:longer={title.length > 34}>{title}</h1>
    {#if info}<p>{@render info()}</p>{:else if note}<p>{note}</p>{/if}
    {#if children}<div class="acts">{@render children()}</div>{/if}
  </div>
</header>

<style>
  .back { margin: -6px 0 0 -6px; background: var(--md-surface-container-high); }
  header { display: grid; grid-template-columns: clamp(220px, 30cqw, 350px) minmax(0, 1fr); gap: clamp(28px, 4.5cqw, 54px); align-items: center; padding: 14px 6px 34px; }
  .pose { position: relative; aspect-ratio: 1; } .d1 { position: absolute; inset: 0; } .pic { position: absolute; inset: 12%; }
  .glyph { color: var(--md-on-primary); }
  .txt { min-width: 0; } h1 { font-size: clamp(46px, 8.6cqw, 92px); overflow-wrap: break-word; text-wrap: balance; } h1.long { font-size: clamp(36px, 5.6cqw, 62px); } h1.longer { font-size: clamp(30px, 4.2cqw, 46px); }
  p { margin-top: 14px; font-size: 18px; font-weight: 500; color: var(--md-on-surface-variant); }
  .acts { display: flex; flex-wrap: wrap; gap: 6px; align-items: center; margin-top: 24px; }
  @container (max-width: 620px) { header { grid-template-columns: 1fr; } .pose { width: 240px; } }
</style>
