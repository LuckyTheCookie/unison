<script lang="ts">
  import { icon, type IconName } from "./icons";
  let { name, size = 24 }: { name: IconName; size?: number } = $props();
  const i = $derived(icon(name));
</script>

<svg class="ic" viewBox={i.box} width={size} height={size} aria-hidden="true"><path d={i.path} /></svg>

<style>
  .ic { display: block; flex: none; fill: currentColor; }
</style>
