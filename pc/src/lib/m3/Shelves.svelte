<script lang="ts">
  import Deck from "./Deck.svelte";
  import People from "./People.svelte";
  import { mixedCards, only, peopleOf } from "./items";
  import type { Section } from "../types";
  /** Les rangées que YouTube Music propose sous une page : des artistes, ou des cartes. */
  let { sections }: { sections: Section[] } = $props();
</script>

{#each sections as s, i (s.title + i)}
  {#if only(s.items, "artist")}<People title={s.title} items={peopleOf(s.items)} />{:else}<Deck title={s.title} items={mixedCards(s.items)} />{/if}
{/each}
