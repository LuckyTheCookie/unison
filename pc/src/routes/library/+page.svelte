<script lang="ts">
  import { Heart, ListMusic, Disc3, Mic2, Download, HardDrive, Sparkles, Trophy, ChevronRight } from "@lucide/svelte";
  // Le sommaire de la bibliothèque, pour l'onglet du téléphone (sur ordinateur, ces entrées sont dans la barre latérale).
  const entries = [
    { href: "/library/favorites", label: "Favoris", icon: Heart },
    { href: "/library/playlists", label: "Playlists", icon: ListMusic },
    { href: "/library/albums", label: "Albums & playlists", icon: Disc3 },
    { href: "/library/artists", label: "Artistes suivis", icon: Mic2 },
    { href: "/library/downloads", label: "Téléchargements", icon: Download },
    { href: "/library/files", label: "Mes fichiers", icon: HardDrive },
  ];
  const more = [
    { href: "/wrapped", label: "Wrapped", icon: Sparkles },
    { href: "/blind", label: "Blind test", icon: Trophy },
  ];
</script>

<div class="page">
  <h1>Bibliothèque</h1>
  {#each [entries, more] as group}
    <nav class="list glass">
      {#each group as e}
        <a href={e.href}><span class="ic"><e.icon size={20} /></span>{e.label}<ChevronRight size={18} class="chev" /></a>
      {/each}
    </nav>
  {/each}
</div>

<style>
  h1 { margin-bottom: 18px; }
  .list { border-radius: var(--radius); padding: 4px 0; margin-bottom: 18px; }
  a { display: flex; align-items: center; gap: 14px; padding: 12px 16px; font-weight: 650; font-size: 16px; }
  a + a { border-top: 1px solid var(--line); }
  a:active { background: var(--surface-2); }
  .ic { width: 34px; height: 34px; border-radius: 10px; display: grid; place-items: center; color: #fff;
    background: linear-gradient(135deg, var(--c1), color-mix(in srgb, var(--c1) 50%, var(--c2))); }
  a :global(.chev) { margin-left: auto; color: var(--faint); }
</style>
