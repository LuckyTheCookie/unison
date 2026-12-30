<script lang="ts">
  import { native, tr } from "../../i18n";
  import { page } from "$app/state";
  import * as api from "$lib/api";
  import { songs } from "$lib/nav";
  import { player } from "$lib/player.svelte";
  import type { ArtistPage, PlayContext } from "$lib/types";
  import Empty from "../Empty.svelte";
  import Icon from "../Icon.svelte";
  import Loading from "../Loading.svelte";
  import Poster from "../Poster.svelte";
  import Shelves from "../Shelves.svelte";
  import TrackList from "../TrackList.svelte";
  import { only } from "../items";

  const id = $derived(decodeURIComponent(page.params.id ?? ""));
  let data = $state.raw<ArtistPage | null>(null);
  let following = $state(false);
  let error = $state("");
  let more = $state(false);
  let tuning = $state(false);

  function load() {
    const cur = id;
    data = null; error = ""; more = false;
    api.artist(cur).then((d) => { if (cur === id) data = d; }).catch((e) => { if (cur === id) error = native(String(e)); });
    api.subscriptions().then((s) => (following = s.some((x) => x.browseId === cur))).catch(() => {});
  }
  $effect(load);

  const top = $derived(data ? songs(data.sections.find((s) => s.items.some((i) => i.type === "song"))?.items ?? []) : []);
  const ctx = $derived<PlayContext | null>(data && { key: `a:${id}`, kind: "artist", title: data.name, subtitle: "Artiste", thumbnail: data.thumbnail });
  const rest = $derived(data ? data.sections.filter((s) => !only(s.items, "song")) : []);

  async function follow() {
    if (!data) return;
    try {
      if (following) await api.unsubscribe(id); else await api.subscribe(id, data.name, data.thumbnail);
      following = !following;
      player.toast(following ? tr("Tu suis {name}", { name: data.name }) : tr("Tu ne suis plus {name}", { name: data.name }));
    } catch (e) { player.toast(String(e)); }
  }
  async function radio() {
    tuning = true;
    try {
      const t = await api.radio(top[0].id);
      if (t.length) player.playAll(t); else player.toast(tr("Aucune radio pour cet artiste"));
    } catch (e) { player.toast(String(e)); }
    tuning = false;
  }
</script>

{#if error}<Empty icon="wifi" shape="softBurst" title={tr("Impossible de charger l'artiste")} text={error}><button class="m3-btn main" onclick={load}>{tr("Réessayer")}</button></Empty>
{:else if !data}<Loading />
{:else}
  <Poster title={data.name} cover={data.thumbnail} note={data.listeners || tr("Artiste")} empty="person_fill" back>
    <button class="m3-btn main huge" onclick={() => player.playAll(top, false, ctx)} disabled={!top.length}><Icon name="play_arrow" size={28} />{tr("Lire")}</button>
    <button class="m3-btn huge icon" onclick={() => player.playAll(top, true, ctx)} disabled={!top.length} aria-label={tr("Lire en aléatoire")} title={tr("Aléatoire")}><Icon name="shuffle" size={26} /></button>
    <button class="m3-btn huge" class:low={following} onclick={follow} aria-pressed={following}><Icon name={following ? "person_check" : "person_add"} />{following ? tr("Suivi") : tr("Suivre")}</button>
    <button class="m3-btn low huge" onclick={radio} disabled={!top.length || tuning}><Icon name="radio" />{tr("Radio")}</button>
  </Poster>
  {#if top.length}
    <h2>{tr("Titres populaires")}</h2>
    <TrackList tracks={top.slice(0, more ? 30 : 5)} showAlbum onplay={(i) => player.play(top, i, ctx)} />
    {#if top.length > 5}<button class="m3-btn low more" onclick={() => (more = !more)} aria-expanded={more}>{more ? tr("Voir moins") : tr("Voir plus")}</button>{/if}
  {/if}
  <Shelves sections={rest} />
  {#if data.description}<section><h2>{tr("À propos")}</h2><p>{data.description}</p></section>{/if}
{/if}

<style>
  h2 { margin-bottom: 14px; } .more { margin-top: 12px; }
  section { margin-top: 40px; padding: 28px 30px; border-radius: 36px; background: var(--md-surface-container-high); } p { max-width: 90ch; line-height: 1.65; white-space: pre-line; user-select: text; color: var(--md-on-surface-variant); }
</style>
