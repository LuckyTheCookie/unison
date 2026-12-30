<script lang="ts">
  import Icon from "./Icon.svelte";
  import Shape from "./Shape.svelte";
  import type { ShapeName } from "./shapes";
  /** Les réponses possibles d'un jeu, en un bloc. [correct] une fois connue colore la bonne et la mauvaise. */
  let { choices, chosen = null, correct, disabled = false, onpick }: { choices: string[]; chosen?: number | null; correct?: number; disabled?: boolean; onpick: (i: number) => void } = $props();
  const SHAPES: ShapeName[] = ["cookie4", "clover4", "sunny", "pentagon", "cookie9", "gem"];
</script>

<div class="answers">
  {#each choices as c, i}
    {@const right = correct === i}
    <button class="morph" class:chosen={chosen === i} class:right class:wrong={chosen === i && correct !== undefined && !right} {disabled} onclick={() => onpick(i)}>
      <Shape shape={SHAPES[i % SHAPES.length]} hover="circle" size="46px" color="var(--mark)"><span class="k">{#if right}<Icon name="check" size={24} />{:else}{i + 1}{/if}</span></Shape><span>{c}</span>
    </button>
  {/each}
</div>

<style>
  .answers { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 5px; width: 100%; border-radius: 36px; overflow: hidden; }
  button { --mark: var(--md-primary); --ink: var(--md-on-primary); display: flex; align-items: center; gap: 16px; min-height: 92px; padding: 16px 22px; border-radius: 10px; font-size: 18px; font-weight: 600; text-align: left; overflow-wrap: anywhere; background: var(--md-surface-container-high); transition: border-radius 0.4s var(--spring), background-color 0.2s, color 0.2s, opacity 0.2s; }
  button:not(:disabled):hover, .chosen { border-radius: 46px; background: var(--md-secondary-container); color: var(--md-on-secondary-container); } button:focus-visible { outline-offset: -4px; }
  .k { display: grid; place-items: center; color: var(--ink); font: 800 20px/1 var(--brand); }
  button:disabled:not(.chosen, .right) { opacity: 0.55; }
  .right { border-radius: 46px; background: var(--md-primary); color: var(--md-on-primary); --mark: var(--md-on-primary); --ink: var(--md-primary); } .wrong { background: var(--md-error); color: var(--md-on-error); --mark: var(--md-on-error); --ink: var(--md-error); }
</style>
