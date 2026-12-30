<script lang="ts">
  import Icon from "./Icon.svelte";
  let { on, label, onchange }: { on: boolean; label: string; onchange: (on: boolean) => void } = $props();
</script>

<button class="sw" role="switch" aria-checked={on} aria-label={label} onclick={() => onchange(!on)}><i><Icon name={on ? "check" : "close"} size={17} /></i></button>

<style>
  .sw { width: 60px; height: 36px; border-radius: 18px; padding: 0 6px; flex: none; background: var(--md-surface-container-highest); box-shadow: inset 0 0 0 2px var(--md-on-surface-variant); transition: background-color 0.25s; }
  i { display: grid; place-items: center; width: 24px; height: 24px; border-radius: 12px; background: var(--md-on-surface-variant); color: var(--md-surface-container-highest); transition: transform 0.4s var(--spring), background-color 0.2s; }
  .sw[aria-checked="true"] { background: var(--md-primary); box-shadow: none; } .sw[aria-checked="true"] i { transform: translateX(24px) scale(1.12); background: var(--md-on-primary); color: var(--md-primary); }
</style>
