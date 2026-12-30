<script lang="ts">
  import type { Snippet } from "svelte";
  import Icon from "./Icon.svelte";
  import Shape from "./Shape.svelte";
  import type { IconName } from "./icons";
  import type { ShapeName } from "./shapes";
  /** Une page qui n'a encore rien à montrer, ou qui n'a pas pu se charger. */
  let { icon, shape = "cookie9", title, text = "", children }: { icon: IconName; shape?: ShapeName; title: string; text?: string; children?: Snippet } = $props();
</script>

<div class="empty">
  <Shape {shape} size="150px" color="var(--md-secondary-container)"><span><Icon name={icon} size={62} /></span></Shape>
  <h2>{title}</h2>{#if text}<p>{text}</p>{/if}{@render children?.()}
</div>

<style>
  .empty { display: flex; flex-direction: column; align-items: center; text-align: center; gap: 12px; padding: 52px 20px; } span { color: var(--md-on-secondary-container); } h2 { margin-top: 10px; } p { max-width: 460px; color: var(--md-on-surface-variant); user-select: text; }
</style>
