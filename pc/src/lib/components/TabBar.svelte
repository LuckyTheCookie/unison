<script lang="ts">
  import { page } from "$app/state";
  import { House, Search, Library } from "@lucide/svelte";
  import { TABS, tabOf } from "../platform";
  // Fenêtre étroite d'ordinateur : trois onglets comme sur Android. Sur iPhone, ce sont ceux d'UIKit (chrome.rs).
  const tabs = [
    { label: "Accueil", icon: House },
    { label: "Rechercher", icon: Search },
    { label: "Bibliothèque", icon: Library },
  ];
  const current = $derived(tabOf(page.url.pathname));
</script>

<nav class="tabbar">
  {#each tabs as t, i}
    <a href={TABS[i]} class:active={current === i} aria-label={t.label}><t.icon size={23} strokeWidth={current === i ? 2.4 : 1.9} /><span>{t.label}</span></a>
  {/each}
</nav>

<style>
  .tabbar { display: none; }
  @media (max-width: 760px) {
    .tabbar { position: fixed; z-index: 40; left: 10px; right: 10px; bottom: calc(var(--safe-bottom) + 8px); height: 60px; display: flex; border-radius: 20px;
      background: color-mix(in srgb, #161618 78%, transparent); backdrop-filter: blur(24px) saturate(1.6); -webkit-backdrop-filter: blur(24px) saturate(1.6); border: 0.5px solid rgba(255,255,255,0.08); }
    :global(.native-chrome) .tabbar { display: none; }
    a { flex: 1; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 2px; color: rgba(255,255,255,0.45); font-size: 12px; font-weight: 500; transition: color 0.2s; }
    a.active { color: #fff; }
    a:active { transform: scale(0.92); }
  }
</style>
