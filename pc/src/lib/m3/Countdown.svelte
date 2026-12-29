<script lang="ts">
  import Shape from "./Shape.svelte";
  import type { ShapeName } from "./shapes";
  /** Les secondes qui restent, dans une forme qui change à chacune, et la part qu'il en reste ; sans [total], seulement le décompte. */
  let { left, total, size = 190 }: { left: number; total: number; size?: number } = $props();
  const s = $derived(Math.ceil(left / 1000));
  const SHAPES: ShapeName[] = ["cookie9", "softBurst", "clover4", "sunny", "cookie6", "flower", "pentagon"];
</script>

<div class="count" class:hurry={total > 0 && s <= 3}>
  <Shape shape={SHAPES[s % SHAPES.length]} size="min({size}px, 26vh)" color="var(--fill)"><strong style="font-size:min({size * 0.46}px, 12vh)">{s}</strong></Shape>
  {#if total}<span class="bar"><i style="transform:scaleX({left / total})"></i></span>{/if}
</div>

<style>
  .count { --fill: var(--md-primary); --ink: var(--md-on-primary); display: flex; flex-direction: column; align-items: center; gap: 22px; width: 100%; } .hurry { --fill: var(--md-error); --ink: var(--md-on-error); }
  strong { color: var(--ink); font-family: var(--brand); font-weight: 800; line-height: 1; letter-spacing: -0.04em; font-feature-settings: "tnum"; }
  .bar { width: min(560px, 100%); height: 14px; border-radius: 7px; background: var(--md-surface-container-highest); overflow: hidden; } i { display: block; height: 100%; border-radius: 7px; background: var(--fill); transform-origin: left; transition: transform 0.1s linear; }
</style>
