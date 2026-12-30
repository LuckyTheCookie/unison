<script lang="ts">
  import { tr } from "../i18n";
  import type { Snippet } from "svelte";
  import Icon from "./Icon.svelte";
  /** Une rangée d'éléments, page par page : [min] est la largeur au-dessous de laquelle un élément serait trop petit. */
  let { title, count, min, gap = 18, max = 12, children }: { title: string; count: number; min: number; gap?: number; max?: number; children: Snippet<[number, number, number]> } = $props();
  let width = $state(0);
  let first = $state(0);
  const per = $derived(Math.max(2, Math.min(max, Math.floor((width + gap) / (min + gap)))));
  const last = $derived(Math.max(0, count - per));
  const from = $derived(Math.min(first, last));
</script>

<section>
  <header>
    <h2>{title}</h2>
    {#if count > per}<span class="go">
      <button class="m3-round" disabled={from === 0} aria-label={tr("Précédents")} onclick={() => (first = Math.max(0, from - per))}><span class="flip"><Icon name="chevron_right" /></span></button>
      <button class="m3-round" disabled={from >= last} aria-label={tr("Suivants")} onclick={() => (first = Math.min(last, from + per))}><Icon name="chevron_right" /></button>
    </span>{/if}
  </header>
  <div bind:clientWidth={width}>{#if width}{@render children(from, Math.min(count, from + per), per)}{/if}</div>
</section>

<style>
  section { margin-top: 36px; }
  header { display: flex; align-items: center; justify-content: space-between; min-height: 44px; margin-bottom: 10px; }
  .go { display: flex; gap: 4px; color: var(--md-on-surface-variant); } .flip { transform: rotate(180deg); }
</style>
