<script lang="ts">
  import { tr } from "../i18n";
  import * as api from "../api";
  import Icon from "./Icon.svelte";
  import Shape from "./Shape.svelte";
  import Switch from "./Switch.svelte";
  import { remote } from "./remote.svelte";
  import { shapeFor } from "./shapes";

  let auto = $state(localStorage.getItem("autoResume") === "1");
  const here = $derived(!remote.status.target);
  function resume(on: boolean) { auto = on; localStorage.setItem("autoResume", on ? "1" : "0"); }
</script>

<div class="devices">
  <div class="m3-list">
    <button class="dev" aria-pressed={here} onclick={() => api.remoteChoose(null)}>
      <Shape shape="cookie4" size="50px" color={here ? "var(--md-on-primary-container)" : "var(--md-primary)"}><span style="color:{here ? 'var(--md-primary-container)' : 'var(--md-on-primary)'}"><Icon name="computer" /></span></Shape>
      <span><b>{tr("Ce PC")}</b><small>{here ? tr("La musique joue ici") : tr("Reprendre la musique ici")}</small></span>
    </button>
    {#each remote.status.devices as d (d.id)}
      {@const on = remote.status.target === d.id}
      <button class="dev" aria-pressed={on} disabled={!d.pickable} onclick={() => api.remoteChoose(d.id)}>
        <Shape shape={shapeFor(d.id)} size="50px" color={on ? "var(--md-on-primary-container)" : "var(--md-secondary-container)"}><span style="color:{on ? 'var(--md-primary-container)' : 'var(--md-on-secondary-container)'}"><Icon name="smartphone" /></span></Shape>
        <span><b class="ellipsis">{d.name}</b><small>{!d.pickable ? tr("À mettre à jour") : on ? tr("La musique joue là-bas") : d.playing ? tr("En train de jouer") : tr("Disponible")}</small></span>
      </button>
    {/each}
  </div>
  {#if !remote.status.devices.length}<p>{tr("Ouvre Unison sur ton téléphone, avec le même compte, pour le voir ici.")}</p>{/if}
  <div class="auto"><span>{tr("Reprendre automatiquement sur ce PC au démarrage")}</span><Switch on={auto} label={tr("Reprise automatique")} onchange={resume} /></div>
</div>

<style>
  .devices { height: 100%; overflow: hidden auto; scrollbar-width: none; display: flex; flex-direction: column; gap: 14px; }
  .dev { display: flex; align-items: center; gap: 14px; padding: 14px 16px; text-align: left; background: var(--md-surface-container-high); transition: background-color 0.25s, border-radius 0.35s var(--soft); }
  .dev:hover { background: var(--md-surface-container-highest); }
  .m3-list > .dev[aria-pressed="true"] { background: var(--md-primary-container); color: var(--md-on-primary-container); border-radius: 40px; }
  .dev:disabled { opacity: 0.5; pointer-events: none; }
  .dev > span:last-child { min-width: 0; display: flex; flex-direction: column; } b { font-weight: 600; font-size: 16px; } small { font-size: 13.5px; opacity: 0.86; }
  p { color: var(--md-on-surface-variant); padding: 0 8px; }
  .auto { display: flex; align-items: center; justify-content: space-between; gap: 14px; padding: 16px 18px; border-radius: 26px; background: var(--md-surface-container-high); font-weight: 600; }
</style>
