<script lang="ts">
  import { tr } from "../i18n";
  import Icon from "./Icon.svelte";
  import { menu } from "../ui.svelte";
  import { player } from "../player.svelte";
  import { downloadable, onYouTube } from "../format";

  let width = $state(290);
  let height = $state(0);
  // Mesuré : le menu reste entier dans la fenêtre, même sous-menu ouvert.
  const x = $derived(Math.max(8, Math.min(menu.x, window.innerWidth - width - 12)));
  const y = $derived(Math.max(8, Math.min(menu.y, window.innerHeight - height - 12)));
  const fav = $derived(menu.track ? player.isFav(menu.track.id) : false);
  function run(f: () => void) { f(); menu.close(); }
  /** Les flèches passent d'une ligne à l'autre. */
  function key(e: KeyboardEvent) {
    const by = { ArrowDown: 1, ArrowUp: -1 }[e.key];
    if (!by) return;
    e.preventDefault();
    const all = [...(e.currentTarget as HTMLElement).querySelectorAll("button")];
    all[(all.indexOf(document.activeElement as HTMLButtonElement) + by + all.length) % all.length]?.focus();
  }
  const focus = (el: HTMLElement) => el.focus({ preventScroll: true });
</script>

<svelte:window onclick={() => menu.close()} onkeydown={(e) => e.key === "Escape" && menu.close()} oncontextmenu={() => menu.open && menu.close()} />

{#if menu.open && menu.track}
  {@const t = menu.track}
  <div class="m3-menu ctx" bind:clientWidth={width} bind:clientHeight={height} style="left:{x}px;top:{y}px" onclick={(e) => e.stopPropagation()} role="menu" tabindex="-1" onkeydown={key} use:focus>
    <div class="group">
      <button role="menuitem" onclick={() => run(() => player.playAll([t]))}><Icon name="play_arrow" size={22} />{tr("Lire maintenant")}</button>
      <button role="menuitem" onclick={() => run(() => player.addNext(t))}><Icon name="queue_play_next" size={22} />{tr("Écouter juste après")}</button>
      <button role="menuitem" onclick={() => run(() => player.addToQueue(t))}><Icon name="queue_music" size={22} />{tr("Ajouter à la file")}</button>
    </div>
    <div class="group">
      <button role="menuitem" onclick={() => run(() => player.toggleFav(t))}><Icon name={fav ? "favorite_fill" : "favorite"} size={22} />{fav ? tr("Retirer des favoris") : tr("Ajouter aux favoris")}</button>
      <button role="menuitem" aria-expanded={menu.sub} onclick={() => (menu.sub = !menu.sub)}><Icon name="playlist_add" size={22} />{tr("Ajouter à une playlist")}<span class="chev" class:open={menu.sub}><Icon name="chevron_right" size={20} /></span></button>
      {#if menu.sub}
        <div class="sub">
          <button role="menuitem" onclick={() => menu.newPlaylist()}><Icon name="add" size={20} />{tr("Nouvelle playlist")}</button>
          {#each menu.playlists as p (p.pid)}<button role="menuitem" onclick={() => menu.addToPlaylist(p.pid)}><span class="ellipsis">{p.name}</span><small>{p.count}</small></button>{/each}
        </div>
      {/if}
      {#if downloadable(t.id)}<button role="menuitem" onclick={() => run(() => player.download([t]))}><Icon name="download" size={22} />{tr("Télécharger")}</button>{/if}
      {#if onYouTube(t.id)}<button role="menuitem" onclick={() => menu.copyLink()}><Icon name="link" size={22} />{tr("Copier le lien")}</button>{/if}
    </div>
    <div class="group">
      <button role="menuitem" onclick={() => run(() => player.toggleRecommendation(t.id))}><Icon name={player.hidden.has(t.id) ? "visibility" : "visibility_off"} size={22} />{player.hidden.has(t.id) ? tr("Recommander à nouveau") : tr("Ne plus me recommander")}</button>
      {#each menu.extra as x}<button role="menuitem" class:danger={x.danger} onclick={() => run(x.run)}><Icon name={x.danger ? "delete" : "check"} size={22} />{x.label}</button>{/each}
    </div>
  </div>
{/if}

<style>
  .ctx { position: fixed; z-index: 100; width: 290px; max-height: calc(100vh - 16px); outline: 0; }
  .group { display: grid; gap: 2px; } .group + .group { margin-top: 6px; padding-top: 6px; border-top: 2px solid color-mix(in srgb, var(--md-on-surface-variant) 22%, transparent); }
  .chev { margin-left: auto; transition: transform 0.3s var(--spring); } .chev.open { transform: rotate(90deg); }
  .sub { display: grid; gap: 2px; max-height: 200px; overflow: hidden auto; border-radius: 18px; background: var(--md-surface-container-high); }
  .danger { color: var(--md-error); }
</style>
