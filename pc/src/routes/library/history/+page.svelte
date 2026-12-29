<script lang="ts">
  import { goto } from "$app/navigation";
  // Cette page n'existe qu'en Material 3 (src/lib/m3/pages) ; ailleurs, on ouvre les favoris.
  goto("/library/favorites", { replaceState: true });
</script>
