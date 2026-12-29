<script lang="ts">
  import Art from "./Art.svelte";
  import Row from "./Row.svelte";
  import Shape from "./Shape.svelte";
  import { hash, shapeFor } from "./shapes";
  /** Des artistes, chacun découpé dans sa forme ; elle en prend une autre au survol. */
  let { title, items }: { title: string; items: { id: string; name: string; note?: string; cover?: string }[] } = $props();
</script>

<Row {title} count={items.length} min={132} max={8}>
  {#snippet children(from, to, per)}
    <div class="people" style="--n:{per}">
      {#each items.slice(from, to) as a (a.id)}
        <a class="morph" href="/artist/{encodeURIComponent(a.id)}"><span class="pic"><Shape shape={shapeFor(a.name)} hover={shapeFor(a.name + hash(a.name))}><Art src={a.cover} size={320} empty="person_fill" /></Shape></span><b class="ellipsis">{a.name}</b>{#if a.note}<small class="ellipsis">{a.note}</small>{/if}</a>
      {/each}
    </div>
  {/snippet}
</Row>

<style>
  .people { display: grid; grid-template-columns: repeat(var(--n), minmax(0, 1fr)); gap: 18px; }
  a { display: flex; flex-direction: column; align-items: center; text-align: center; border-radius: 24px; min-width: 0; } .pic { width: 100%; max-width: 190px; aspect-ratio: 1; margin-bottom: 10px; }
  b { font-weight: 600; font-size: 16px; max-width: 100%; } small { font-size: 13.5px; color: var(--md-on-surface-variant); max-width: 100%; }
</style>
