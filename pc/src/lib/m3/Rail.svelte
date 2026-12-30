<script lang="ts">
  import { tr } from "../i18n";
  import { page } from "$app/state";
  import Icon from "./Icon.svelte";
  import type { IconName } from "./icons";
  import { shell } from "./layout.svelte";

  type Item = { href: string; label: string; short?: string; icon: IconName; on?: IconName; also?: string[] };
  const top: Item[] = [
    { href: "/", label: tr("Accueil"), icon: "home", on: "home_fill" },
    { href: "/search", label: tr("Rechercher"), icon: "search" },
    { href: "/library", label: tr("Bibliothèque"), short: tr("Biblio"), icon: "library_music", on: "library_music_fill", also: ["/playlist/", "/collection/", "/artist/"] },
  ];
  const lib = [["favorites", tr("Favoris")], ["playlists", tr("Playlists")], ["albums", tr("Albums")], ["artists", tr("Artistes")], ["downloads", tr("Téléchargements")], ["files", tr("Mes fichiers")]];
  const rest: Item[] = [
    { href: "/together", label: tr("Ensemble"), icon: "group", on: "group_fill" },
    { href: "/blind", label: tr("Blind test"), icon: "trophy" },
    { href: "/wrapped", label: "Wrapped", icon: "auto_awesome" },
  ];
  const path = $derived(page.url.pathname);
  const is = (i: Item) => (i.href === "/" ? path === "/" : path.startsWith(i.href) || !!i.also?.some((a) => path.startsWith(a)));
</script>

{#snippet item(i: Item)}
  {@const on = is(i)}
  <a href={i.href} aria-current={on ? "page" : undefined}><i><Icon name={on && i.on ? i.on : i.icon} /></i><span>{shell.wide ? i.label : (i.short ?? i.label)}</span></a>
{/snippet}

<nav class="rail" class:wide={shell.wide} aria-label={tr("Navigation")}>
  <a class="brand" href="/" aria-label={tr("Unison, accueil")}><img src="/logo.svg" alt="" />{#if shell.wide}<b>Unison</b>{/if}</a>
  <button class="fold" onclick={() => shell.toggleRail()} aria-expanded={shell.wide} aria-label={shell.wide ? tr("Replier le menu") : tr("Déplier le menu")}><Icon name={shell.wide ? "menu_open" : "menu"} /></button>
  {#each top as i (i.href)}{@render item(i)}{/each}
  {#if shell.wide}{#each lib as [tab, label]}<a class="sub" href="/library/{tab}" aria-current={path === `/library/${tab}` ? "page" : undefined}>{label}</a>{/each}{/if}
  {#each rest as i (i.href)}{@render item(i)}{/each}
  <span class="gap"></span>
  {@render item({ href: "/settings", label: tr("Paramètres"), icon: "settings" })}
</nav>

<style>
  .rail { width: 92px; display: flex; flex-direction: column; gap: 4px; overflow: hidden auto; scrollbar-width: none; padding-bottom: 4px; }
  .rail::-webkit-scrollbar { display: none; }
  a { display: flex; flex-direction: column; align-items: center; gap: 2px; padding: 3px 0; flex: none; font-size: 13px; font-weight: 600; color: var(--md-on-surface-variant); border-radius: 24px; transition: background-color 0.2s, color 0.2s; }
  a:focus-visible { outline-offset: -3px; }
  i { display: grid; place-items: center; width: 60px; height: 34px; border-radius: 17px; transition: background-color 0.25s, width 0.45s var(--spring); }
  a:hover i { background: var(--md-surface-container-highest); }
  a[aria-current] { color: var(--md-on-surface); } a[aria-current] i { width: 68px; background: var(--md-secondary-container); color: var(--md-on-secondary-container); }
  .brand { padding: 4px 0 8px; } .brand img { width: 48px; height: 48px; transition: transform 0.35s var(--spring); } .brand:hover img { transform: scale(1.06); }
  .brand b { color: var(--md-on-surface); font: 800 24px/1 var(--brand); letter-spacing: -0.03em; }
  .fold { display: grid; place-items: center; flex: none; align-self: center; width: 56px; height: 52px; margin-bottom: 8px; border-radius: 20px; background: var(--md-surface-container-high); transition: border-radius 0.35s var(--spring); }
  .fold:hover { background: var(--md-surface-container-highest); } .fold:active { border-radius: 28px; }
  .gap { flex: 1; }
  .wide { width: 224px; } .wide .fold { align-self: start; }
  .wide a { flex-direction: row; gap: 14px; height: 46px; padding: 0 16px; font-size: 15px; } .wide a:hover { background: var(--md-surface-container-high); }
  .wide a i, .wide a[aria-current] i { width: 24px; background: none; color: inherit; }
  .wide a[aria-current] { background: var(--md-secondary-container); color: var(--md-on-secondary-container); }
  .wide a.brand { height: 60px; padding: 0 4px 8px; } .wide a.brand:hover { background: none; }
  .wide a.sub { height: 38px; padding-left: 54px; font-weight: 500; } .wide a.sub[aria-current] { background: none; color: var(--md-primary); font-weight: 700; }
  @media (max-height: 700px) { .rail:not(.wide) .brand { display: none; } .rail:not(.wide) a { font-size: 12px; } .fold { height: 44px; margin-bottom: 2px; } .rail { gap: 1px; } i { height: 30px; } }
</style>
