<script lang="ts">
  import Lyrics from "../components/Lyrics.svelte";
  import Queue from "./Queue.svelte";
  import Devices from "./Devices.svelte";
  import Sleep from "./Sleep.svelte";
  import type { View } from "./layout.svelte";
  let { view, visible }: { view: View; visible: boolean } = $props();
</script>

{#if view === "queue"}<Queue />{:else if view === "lyrics"}<Lyrics {visible} />{:else if view === "devices"}<Devices />{:else}<Sleep />{/if}
