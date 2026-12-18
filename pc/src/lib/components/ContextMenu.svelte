<script lang="ts">
  import { EyeOff, Eye, ListStart, ListPlus, Heart, ListMusic, Link, Plus, ChevronRight, Play, Download } from "@lucide/svelte";
  import * as api from "../api";
  import Cover from "./Cover.svelte";
  import { phone } from "../platform";
  import { menu } from "../ui.svelte";
  import { player } from "../player.svelte";

  let el: HTMLDivElement | undefined = $state();
  const pos = $derived.by(() => {
    const w = 250, h = 60 + 44 * (8 + menu.extra.length);
    return { x: Math.min(menu.x, window.innerWidth - w - 12), y: Math.max(8, Math.min(menu.y, window.innerHeight - h - 12)) };
  });
  const fav = $derived(menu.track ? player.isFav(menu.track.id) : false);
  function run(f: () => void) { f(); menu.close(); }
</script>

<svelte:window onclick={() => menu.close()} onkeydown={(e) => e.key === "Escape" && menu.close()} oncontextmenu={() => menu.open && menu.close()} />

{#if menu.open && menu.track}
  {@const t = menu.track}
  <!-- Téléphone : le menu monte du bas de l'écran, en feuille, avec le titre en tête (comme sur Android et iOS). -->
  {#if phone.current}<div class="scrim" aria-hidden="true"></div>{/if}
  <div class="menu glass" class:sheet={phone.current} bind:this={el} style={phone.current ? "" : `left:${pos.x}px;top:${pos.y}px`} onclick={(e) => e.stopPropagation()} role="menu" tabindex="-1" onkeydown={() => {}}>
    {#if phone.current}
      <div class="head"><Cover src={t.cover} size={52} radius={10} /><div class="ht"><b class="ellipsis">{t.title}</b><span class="ellipsis muted">{t.artist}</span></div></div>
    {/if}
    <button onclick={() => run(() => player.play([t]))}><Play size={17} />Lire maintenant</button>
    <button onclick={() => run(() => player.addNext(t))}><ListStart size={17} />Lire ensuite</button>
    <button onclick={() => run(() => player.addToQueue(t))}><ListPlus size={17} />Ajouter à la file</button>
    <button onclick={() => run(() => player.toggleFav(t))}><Heart size={17} fill={fav ? "currentColor" : "none"} />{fav ? "Retirer des favoris" : "Ajouter aux favoris"}</button>
    <button onclick={() => run(() => player.toggleRecommendation(t.id))}>
      {#if player.hidden.has(t.id)}<Eye size={17} />Recommander à nouveau ce titre
      {:else}<EyeOff size={17} />Ne plus me recommander ce titre{/if}
    </button>
    <div class="sep"></div>
    <button class="has-sub" onclick={() => (menu.sub = !menu.sub)}><ListMusic size={17} />Ajouter à une playlist<ChevronRight size={16} class="chev" /></button>
    {#if menu.sub}
      <div class="sub">
        <button onclick={() => menu.newPlaylist()}><Plus size={16} />Nouvelle playlist</button>
        {#each menu.playlists as p (p.pid)}
          <button onclick={() => menu.addToPlaylist(p.pid)}>{p.name}<span class="muted">{p.count}</span></button>
        {/each}
      </div>
    {/if}
    <button onclick={() => run(() => { api.downloadTracks([t]); player.toast("Téléchargement lancé"); })}><Download size={17} />Télécharger</button>
    <button onclick={() => menu.copyLink()}><Link size={17} />Copier le lien</button>
    {#if menu.extra.length}<div class="sep"></div>{/if}
    {#each menu.extra as x}
      <button class:danger={x.danger} onclick={() => run(x.run)}>{x.label}</button>
    {/each}
  </div>
{/if}

<style>
  .menu { position: fixed; z-index: 100; width: 250px; max-height: calc(100vh - 16px); overflow-y: auto; padding: 6px; border-radius: 16px; box-shadow: 0 24px 60px -10px rgba(0,0,0,0.8); background: rgba(24,24,34,0.92); animation: pop 0.16s var(--ease); transform-origin: top left; }
  @keyframes pop { from { opacity: 0; transform: scale(0.95) translateY(-4px); } }
  button { display: flex; align-items: center; gap: 11px; width: 100%; padding: 10px 12px; border-radius: 10px; font-weight: 600; text-align: left; transition: background 0.12s; }
  button:hover { background: var(--surface-3); }
  button :global(svg) { color: var(--muted); flex-shrink: 0; }
  .has-sub :global(.chev) { margin-left: auto; }
  .sub { margin: 2px 0 4px 14px; padding-left: 8px; border-left: 1px solid var(--line); max-height: 200px; overflow: auto; }
  .sub button span { margin-left: auto; font-size: 12px; }
  .sep { height: 1px; background: var(--line); margin: 5px 6px; }
  .danger { color: #ff7a8a; }
  .scrim { position: fixed; inset: 0; z-index: 99; background: rgba(0,0,0,0.45); animation: fade 0.2s ease; }
  @keyframes fade { from { opacity: 0; } }
  .sheet { left: 8px; right: 8px; bottom: calc(var(--safe-bottom) + 8px); top: auto; width: auto; max-height: 78dvh; padding: 8px 8px 10px; border-radius: 28px;
    background: rgba(28,28,30,0.94); backdrop-filter: blur(40px) saturate(1.8); -webkit-backdrop-filter: blur(40px) saturate(1.8); animation: rise 0.32s var(--ease); transform-origin: bottom; }
  @keyframes rise { from { transform: translateY(40%); opacity: 0; } }
  .sheet button { padding: 13px 14px; font-size: 16px; font-weight: 500; border-radius: 14px; }
  .sheet button:hover { background: none; } .sheet button:active { background: var(--surface-3); }
  .head { display: flex; align-items: center; gap: 12px; padding: 8px 10px 12px; margin-bottom: 4px; border-bottom: 1px solid var(--line); }
  .ht { display: flex; flex-direction: column; min-width: 0; } .ht b { font-size: 16px; font-weight: 600; } .ht span { font-size: 14px; }
  .sheet .sub { max-height: 40dvh; }
</style>
