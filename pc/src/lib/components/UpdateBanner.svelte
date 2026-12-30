<script lang="ts">
  import { tr } from "../i18n";
  import { onMount } from "svelte";
  import { X, Download } from "@lucide/svelte";
  import { update } from "../update.svelte";

  onMount(() => { update.check(); });
  const percent = $derived(update.progress === null ? null : Math.round(update.progress * 100));
</script>

{#if update.available && !update.dismissed}
  <div class="banner" role="status">
    <Download size={18} />
    <div>
      <b>{tr("Unison {version} est disponible", { version: update.available.version })}</b>
      {#if percent !== null}<div class="muted">{tr("Téléchargement… {n} %", { n: percent })}</div>{/if}
    </div>
    {#if percent === null}
      <button class="btn primary" onclick={() => update.install()}>{update.available.installable ? tr("Installer et redémarrer") : tr("Télécharger")}</button>
      <button class="icon-btn" onclick={() => (update.dismissed = true)} aria-label={tr("Plus tard")} title={tr("Plus tard")}><X size={17} /></button>
    {/if}
  </div>
{/if}

<style>
  .banner { position: fixed; z-index: 45; top: 14px; right: 18px; display: flex; align-items: center; gap: 14px; padding: 10px 12px 10px 18px; border-radius: 18px; background: rgba(24,24,34,0.96); border: 1px solid color-mix(in srgb, var(--c1) 50%, transparent); box-shadow: 0 24px 60px -10px rgba(0,0,0,0.8); }
</style>
