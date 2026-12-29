<script lang="ts">
  import type { Snippet } from "svelte";
  import Shape from "./Shape.svelte";
  import type { ShapeName } from "./shapes";
  /** Titre géant d'une page, sur une grande forme qui tourne tant que la musique joue. */
  let { title, note = "", shape, children }: { title: string; note?: string; shape: ShapeName; children?: Snippet } = $props();
</script>

<header>
  <div class="decor"><Shape {shape} color="var(--md-surface-container-high)" spin={80} /></div>
  {#if note}<p>{note}</p>{/if}
  <h1>{title}</h1>
  {@render children?.()}
</header>

<style>
  header { position: relative; z-index: 0; padding: 26px 0 30px; }
  .decor { position: absolute; z-index: -1; right: -70px; top: -170px; width: 430px; height: 430px; pointer-events: none; }
  /* Le décor déborde sous la suite de la page, jamais dessus. */
  header ~ :global(*) { position: relative; }
  p { font-weight: 600; color: var(--md-on-surface-variant); margin-bottom: 4px; } p::first-letter { text-transform: uppercase; }
  h1 { font-size: clamp(48px, 9cqw, 76px); }
</style>
