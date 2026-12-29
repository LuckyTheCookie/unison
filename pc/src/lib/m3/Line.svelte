<script lang="ts">
  import type { Snippet } from "svelte";
  import Icon from "./Icon.svelte";
  import Shape from "./Shape.svelte";
  import type { IconName } from "./icons";
  import type { ShapeName } from "./shapes";
  /** Une ligne de réglage dans un .m3-list : un symbole dans sa forme, ce qu'elle fait, et sa commande à droite ou dessous. */
  let { icon, shape, tone = 0, title, note = "", children, below }: { icon?: IconName; shape?: ShapeName; tone?: 0 | 1 | 2 | 3; title: string; note?: string; children?: Snippet; below?: Snippet } = $props();
  const TONES = [["primary-container", "on-primary-container"], ["tertiary-container", "on-tertiary-container"], ["secondary-container", "on-secondary-container"], ["surface-container-highest", "on-surface"]];
</script>

<div class="line">
  <div class="top">
    {#if icon && shape}<Shape {shape} size="52px" color="var(--md-{TONES[tone][0]})"><span style="color:var(--md-{TONES[tone][1]})"><Icon name={icon} size={26} /></span></Shape>{/if}
    <span class="n"><b>{title}</b>{#if note}<small>{note}</small>{/if}</span>
    {@render children?.()}
  </div>
  {#if below}<div class="below">{@render below()}</div>{/if}
</div>

<style>
  .line { padding: 18px 22px; background: var(--md-surface-container-high); } :global(.m3-list) > .line:first-child { border-top-left-radius: 30px; border-top-right-radius: 30px; } :global(.m3-list) > .line:last-child { border-bottom-left-radius: 30px; border-bottom-right-radius: 30px; }
  .top { display: flex; align-items: center; gap: 18px; min-height: 44px; } .n { flex: 1; min-width: 0; } b { display: block; font-size: 17px; font-weight: 600; overflow-wrap: anywhere; } small { display: block; margin-top: 2px; font-size: 14px; color: var(--md-on-surface-variant); overflow-wrap: anywhere; user-select: text; }
  .below { margin-top: 16px; }
</style>
