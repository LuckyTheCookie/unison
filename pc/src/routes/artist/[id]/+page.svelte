<script lang="ts">
  import { clipCovers } from "$lib/clipCovers.svelte";
  import { native, tr } from "$lib/i18n";
  import { page } from "$app/state";
  import { Play, Shuffle, UserPlus, UserCheck } from "@lucide/svelte";
  import * as api from "$lib/api";
  import { player } from "$lib/player.svelte";
  import TrackRow from "$lib/components/TrackRow.svelte";
  import Shelf from "$lib/components/Shelf.svelte";
  import Card from "$lib/components/Card.svelte";
  import { itemHref, songs, toTrack } from "$lib/nav";
  import type { ArtistPage, PlayContext } from "$lib/types";

  const id = $derived(decodeURIComponent(page.params.id ?? ""));
  let data = $state<ArtistPage | null>(null);
  let following = $state(false);
  let error = $state("");
  let more = $state(false);

  $effect(() => {
    const cur = id;
    data = null; error = ""; more = false;
    api.artist(cur).then((d) => (data = d)).catch((e) => (error = native(String(e))));
    api.subscriptions().then((s) => (following = s.some((x) => x.browseId === cur)));
  });

  const top = $derived(data ? songs(data.sections.find((s) => s.items.some((i) => i.type === "song"))?.items ?? []) : []);
  const ctx = $derived<PlayContext | null>(data ? { key: `a:${id}`, kind: "artist", title: data.name, subtitle: "Artiste", thumbnail: data.thumbnail } : null);
  const rest = $derived(data ? data.sections.filter((s) => !s.items.every((i) => i.type === "song")) : []);

  async function follow() {
    if (!data) return;
    if (following) await api.unsubscribe(id); else await api.subscribe(id, data.name, data.thumbnail);
    following = !following;
    player.toast(following ? tr("Tu suis {name}", { name: data.name }) : tr("Tu ne suis plus {name}", { name: data.name }));
  }
</script>

<div class="hero" style={data?.thumbnail ? `--img:url(${data.thumbnail})` : ""}>
  <div class="shade"></div>
  <div class="in page">
    {#if error}
      <div class="glass err">{tr("Impossible de charger l'artiste.")}<br /><span class="muted">{error}</span></div>
    {:else if data}
      <div class="kicker">{tr("Artiste")}{#if data.listeners} · {data.listeners}{/if}</div>
      <h1>{data.name}</h1>
      <div class="actions">
        <button class="btn primary" onclick={() => player.playAll(top, false, ctx)} disabled={!top.length}><Play size={18} fill="currentColor" />{tr("Lire")}</button>
        <button class="btn" onclick={() => player.playAll(top, true, ctx)} disabled={!top.length}><Shuffle size={17} />{tr("Aléatoire")}</button>
        <button class="btn" onclick={follow}>{#if following}<UserCheck size={17} />{tr("Suivi")}{:else}<UserPlus size={17} />{tr("Suivre")}{/if}</button>
      </div>
    {/if}
  </div>
</div>

<div class="page body">
  {#if data}
    {#if top.length}
      <section class="section" style="margin-top:0">
        <div class="section-head"><h2>{tr("Titres populaires")}</h2></div>
        {#each top.slice(0, more ? 30 : 5) as t, i (t.id)}<TrackRow track={t} index={i} onplay={() => player.play(top, i, ctx)} />{/each}
        {#if top.length > 5}<button class="btn ghost" onclick={() => (more = !more)}>{more ? tr("Voir moins") : tr("Voir plus")}</button>{/if}
      </section>
    {/if}
    {#each rest as s (s.title)}
      <Shelf title={s.title}>
        {#each s.items as it, i (i)}
          {#if it.type === "song"}{@const list = songs(s.items)}<Card title={it.title} subtitle={it.artist} image={clipCovers.of(toTrack(it))} onclick={() => player.play(list, list.findIndex((x) => x.id === it.id))} />
          {:else}<Card title={it.title} subtitle={it.subtitle} image={it.thumbnail} href={itemHref(it)} round={it.type === "artist"} />{/if}
        {/each}
      </Shelf>
    {/each}
    {#if data.description}<section class="section about glass"><h2>{tr("À propos")}</h2><p class="muted">{data.description}</p></section>{/if}
  {/if}
</div>

<style>
  .hero { position: relative; min-height: 360px; display: flex; align-items: end; background: var(--img) center 20% / cover no-repeat, #111; }
  .shade { position: absolute; inset: 0; background: linear-gradient(180deg, rgba(8,8,13,0.25), rgba(8,8,13,0.55) 55%, var(--bg)); }
  .in { position: relative; width: 100%; padding-bottom: 28px !important; padding-top: 80px; }
  .kicker { font-size: 12px; font-weight: 800; letter-spacing: 0.14em; text-transform: uppercase; color: rgba(255,255,255,0.8); }
  h1 { font-size: clamp(44px, 6vw, 84px); letter-spacing: -0.04em; margin: 6px 0 18px; text-shadow: 0 6px 40px rgba(0,0,0,0.5); }
  .actions { display: flex; gap: 10px; } .btn:disabled { opacity: 0.4; pointer-events: none; }
  .body { padding-top: 10px; }
  .about { padding: 26px; border-radius: 22px; } .about p { margin-top: 10px; line-height: 1.7; user-select: text; white-space: pre-line; }
  .err { padding: 24px; border-radius: 18px; }
</style>
