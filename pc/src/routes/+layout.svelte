<script lang="ts">
  import "../app.css";
  import { onMount } from "svelte";
  import SharedBlind from "$lib/components/SharedBlind.svelte";
  import Sidebar from "$lib/components/Sidebar.svelte";
  import PlayerBar from "$lib/components/PlayerBar.svelte";
  import NowPlaying from "$lib/components/NowPlaying.svelte";
  import ContextMenu from "$lib/components/ContextMenu.svelte";
  import SelectionBar from "$lib/components/SelectionBar.svelte";
  import Toasts from "$lib/components/Toasts.svelte";
  import ResumeBanner from "$lib/components/ResumeBanner.svelte";
  import UpdateBanner from "$lib/components/UpdateBanner.svelte";
  import { choice } from "$lib/i18n/choice.svelte";
  import { player } from "$lib/player.svelte";
  import { page } from "$app/state";
  import { look } from "$lib/m3/look.svelte";
  import { PAGES } from "$lib/m3/pages";
  import Shell from "$lib/m3/Shell.svelte";
  import Menu from "$lib/m3/Menu.svelte";
  import Announcement from "$lib/m3/Announcement.svelte";
  import Arena from "$lib/m3/Arena.svelte";
  import MaterialSelection from "$lib/m3/SelectionBar.svelte";

  let { children } = $props();
  const Material = $derived(PAGES[page.route.id ?? ""]);
  onMount(() => { player.init(); });

  function key(e: KeyboardEvent) {
    if (player.snap.blind) return;
    const el = e.target as HTMLElement;
    if (el.tagName === "INPUT" || el.tagName === "TEXTAREA") return;
    // Au clavier, Espace active le bouton où se trouve le focus. Après un clic, il reste « lecture / pause ».
    if (e.code === "Space" && el.matches("button:focus-visible, select, summary:focus-visible, [role=button]:focus-visible")) return;
    if (e.code === "Space") { e.preventDefault(); player.toggle(); }
    else if (e.key === "ArrowRight" && e.ctrlKey) player.cmd({ t: "skip" });
    else if (e.key === "ArrowLeft" && e.ctrlKey) player.cmd({ t: "previous" });
  }
</script>

<svelte:window onkeydown={key} />

<!-- Les textes sont lus une fois : tout est redessiné quand la langue change. -->
{#key choice.shown}
  {#if look.material}
    <Shell>
      {#key page.url.pathname}
        {#if Material}<div class="view m3-view"><div class="m3-in"><Material /></div></div>{:else}<div class="view">{@render children()}</div>{/if}
      {/key}
    </Shell>
    <Menu />
    <MaterialSelection />
  {:else}
    <div class="ambient"></div>
    <Sidebar />
    <main>
      {#key page.url.pathname}
        <div class="view">{@render children()}</div>
      {/key}
    </main>
    <div class="fade"></div>
    <PlayerBar />
    <NowPlaying />
    <ContextMenu />
    <SelectionBar />
  {/if}
  <ResumeBanner />
  <Toasts />
  <UpdateBanner />
  {#if !look.chosen}<Announcement />{/if}
  {#if player.snap.blind}
    {#if look.material}<Arena game={player.snap.blind} />{:else}<SharedBlind game={player.snap.blind} />{/if}
  {/if}
{/key}

<style>
  .ambient { position: fixed; inset: 0; z-index: 0; pointer-events: none;
    background: radial-gradient(60vw 50vh at 85% -10%, color-mix(in srgb, var(--c1) 26%, transparent), transparent 70%),
                radial-gradient(50vw 45vh at 10% 110%, color-mix(in srgb, var(--c2) 18%, transparent), transparent 70%); }
  main { position: relative; z-index: 1; margin-left: calc(var(--sidebar) + 4px); height: 100vh; overflow-y: auto; scroll-behavior: smooth; }
  .fade { position: fixed; z-index: 25; left: calc(var(--sidebar) + 4px); right: 0; bottom: 0; height: 120px; pointer-events: none; background: linear-gradient(transparent, color-mix(in srgb, var(--bg) 92%, transparent) 70%); }
  .m3-view { container-type: inline-size; } .m3-in { max-width: 1416px; margin: 0 auto; padding: 26px 28px 44px; }
  .view { animation: fade-up 0.45s var(--ease) both; }
</style>
