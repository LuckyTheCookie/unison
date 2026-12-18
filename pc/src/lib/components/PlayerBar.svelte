<script lang="ts">
  import { Heart, Volume2, VolumeX, Volume1, ChevronUp, ListMusic, Mic2, Play, Pause, SkipForward, LoaderCircle } from "@lucide/svelte";
  import Cover from "./Cover.svelte";
  import Transport from "./Transport.svelte";
  import Progress from "./Progress.svelte";
  import Slider from "./Slider.svelte";
  import DevicePicker from "./DevicePicker.svelte";
  import SleepButton from "./SleepButton.svelte";
  import { player } from "../player.svelte";
  import { MOBILE_QUERY } from "../platform";
  const t = $derived(player.current);
  const fav = $derived(t ? player.isFav(t.id) : false);
  let lastVol = 1;
  // Barre de progression du mini lecteur (téléphone), redessinée à chaque image tant que la musique joue.
  let fill = $state(0);
  const phone = matchMedia(MOBILE_QUERY);
  let small = $state(phone.matches);
  $effect(() => {
    const on = () => (small = phone.matches);
    phone.addEventListener("change", on);
    return () => phone.removeEventListener("change", on);
  });
  $effect(() => {
    if (!small) return;
    const playing = player.playing;
    player.snap;
    let raf = 0;
    const tick = () => {
      const d = player.current?.durationMs ?? 0;
      fill = d ? player.position() / d : 0;
      if (playing) raf = requestAnimationFrame(tick);
    };
    tick();
    return () => cancelAnimationFrame(raf);
  });
  function mute() { if (player.volume > 0) { lastVol = player.volume; player.setVolume(0); } else player.setVolume(lastVol || 1); }
</script>

<div class="bar glass" class:idle={!t}>
  <button class="now" onclick={() => (player.nowPlayingOpen = true)} disabled={!t}>
    <Cover src={t?.cover} size={60} radius={12} />
    <div class="meta">
      <div class="title ellipsis">{t?.title ?? "Rien en lecture"}</div>
      <div class="artist ellipsis muted">{t?.artist ?? "Choisis un titre pour commencer"}</div>
    </div>
  </button>
  {#if t}
    <div class="mini">
      <button class="icon-btn" onclick={() => player.toggle()} aria-label={player.playing ? "Pause" : "Lecture"}>
        {#if player.loading && player.playing}<LoaderCircle size={24} class="spin" />{:else if player.playing}<Pause size={24} fill="currentColor" />{:else}<Play size={24} fill="currentColor" />{/if}
      </button>
      <button class="icon-btn" onclick={() => player.cmd({ t: "skip" })} aria-label="Suivant"><SkipForward size={22} fill="currentColor" /></button>
    </div>
    <i class="line" style="transform:scaleX({fill})"></i>
    <button class="icon-btn fav" class:on={fav} onclick={() => player.toggleFav(t)} aria-label="Favori"><Heart size={19} fill={fav ? "currentColor" : "none"} /></button>
  {/if}

  <div class="center">
    <Transport />
    <Progress />
  </div>

  <div class="right">
    <DevicePicker />
    <button class="icon-btn" onclick={() => { player.panel = "lyrics"; player.nowPlayingOpen = true; }} aria-label="Paroles" disabled={!t}><Mic2 size={18} /></button>
    <button class="icon-btn" onclick={() => { player.panel = "queue"; player.nowPlayingOpen = true; }} aria-label="File d'attente" disabled={!t}><ListMusic size={18} /></button>
    <SleepButton />
    <button class="icon-btn" onclick={mute} aria-label="Volume">
      {#if player.volume === 0}<VolumeX size={18} />{:else if player.volume < 0.5}<Volume1 size={18} />{:else}<Volume2 size={18} />{/if}
    </button>
    <div class="vol"><Slider value={player.volume} max={1} live oninput={(v) => player.setVolume(v)} /></div>
    <button class="icon-btn" onclick={() => (player.nowPlayingOpen = true)} aria-label="Agrandir" disabled={!t}><ChevronUp size={20} /></button>
  </div>
</div>

<style>
  .bar { position: fixed; z-index: 30; left: calc(var(--sidebar) + 4px); right: 16px; bottom: 14px; height: var(--player-h); border-radius: 26px; display: grid; grid-template-columns: minmax(200px, 1fr) auto minmax(260px, 1fr) minmax(0, 0);
    display: flex; align-items: center; gap: 14px; padding: 0 20px 0 14px; box-shadow: 0 20px 60px -20px rgba(0,0,0,0.8), inset 0 1px 0 rgba(255,255,255,0.06); background: linear-gradient(135deg, color-mix(in srgb, var(--c1) 10%, rgba(255,255,255,0.05)), rgba(255,255,255,0.03)); transition: background 1.2s; }
  .now { display: flex; align-items: center; gap: 14px; width: 28%; min-width: 0; text-align: left; border-radius: 16px; padding: 4px; }
  .now:disabled { cursor: default; }
  .now :global(.cover) { box-shadow: 0 8px 24px -8px rgba(0,0,0,0.7); }
  .meta { min-width: 0; } .title { font-weight: 700; } .artist { font-size: 13px; }
  .center { flex: 1; display: flex; flex-direction: column; align-items: center; gap: 2px; min-width: 0; max-width: 640px; margin: 0 auto; }
  .right { display: flex; align-items: center; gap: 2px; width: 28%; justify-content: flex-end; }
  .vol { width: 96px; }
  .idle .center { opacity: 0.5; }
  @media (max-width: 1000px) { .vol { display: none; } .now { width: 34%; } }
  .mini, .line { display: none; }
  @media (max-width: 760px) {
    .bar { left: 8px; right: 8px; bottom: calc(var(--tabbar-h) + 8px); height: var(--player-h); border-radius: 18px; padding: 0 6px 0 6px; gap: 4px; overflow: hidden;
      background: linear-gradient(135deg, color-mix(in srgb, var(--c1) 22%, #15151d), #121219); backdrop-filter: blur(30px); -webkit-backdrop-filter: blur(30px); }
    .bar.idle { display: none; }
    .now { flex: 1; width: auto; gap: 11px; }
    .now :global(.cover) { width: 48px !important; height: 48px !important; border-radius: 10px !important; }
    .title { font-size: 14px; } .artist { font-size: 12.5px; }
    .center, .right, .fav { display: none; }
    .mini { display: flex; align-items: center; }
    .mini .icon-btn { color: var(--text); width: 44px; height: 44px; }
    .line { display: block; position: absolute; left: 14px; right: 14px; bottom: 0; height: 2px; border-radius: 2px; background: var(--text); transform-origin: left; opacity: 0.85; }
  }
</style>
