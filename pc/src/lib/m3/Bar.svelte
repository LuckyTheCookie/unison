<script lang="ts">
  import { clipCovers } from "$lib/clipCovers.svelte";
  import { tr } from "../i18n";
  import Art from "./Art.svelte";
  import Icon from "./Icon.svelte";
  import Seek from "./Seek.svelte";
  import Shape from "./Shape.svelte";
  import Transport from "./Transport.svelte";
  import type { IconName } from "./icons";
  import { remote } from "./remote.svelte";
  import { shapeFor } from "./shapes";
  import { shell, type View } from "./layout.svelte";
  import { player } from "../player.svelte";

  const t = $derived(player.current);
  const fav = $derived(t ? player.isFav(t.id) : false);
  let last = 1;
  function mute() { if (player.volume > 0) { last = player.volume; player.setVolume(0); } else player.setVolume(last || 1); }
  const views: [View, string, IconName][] = [["lyrics", tr("Paroles"), "lyrics"], ["queue", tr("File d'attente"), "queue_music"], ["devices", tr("Appareils"), "speaker"], ["sleep", tr("Minuteur de sommeil"), "bedtime"]];
</script>

<section class="bar" aria-label={tr("Lecteur")}>
  <button class="now" disabled={!t} onclick={() => shell.openPlayer()} aria-label={t ? tr("Ouvrir le lecteur : {title}, {artist}", { title: t.title, artist: t.artist }) : undefined}>
    <Shape shape={shapeFor(t?.id ?? "")} size="78px" spin={16} steady><Art src={clipCovers.of(t)} size={226} zoom={1.2} /></Shape>
    <span class="txt">
      <b class="ellipsis">{t?.title ?? tr("Rien en lecture")}</b>
      <span class="ellipsis">{t?.artist ?? tr("Choisis un titre pour commencer")}</span>
      {#if remote.status.target}<small class="ellipsis">{tr("Sur {device}", { device: remote.target?.name ?? tr("un autre appareil") })}</small>{/if}
    </span>
  </button>
  <div class="mid"><Transport /><Seek /></div>
  <div class="tools">
    {#if t}<button class="m3-round" class:on={fav} aria-pressed={fav} aria-label={tr("Favori")} onclick={() => player.toggleFav(t)}><Icon name={fav ? "favorite_fill" : "favorite"} /></button>{/if}
    {#each views as [v, label, icon]}<button class="m3-round" class:on={shell.panel === v} class:set={v === "sleep" && !!player.sleep} aria-pressed={shell.panel === v} aria-label={label} title={label} onclick={() => shell.toggle(v)}><Icon name={icon} /></button>{/each}
    <button class="m3-round mute" onclick={mute} aria-label={player.volume ? tr("Couper le son") : tr("Remettre le son")}><Icon name={player.volume ? "volume_up" : "volume_off"} /></button>
    <input class="vol" type="range" min="0" max="1" step="0.05" value={player.volume} aria-label={tr("Volume")} oninput={(e) => player.setVolume(+e.currentTarget.value)} onpointerup={(e) => e.currentTarget.blur()} />
  </div>
</section>

<style>
  .bar { grid-column: 1 / -1; margin-top: 12px; height: 100px; border-radius: 50px; background: var(--md-primary-container); color: var(--md-on-primary-container);
    display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1.3fr) minmax(0, 1fr); align-items: center; gap: 20px; padding: 0 24px 0 11px; }
  .bar :focus-visible { outline-color: var(--md-on-primary-container); }
  .now { display: flex; align-items: center; gap: 16px; min-width: 0; text-align: left; border-radius: 40px; } .now:disabled { cursor: default; }
  .txt { min-width: 0; display: flex; flex-direction: column; font-weight: 600; } b { font-size: 19px; font-stretch: 112%; font-weight: 700; line-height: 1.25; } small { font-size: 13px; font-weight: 700; opacity: 0.8; }
  .mid { display: grid; justify-items: center; gap: 3px; min-width: 0; }
  .tools { display: flex; justify-content: flex-end; align-items: center; gap: 2px; min-width: 0; }
  .on { background: var(--md-on-primary-container); color: var(--md-primary-container); border-radius: 15px; } .on:hover { background: var(--md-on-primary-container); }
  .set:not(.on) { box-shadow: inset 0 0 0 3px currentColor; }
  .vol { width: 84px; height: 28px; margin: 0 6px 0 4px; appearance: none; cursor: pointer; background: linear-gradient(currentColor, currentColor) center / 100% 5px no-repeat; }
  .vol::-webkit-slider-thumb { appearance: none; width: 6px; height: 22px; border-radius: 3px; background: currentColor; box-shadow: 0 0 0 4px var(--md-primary-container); }
  @media (max-width: 1240px) { .vol { display: none; } .bar { gap: 14px; } }
  @media (max-width: 1020px) { .tools .m3-round { width: 38px; height: 38px; } .now { gap: 12px; } b { font-size: 17px; } }
</style>
