<script lang="ts">
  import { clipCovers } from "$lib/clipCovers.svelte";
  import { tr } from "../i18n";
  import Art from "./Art.svelte";
  import Icon from "./Icon.svelte";
  import PanelView from "./PanelView.svelte";
  import Seek from "./Seek.svelte";
  import Shape from "./Shape.svelte";
  import Transport from "./Transport.svelte";
  import { decorFor, shapeFor } from "./shapes";
  import type { View } from "./layout.svelte";
  import { player } from "../player.svelte";
  import { plural } from "../format";

  let view = $state<View>("lyrics");
  const t = $derived(player.current);
  const open = $derived(player.nowPlayingOpen);
  const fav = $derived(t ? player.isFav(t.id) : false);
  const decor = $derived(decorFor(t?.id ?? ""));
  const tabs: [View, string][] = [["lyrics", tr("Paroles")], ["queue", tr("File")]];
</script>

<svelte:window onkeydown={(e) => open && e.key === "Escape" && (player.nowPlayingOpen = false)} />

<section class="full" class:open class:still={!open} inert={!open} aria-label={tr("Lecteur plein écran")}>
  <header>
    <button class="m3-btn low" onclick={() => (player.nowPlayingOpen = false)}><Icon name="keyboard_arrow_down" />{tr("Réduire")}</button>
    {#if player.shared}<span class="who"><Icon name="group_fill" size={20} />{plural(player.snap.members.length, "auditeur", "auditeurs")}</span>{/if}
    <div class="tabs">
      <button class="m3-round" class:lit={view === "sleep"} aria-pressed={view === "sleep"} aria-label={tr("Minuteur de sommeil")} title={tr("Minuteur de sommeil")} onclick={() => (view = view === "sleep" ? "lyrics" : "sleep")}><Icon name="bedtime" /></button>
      {#each tabs as [v, label]}<button class="tab" aria-pressed={view === v} onclick={() => (view = v)}>{label}</button>{/each}
    </div>
  </header>
  <div class="stage">
    <div class="room"><div class="arts">
      <div class="d1"><Shape shape={decor[0]} color="var(--md-primary-container)" spin={-60} /></div>
      <div class="d2"><Shape shape={decor[1]} color="var(--md-tertiary-container)" spin={30} /></div>
      <div class="pic"><Shape shape={shapeFor(t?.id ?? "")}><Art src={clipCovers.of(t)} size={800} zoom={1.12} /></Shape></div>
    </div></div>
    <div class="ttl">
      <div><h1 class="clamp2" class:long={(t?.title.length ?? 0) > 18}>{t?.title ?? ""}</h1><p class="ellipsis">{t?.artist ?? ""}{#if t?.album}&nbsp;· {t.album}{/if}</p></div>
      {#if t}<button class="m3-round heart" class:lit={fav} aria-pressed={fav} aria-label={tr("Favori")} onclick={() => player.toggleFav(t)}><Icon name={fav ? "favorite_fill" : "favorite"} size={28} /></button>{/if}
    </div>
    <Transport big />
    <div class="line"><Seek active={open} /></div>
  </div>
  <div class="side">{#if open}<PanelView {view} visible={open} />{/if}</div>
</section>

<style>
  .full { position: fixed; inset: 0; z-index: 50; background: var(--md-surface); display: grid; grid-template-rows: minmax(0, 1fr); grid-template-columns: minmax(0, 1.05fr) minmax(0, 1fr); gap: 5%; padding: 80px 5% 34px; align-items: center; overflow: hidden;
    transform: translateY(103%); visibility: hidden; transition: transform 0.6s var(--soft), visibility 0s 0.6s; }
  .full.open { transform: none; visibility: visible; transition-delay: 0s; }
  header { position: absolute; z-index: 2; top: 18px; left: 24px; right: 24px; display: flex; justify-content: space-between; align-items: center; }
  .who { display: flex; gap: 8px; align-items: center; font-weight: 600; color: var(--md-primary); }
  .tabs { display: flex; gap: 3px; align-items: center; } .tabs .m3-round { margin-right: 8px; }
  .tab { width: 130px; height: 48px; background: var(--md-surface-container-highest); font-weight: 600; border-radius: 10px 24px 24px 10px; transition: border-radius 0.4s var(--spring), background-color 0.25s; } .tab:nth-of-type(2) { border-radius: 24px 10px 10px 24px; }
  .tab[aria-pressed="true"] { background: var(--md-primary); color: var(--md-on-primary); border-radius: 24px; }
  .lit { background: var(--md-primary); color: var(--md-on-primary); border-radius: 15px; } .lit:hover { background: var(--md-primary); }
  .stage { height: 100%; display: grid; grid-template: minmax(0, 1fr) auto auto auto / minmax(0, 1fr); justify-items: center; gap: clamp(12px, 2.4vh, 24px); min-width: 0; }
  /* La pochette prend la place que laisse le titre, décor compris : la barre de progression reste toujours visible. */
  .room { width: 100%; height: 100%; container-type: size; display: grid; place-items: center; }
  .arts { position: relative; width: min(71cqh, 66cqw, 480px); aspect-ratio: 1; }
  .arts > div { position: absolute; } .d1 { inset: -19%; } .d2 { width: 46%; aspect-ratio: 1; right: -26%; top: -15%; } .pic { inset: 0; }
  .ttl { display: flex; align-items: center; gap: 14px; width: 100%; max-width: 540px; } .ttl > div { flex: 1; min-width: 0; }
  h1 { font-size: clamp(34px, 6vh, 54px); } h1.long { font-size: clamp(26px, 4.2vh, 38px); } p { font-size: 18px; font-weight: 600; margin-top: 6px; color: var(--md-on-surface-variant); }
  .heart { width: 56px; height: 56px; border-radius: 28px; background: var(--md-surface-container-high); } .heart.lit { background: var(--md-primary); border-radius: 18px; }
  .line { width: 100%; max-width: 540px; color: var(--md-primary); }
  .side { align-self: stretch; min-height: 0; min-width: 0; }
  @media (max-height: 760px) { .full { padding-bottom: 20px; } h1 { font-size: 34px; } h1.long { font-size: 26px; } }
</style>
