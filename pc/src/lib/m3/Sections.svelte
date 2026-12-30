<script lang="ts">
  import { tr } from "../i18n";
  import { page } from "$app/state";
  /** Les parties de la bibliothèque, à un clic en haut de chacune. */
  const all = [["favorites", tr("Favoris")], ["playlists", tr("Playlists")], ["albums", tr("Albums")], ["artists", tr("Artistes")], ["downloads", tr("Téléchargements")], ["files", tr("Mes fichiers")], ["history", tr("Historique")]];
</script>

<nav class="m3-chips" aria-label={tr("Bibliothèque")}>{#each all as [tab, label]}<a class="m3-chip" href="/library/{tab}" aria-current={page.url.pathname === `/library/${tab}` ? "page" : undefined}>{label}</a>{/each}</nav>

<style> nav { margin-bottom: 18px; } </style>
