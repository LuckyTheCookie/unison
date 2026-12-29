<script lang="ts">
  import type { Snippet } from "svelte";
  import Shape from "./Shape.svelte";
  /** Le plateau d'un blind test, qui couvre toute la fenêtre : deux formes géantes, ce qui se passe en haut, le jeu au centre. */
  let { header, children, side }: { header: Snippet; children: Snippet; side?: Snippet } = $props();

  /** Les pages sont dans un conteneur qui bornerait le plein écran : le jeu est remonté à côté du cadre. */
  function lift(el: HTMLElement) {
    const shell = document.querySelector(".shell");
    if (shell?.contains(el)) shell.parentElement!.appendChild(el);
    return { destroy: () => el.remove() };
  }
</script>

<div class="game" use:lift>
  <div class="decor a"><Shape shape="softBurst" color="var(--md-surface-container)" spin={90} /></div>
  <div class="decor b"><Shape shape="clover8" color="var(--md-surface-container)" spin={-110} /></div>
  <header>{@render header()}</header>
  <div class="stage" class:side={!!side}><div class="body">{@render children()}</div>{#if side}<aside>{@render side()}</aside>{/if}</div>
</div>

<style>
  .game { position: fixed; inset: 0; z-index: 60; display: flex; flex-direction: column; overflow: hidden; background: var(--md-surface); color: var(--md-on-surface); animation: in 0.45s var(--soft); }
  .decor { position: absolute; z-index: -1; pointer-events: none; } .a { width: 86vh; height: 86vh; left: -28vh; top: -26vh; } .b { width: 74vh; height: 74vh; right: -20vh; bottom: -28vh; } .game { isolation: isolate; }
  header { display: flex; align-items: center; justify-content: space-between; gap: 16px; padding: 22px 28px; font-weight: 700; font-size: 17px; }
  .stage { flex: 1; min-height: 0; display: grid; } .stage.side { grid-template-columns: minmax(0, 1fr) clamp(250px, 27vw, 380px); gap: 28px; padding-right: 28px; }
  .body { min-height: 0; overflow-y: auto; scrollbar-width: none; display: flex; flex-direction: column; align-items: center; justify-content: safe center; gap: 18px; width: min(820px, 100%); margin: 0 auto; padding: 0 28px 36px; text-align: center; overflow-wrap: anywhere; }
  .body :global(h1) { font-size: clamp(34px, 4.6vw, 60px); text-wrap: balance; } aside { min-height: 0; overflow-y: auto; scrollbar-width: none; align-self: center; max-height: 100%; padding-bottom: 28px; }
  @keyframes in { from { opacity: 0; transform: scale(0.97); } }
</style>
