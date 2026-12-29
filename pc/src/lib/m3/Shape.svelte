<script lang="ts">
  import type { Snippet } from "svelte";
  import type { ShapeName } from "./shapes";
  /**
   * Un contenu découpé dans une forme de Material, qui se change en la suivante quand [shape] change. [spin] : durée d'un
   * tour en secondes, négative pour l'autre sens ; [steady] garde alors le contenu droit pendant que la forme tourne.
   */
  let { shape, hover, size = "100%", color = "transparent", spin = 0, steady = false, children }: {
    shape: ShapeName; hover?: ShapeName; size?: string; color?: string; spin?: number; steady?: boolean; children?: Snippet;
  } = $props();
  const turn = $derived(spin ? `--turn:${Math.abs(spin)}s;animation-direction:${spin < 0 ? "reverse" : "normal"}` : "");
</script>

<span class="shape" class:spin={!!spin} style="width:{size};height:{size};background:{color};--s:var(--sh-{shape});--h:var(--sh-{hover ?? shape});{turn}">
  {#if steady && spin}
    <span class="inner spin" style="--turn:{Math.abs(spin)}s;animation-direction:{spin < 0 ? 'normal' : 'reverse'}">{@render children?.()}</span>
  {:else}{@render children?.()}{/if}
</span>

<style>
  .shape { display: grid; place-items: center; flex: none; overflow: hidden; clip-path: var(--s); transition: clip-path 0.8s var(--spring), background-color 0.5s; }
  .inner { display: block; width: 100%; height: 100%; }
  :global(:is(.morph:hover, .morph:focus-visible)) .shape { clip-path: var(--h); }
  .spin { animation: m3-turn var(--turn) linear infinite; will-change: transform; }
  :global(.still) .spin { animation-play-state: paused; }
  @keyframes m3-turn { to { transform: rotate(1turn); } }
</style>
