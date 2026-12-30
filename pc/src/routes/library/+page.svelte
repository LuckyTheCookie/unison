<script lang="ts">
  import { goto } from "$app/navigation";
  // L'entrée de la bibliothèque n'existe qu'en Material 3 (src/lib/m3/pages/Library.svelte) ; ailleurs, on ouvre les favoris.
  goto("/library/favorites", { replaceState: true });
</script>
