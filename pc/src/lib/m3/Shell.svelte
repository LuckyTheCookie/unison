<script lang="ts">
  import { tr } from "../i18n";
  import "./m3.css";
  import { onMount, type Snippet } from "svelte";
  import Bar from "./Bar.svelte";
  import Full from "./Full.svelte";
  import Icon from "./Icon.svelte";
  import PanelView from "./PanelView.svelte";
  import Rail from "./Rail.svelte";
  import { remote } from "./remote.svelte";
  import { shell, type View } from "./layout.svelte";
  import { followCover } from "./theme.svelte";
  import Dialog from "./Dialog.svelte";
  import { afterNavigate, beforeNavigate } from "$app/navigation";
  import { player } from "../player.svelte";

  let { children }: { children: Snippet } = $props();
  followCover();
  let main: HTMLElement;
  // Une nouvelle page commence en haut ; un retour en arrière retrouve sa place, dès que son contenu est assez long.
  const places = new Map<string, number>();
  const address = (url?: URL | null) => (url ? url.pathname + url.search : "");
  let frame = 0;
  beforeNavigate(({ from }) => { cancelAnimationFrame(frame); places.set(address(from?.url), main.scrollTop); });
  afterNavigate(({ type, from, to }) => {
    // Au lancement, SvelteKit donne un départ sans adresse, malgré son type.
    if (type !== "popstate") { if ((from?.url as URL | null)?.pathname !== to?.url.pathname) main.scrollTo({ top: 0 }); return; }
    const top = places.get(address(to?.url)) ?? 0;
    const until = performance.now() + 3000;
    const back = () => {
      main.scrollTop = top;
      if (main.scrollTop < top - 1 && performance.now() < until) frame = requestAnimationFrame(back);
    };
    back();
  });
  onMount(() => remote.follow());

  // Les messages et la barre de sélection flottent au-dessus du contenu, entre le menu et le panneau.
  $effect(() => {
    const root = document.documentElement.style;
    root.setProperty("--sidebar", shell.wide ? "236px" : "104px");
    root.setProperty("--panel", shell.panel ? "368px" : "0px");
    return () => { root.removeProperty("--sidebar"); root.removeProperty("--panel"); };
  });

  // Fenêtre cachée : le décor s'arrête aussi.
  let hidden = $state(document.hidden);
  // Le dernier panneau reste dessiné pendant qu'il se referme.
  let last = $state<View>("queue");
  $effect(() => { if (shell.panel) last = shell.panel; });
  const TITLES: Record<View, string> = { queue: tr("À suivre"), lyrics: tr("Paroles"), devices: tr("Appareils"), sleep: tr("Minuteur") };
</script>

<svelte:document onvisibilitychange={() => (hidden = document.hidden)} />

<div class="shell" class:still={!player.playing || hidden}>
  <Rail />
  <main bind:this={main} onwheel={() => cancelAnimationFrame(frame)}>{@render children()}</main>
  <aside class:open={!!shell.panel} inert={!shell.panel} aria-label={TITLES[last]}>
    <div class="in in-panel">
      <header><h2>{TITLES[last]}</h2><button class="m3-round" onclick={() => shell.close()} aria-label={tr("Fermer le panneau")}><Icon name="close" /></button></header>
      <div class="view">{#if shell.panel}<PanelView view={shell.panel} visible={!player.nowPlayingOpen} />{/if}</div>
    </div>
  </aside>
  <Bar />
  <Full />
  <Dialog />
</div>

<style>
  .shell { position: fixed; inset: 0; display: grid; grid-template: minmax(0, 1fr) auto / auto minmax(0, 1fr) auto; column-gap: 12px; padding: 12px; background: var(--md-surface); }
  main { position: relative; overflow: hidden auto; border-radius: 32px; scrollbar-width: thin; scrollbar-color: var(--md-surface-container-highest) transparent; }
  aside { width: 0; margin-left: -12px; overflow: hidden; border-radius: 32px; background: var(--md-surface-container); transition: width 0.45s var(--soft), margin 0.45s var(--soft); }
  aside.open { width: 356px; margin-left: 0; }
  .in { width: 356px; height: 100%; padding: 18px; display: flex; flex-direction: column; gap: 14px; }
  header { display: flex; justify-content: space-between; align-items: center; } .view { flex: 1; min-height: 0; }
  /* Fenêtre étroite : le panneau passe par-dessus le contenu au lieu de le serrer. */
  @media (max-width: 1200px) {
    aside { position: absolute; z-index: 10; top: 12px; right: 12px; bottom: 124px; margin: 0; } aside.open { margin: 0; box-shadow: 0 12px 48px rgba(0, 0, 0, 0.7); }
  }
</style>
