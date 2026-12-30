<script lang="ts">
  import Icon from "./Icon.svelte";
  import { coverAt } from "./covers";
  import type { IconName } from "./icons";
  /** Une pochette qui remplit la place donnée ; la forme ou les arrondis viennent de ce qui l'entoure. */
  let { src, size, zoom = 1, empty = "music_note" }: { src?: string; size: number; zoom?: number; empty?: IconName } = $props();
  let failed = $state(0);
  $effect(() => { src; failed = 0; });
  // La grande taille peut manquer : on se contente alors de l'image d'origine.
  const url = $derived(!src || failed > 1 ? "" : failed ? src : coverAt(src, size));
</script>

{#if url}
  <img src={url} alt="" loading="lazy" decoding="async" draggable="false" style:scale={zoom} onerror={() => (failed = url === src ? 2 : 1)} />
{:else}
  <span class="none"><Icon name={empty} size={Math.min(72, Math.max(20, size * 0.12))} /></span>
{/if}

<style>
  img { display: block; width: 100%; height: 100%; object-fit: cover; }
  .none { display: grid; place-items: center; width: 100%; height: 100%; background: var(--md-secondary-container); color: var(--md-on-secondary-container); }
</style>
