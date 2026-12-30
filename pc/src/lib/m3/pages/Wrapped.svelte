<script lang="ts">
  import { tr } from "../../i18n";
  import { onMount } from "svelte";
  import { goto } from "$app/navigation";
  import { plural } from "$lib/format";
  import { player } from "$lib/player.svelte";
  import { available, events, type Available } from "$lib/wrapped/data";
  import { extract } from "$lib/wrapped/share";
  import { MIN_PLAYS, periodKey, periodLabel } from "$lib/wrapped/stats";
  import Empty from "../Empty.svelte";
  import Head from "../Head.svelte";
  import Icon from "../Icon.svelte";
  import Loading from "../Loading.svelte";
  import Shape from "../Shape.svelte";
  import { shapeFor } from "../shapes";

  let list = $state.raw<Available[] | null>(null);
  let pasted = $state("");
  onMount(async () => {
    try { list = available(await events()); } catch (e) { player.toast(String(e)); list = []; }
  });

  function quiz(e: SubmitEvent) {
    e.preventDefault();
    const data = extract(pasted);
    if (data) goto(`/wrapped/quiz?d=${data}`);
    else player.toast(tr("Ce n'est pas un lien de quiz Unison"));
  }
  // Wrapped garde ses propres couleurs, les mêmes que ses histoires.
  const COLORS = [["#5b2df5", "#fff", "#ffd84a"], ["#ff5c8a", "#2b0016", "#5b2df5"], ["#ffd84a", "#2a1d00", "#ff5c8a"], ["#12b886", "#00210f", "#ffd84a"]];
</script>

<Head title="Wrapped" shape="verySunny" />
<form onsubmit={quiz}><label class="m3-field"><Icon name="link" size={22} /><input bind:value={pasted} placeholder={tr("Un ami t'a envoyé son quiz ? Colle le lien ici")} aria-label={tr("Lien du quiz")} /></label><button class="m3-btn" disabled={!pasted.trim()}>{tr("Jouer")}</button></form>

{#if !list}<Loading />
{:else if list.length}
  <div class="grid">
    {#each list as a, i (periodKey(a.period))}
      {@const [fill, ink, mark] = COLORS[i % COLORS.length]}
      <a class="morph" class:big={i === 0} href="/wrapped/story?p={periodKey(a.period)}" style="background:{fill};color:{ink}">
        <span class="shape"><Shape shape={shapeFor(periodKey(a.period))} hover="verySunny" color={mark} spin={40} /></span>
        <b>{periodLabel(a.period)}</b><span>{plural(a.plays, "écoute", "écoutes")}{a.over ? "" : ` · ${tr("aperçu")}`}</span>
      </a>
    {/each}
  </div>
{:else}<Empty icon="auto_awesome" shape="verySunny" title={tr("Ton Wrapped se prépare")} text={tr("Il faut au moins {n} écoutes sur un mois. Les écoutes d'avant cette version ne comptent pas.", { n: MIN_PLAYS })} />{/if}

<style>
  form { display: flex; gap: 6px; max-width: 640px; margin-bottom: 28px; } form .m3-field { flex: 1; min-width: 0; }
  .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(230px, 1fr)); gap: 14px; }
  a { position: relative; z-index: 0; overflow: hidden; display: flex; flex-direction: column; justify-content: end; aspect-ratio: 5 / 4; padding: 22px 24px; border-radius: 40px; font-weight: 600; transition: border-radius 0.45s var(--spring); } a:hover { border-radius: 20px; } a:focus-visible { outline-offset: -5px; }
  .shape { position: absolute; z-index: -1; right: -16%; top: -24%; width: 62%; aspect-ratio: 1; }
  b { font: 800 30px/1 var(--brand); font-variation-settings: "opsz" 48; letter-spacing: -0.03em; margin-bottom: 6px; } b::first-letter { text-transform: uppercase; }
  .big { grid-column: span 2; aspect-ratio: auto; } .big b { font-size: clamp(44px, 7cqw, 68px); } .big .shape { width: 46%; right: -4%; top: -30%; }
  @container (max-width: 520px) { .big { grid-column: auto; aspect-ratio: 5 / 4; } }
</style>
