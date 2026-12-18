<script lang="ts">
  import { page } from "$app/state";
  import { House, Search, Library, Users, Settings } from "@lucide/svelte";
  // Sur téléphone, la barre latérale devient ces cinq onglets ; « Bibliothèque » mène aux autres pages.
  const tabs = [
    { href: "/", label: "Accueil", icon: House },
    { href: "/search", label: "Rechercher", icon: Search },
    { href: "/library", label: "Bibliothèque", icon: Library, also: ["/wrapped", "/blind", "/collection", "/playlist", "/artist"] },
    { href: "/together", label: "Ensemble", icon: Users },
    { href: "/settings", label: "Réglages", icon: Settings },
  ];
  const is = (t: (typeof tabs)[number]) =>
    t.href === "/" ? page.url.pathname === "/" : [t.href, ...(t.also ?? [])].some((h) => page.url.pathname.startsWith(h));
</script>

<nav class="tabbar">
  {#each tabs as t}
    <a href={t.href} class:active={is(t)} aria-label={t.label}><t.icon size={23} strokeWidth={is(t) ? 2.4 : 1.9} /><span>{t.label}</span></a>
  {/each}
</nav>

<style>
  .tabbar { display: none; }
  @media (max-width: 760px) {
    .tabbar { position: fixed; z-index: 40; left: 0; right: 0; bottom: 0; height: var(--tabbar-h); padding-bottom: var(--safe-bottom); display: flex;
      background: color-mix(in srgb, var(--bg) 82%, transparent); backdrop-filter: blur(24px) saturate(1.6); -webkit-backdrop-filter: blur(24px) saturate(1.6); border-top: 1px solid var(--line); }
    a { flex: 1; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 3px; color: var(--faint); font-size: 10.5px; font-weight: 650; transition: color 0.2s; }
    a.active { color: var(--text); }
    a:active { transform: scale(0.94); }
  }
</style>
