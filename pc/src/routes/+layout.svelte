<script lang="ts">
  import "../app.css";
  import { onMount } from "svelte";
  import SharedBlind from "$lib/components/SharedBlind.svelte";
  import Sidebar from "$lib/components/Sidebar.svelte";
  import TabBar from "$lib/components/TabBar.svelte";
  import { listen } from "@tauri-apps/api/event";
  import { invoke } from "@tauri-apps/api/core";
  import { goto } from "$app/navigation";
  import * as api from "$lib/api";
  import { menu } from "$lib/ui.svelte";
  import { ios, native, phone, tabOf, fullscreen, TABS } from "$lib/platform";
  import { ChevronLeft } from "@lucide/svelte";
  import { page } from "$app/state";
  import { extract } from "$lib/wrapped/share";
  import PlayerBar from "$lib/components/PlayerBar.svelte";
  import NowPlaying from "$lib/components/NowPlaying.svelte";
  import ContextMenu from "$lib/components/ContextMenu.svelte";
  import SelectionBar from "$lib/components/SelectionBar.svelte";
  import Toasts from "$lib/components/Toasts.svelte";
  import ResumeBanner from "$lib/components/ResumeBanner.svelte";
  import UpdateBanner from "$lib/components/UpdateBanner.svelte";
  import { player } from "$lib/player.svelte";
  import { navigating } from "$app/state";

  let { children } = $props();
  /** Lien unison:// qui a ouvert l'appli (QR code scanné avec l'appareil photo, lien reçu dans Messages…). */
  async function opened() {
    const url = await invoke<string | null>("take_opened_link").catch(() => null);
    if (!url) return;
    if (url.startsWith("unison://join")) {
      await goto("/together");
      try { await api.togetherJoin(url); } catch (e) { player.toast(String(e)); }
    } else if (url.startsWith("unison://wrapped")) {
      const data = extract(url);
      if (data) goto(`/wrapped/quiz?d=${data}`);
    }
  }

  onMount(() => {
    player.init();
    document.documentElement.classList.toggle("ios", ios);
    opened();
    const off = listen("open-link", opened);
    const offChrome = ios ? listen<ChromeEvent>("chrome", (e) => chrome(e.payload)) : null;
    return () => { off.then((f) => f()); offChrome?.then((f) => f()); };
  });

  // ---- iPhone : onglets et mini lecteur natifs (UITabBar, capsule de verre), voir crates/unison-ios/src/chrome.rs ----
  type ChromeEvent = { t: "tab"; i: number } | { t: "open" } | { t: "toggle" } | { t: "next" } | { t: "inset"; h: number };
  let scroller: HTMLElement | undefined = $state();
  function chrome(e: ChromeEvent) {
    if (e.t === "tab") {
      const root = TABS[e.i];
      // Un nouvel appui sur l'onglet de la page affichée remonte en haut, comme partout sur iPhone.
      if (page.url.pathname === root) scroller?.scrollTo({ top: 0, behavior: "smooth" });
      else goto(root);
    } else if (e.t === "open") player.nowPlayingOpen = true;
    else if (e.t === "toggle") player.toggle();
    else if (e.t === "next") player.cmd({ t: "skip" });
    else document.documentElement.style.setProperty("--chrome-h", `${e.h}px`);
  }
  $effect(() => { document.documentElement.classList.toggle("native-chrome", native.chrome); });
  $effect(() => {
    if (!ios) return;
    const path = page.url.pathname;
    // Le menu d'un titre (en feuille) passe devant les onglets : ils s'effacent le temps qu'il est ouvert.
    const bar = native.chrome && !player.nowPlayingOpen && !player.snap.blind && !menu.open && !fullscreen(path);
    invoke("chrome_show", { bar, mini: true, tab: tabOf(path) }).catch(() => {});
  });
  $effect(() => {
    if (!ios) return;
    const t = player.current;
    // Pendant un blind test, le titre reste caché, jusque dans le mini lecteur.
    const blind = !!player.snap.blind;
    const now = t && { title: blind ? "Blind test" : t.title, artist: blind ? "Unison" : t.artist, playing: player.playing, cover: blind ? "" : t.cover };
    invoke("chrome_now", { now }).catch(() => {});
  });

  function key(e: KeyboardEvent) {
    if (player.snap.blind) return;
    const el = e.target as HTMLElement;
    if (el.tagName === "INPUT" || el.tagName === "TEXTAREA") return;
    if (e.code === "Space") { e.preventDefault(); player.toggle(); }
    else if (e.key === "ArrowRight" && e.ctrlKey) player.cmd({ t: "skip" });
    else if (e.key === "ArrowLeft" && e.ctrlKey) player.cmd({ t: "previous" });
  }
</script>

<svelte:window onkeydown={key} />

<div class="ambient"></div>
<Sidebar />
<TabBar />
<main bind:this={scroller} class:sub={phone.current && !TABS.includes(page.url.pathname as (typeof TABS)[number]) && !fullscreen(page.url.pathname)}>
  {#if phone.current && !TABS.includes(page.url.pathname as (typeof TABS)[number]) && !fullscreen(page.url.pathname)}
    <!-- Téléphone : retour, en pastille de verre comme les boutons de barre d'iOS 26 (balayer depuis le bord marche aussi). -->
    <button class="back" onclick={() => history.back()} aria-label="Retour"><ChevronLeft size={26} strokeWidth={2.2} /></button>
  {/if}
  {#key navigating.to?.url.pathname ?? ""}
    <div class="view">{@render children()}</div>
  {/key}
</main>
<div class="fade"></div>
<ResumeBanner />
<PlayerBar />
<NowPlaying />
<ContextMenu />
<SelectionBar />
<Toasts />
<UpdateBanner />
{#if player.snap.blind}
  <SharedBlind game={player.snap.blind} />
{/if}

<style>
  .ambient { position: fixed; inset: 0; z-index: 0; pointer-events: none;
    background: radial-gradient(60vw 50vh at 85% -10%, color-mix(in srgb, var(--c1) 26%, transparent), transparent 70%),
                radial-gradient(50vw 45vh at 10% 110%, color-mix(in srgb, var(--c2) 18%, transparent), transparent 70%); }
  main { position: relative; z-index: 1; margin-left: calc(var(--sidebar) + 4px); height: 100vh; overflow-y: auto; scroll-behavior: smooth; }
  @media (max-width: 760px) {
    main { margin-left: 0; height: 100dvh; -webkit-overflow-scrolling: touch; }
    .fade { height: calc(var(--tabbar-h) + var(--player-h) + 30px); }
  }
  .back { display: none; }
  @media (max-width: 760px) {
    .back { display: grid; place-items: center; position: fixed; z-index: 30; left: 14px; top: calc(var(--safe-top) + 8px); width: 44px; height: 44px; border-radius: 50%; color: var(--text);
      background: rgba(40,40,46,0.55); backdrop-filter: blur(20px) saturate(1.8); -webkit-backdrop-filter: blur(20px) saturate(1.8);
      border: 0.5px solid rgba(255,255,255,0.14); box-shadow: inset 0 1px 0 rgba(255,255,255,0.12), 0 6px 20px -8px rgba(0,0,0,0.6); }
    .back:active { transform: scale(0.9); }
    main.sub :global(.page) { padding-top: calc(var(--safe-top) + 62px); }
  }
  .fade { position: fixed; z-index: 25; left: 0; right: 0; bottom: 0; height: 120px; pointer-events: none; background: linear-gradient(transparent, color-mix(in srgb, var(--bg) 92%, transparent) 70%); }
  .view { animation: fade-up 0.45s var(--ease) both; }
</style>
