<script lang="ts">
  import { page } from "$app/state";
  /** Les parties de la bibliothèque, à un clic en haut de chacune. */
  const all = [["favorites", "Favoris"], ["playlists", "Playlists"], ["albums", "Albums"], ["artists", "Artistes"], ["downloads", "Téléchargements"], ["files", "Mes fichiers"], ["history", "Historique"]];
</script>

<nav class="m3-chips" aria-label="Bibliothèque">{#each all as [tab, label]}<a class="m3-chip" href="/library/{tab}" aria-current={page.url.pathname === `/library/${tab}` ? "page" : undefined}>{label}</a>{/each}</nav>

<style> nav { margin-bottom: 18px; } </style>
