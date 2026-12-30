<script lang="ts">
  import { LANGUAGES, tr, type Language } from "../../i18n";
  import { choice } from "../../i18n/choice.svelte";
  import { onMount } from "svelte";
  import { getVersion } from "@tauri-apps/api/app";
  import * as api from "$lib/api";
  import { colorInt, intColor } from "$lib/format";
  import { player } from "$lib/player.svelte";
  import { update } from "$lib/update.svelte";
  import type { Settings } from "$lib/types";
  import Account from "../Account.svelte";
  import Head from "../Head.svelte";
  import Icon from "../Icon.svelte";
  import Line from "../Line.svelte";
  import Shape from "../Shape.svelte";
  import Switch from "../Switch.svelte";
  import { look } from "../look.svelte";

  const COLORS = ["#8b5cf6", "#ec4899", "#f97316", "#eab308", "#22c55e", "#06b6d4", "#3b82f6", "#ef4444"];
  const BASS = [tr("Désactivé"), tr("Léger"), tr("Modéré"), tr("Fort"), tr("Très fort"), tr("Maximum")];
  const BROWSERS = ["", "firefox", "chrome", "chromium", "brave", "vivaldi", "edge"];
  let s = $state.raw<Settings | null>(null);
  let name = $state("");
  let version = $state("");
  let target = $state("");
  let importing = $state(false);
  let report = $state.raw<api.ImportReport | null>(null);
  let file = $state<HTMLInputElement>();
  let sources = $state.raw<api.SourceCfg[]>([]);
  let url = $state("");
  let adding = $state(false);

  onMount(() => {
    getVersion().then((v) => (version = v)).catch(() => {});
    api.sources().then((v) => (sources = v)).catch(() => {});
    api.getSettings().then((v) => { s = v; name = v.name; }).catch((e) => player.toast(String(e)));
  });

  async function change(run: Promise<Settings>) {
    try { s = await run; } catch (e) { player.toast(String(e)); }
  }
  const profile = (color?: string) => s && change(api.setName(name.trim() || s.name, color ? colorInt(color) : s.color));

  async function pick(e: Event) {
    const input = e.currentTarget as HTMLInputElement;
    const f = input.files?.[0];
    if (!f) return;
    importing = true; report = null;
    try { report = await api.importCsv(await f.text(), target.trim() || null); } catch (err) { player.toast(String(err)); }
    importing = false;
    input.value = "";
  }

  async function addSource(e: SubmitEvent) {
    e.preventDefault();
    if (!url.trim()) return;
    adding = true;
    try { await api.addSource(url); url = ""; sources = await api.sources(); player.toast(tr("Source ajoutée")); } catch (err) { player.toast(String(err)); }
    adding = false;
  }
  async function dropSource(id: string) {
    try { await api.removeSource(id); sources = await api.sources(); } catch (e) { player.toast(String(e)); }
  }
</script>

{#snippet names(title: "{n} introuvables" | "{n} non cherchés, la connexion a coupé : réessaie pour ceux-là", list: string[], open = false)}
  {#if list.length}<details {open}><summary>{tr(title, { n: list.length })}</summary><ul>{#each list.slice(0, 50) as m}<li>{m}</li>{/each}</ul></details>{/if}
{/snippet}

<Head title={tr("Paramètres")} shape="cookie9" />
{#if s}
  {@const c = s}
  <div class="sets">
    <div>
      <h2>{tr("Profil")}</h2>
      <div class="m3-list">
        <div class="me">
          <Shape shape="cookie6" size="68px" color={intColor(c.color)}><b>{(name || c.name).slice(0, 1).toUpperCase()}</b></Shape>
          <div><label class="m3-field"><input bind:value={name} onblur={() => profile()} onkeydown={(e) => e.key === "Enter" && e.currentTarget.blur()} placeholder={tr("Ton nom")} aria-label={tr("Ton nom")} maxlength="20" /></label><small>{tr("Montré aux autres quand vous écoutez ensemble")}</small></div>
        </div>
        <div class="dots">{#each COLORS as color, i}{@const on = intColor(c.color).toLowerCase() === color}<button class="morph" aria-label={tr("Couleur {n}", { n: i + 1 })} aria-pressed={on} onclick={() => profile(color)}><Shape shape={on ? "cookie9" : "circle"} hover="cookie9" size="42px" {color}>{#if on}<Icon name="check" size={22} />{/if}</Shape></button>{/each}</div>
      </div>

      <Account />

      <h2>{tr("Apparence")}</h2>
      <div class="m3-list"><Line icon="palette" shape="sunny" tone={1} title={tr("Interface Material 3 Expressive")} note={tr("Désactive-la pour retrouver l'ancien design.")}><Switch on={look.material} label={tr("Interface Material 3 Expressive")} onchange={(on) => look.set(on)} /></Line>
        <Line icon="language" shape="cookie7" tone={2} title={tr("Langue")} note={tr("Sans choix, Unison suit la langue de l'ordinateur : français, ou anglais pour toutes les autres.")}>
          {#snippet below()}<div class="m3-chips"><button class="m3-chip" aria-pressed={!choice.chosen} onclick={() => choice.set(null)}>{tr("Langue de l'ordinateur")}</button>{#each Object.entries(LANGUAGES) as [l, label] (l)}<button class="m3-chip" lang={l} aria-pressed={choice.chosen === l} onclick={() => choice.set(l as Language)}>{label}</button>{/each}</div>{/snippet}
        </Line></div>

      <h2>{tr("Lecture#réglages")}</h2>
      <div class="m3-list"><Line icon="graphic_eq" shape="clover4" title={tr("Basses renforcées")} note={tr("Avec un limiteur pour éviter la saturation.")}>
        {#snippet below()}<div class="m3-chips">{#each BASS as l, i}<button class="m3-chip" aria-pressed={player.bass === i} onclick={() => player.setBass(i)}>{l}</button>{/each}</div>{/snippet}
      </Line></div>
    </div>

    <div>
      <h2>{tr("Système")}</h2>
      <div class="m3-list">
        <Line icon="dock_to_left" shape="cookie4" tone={2} title={tr("Zone de notification")} note={tr("Unison continue quand tu fermes la fenêtre.")}><Switch on={c.tray} label={tr("Zone de notification")} onchange={(on) => change(api.setTrayAndCookies(on, c.ytCookiesBrowser))} /></Line>
        <Line icon="sports_esports" shape="clover4" tone={1} title={tr("Présence Discord")} note={tr("Le titre, l'artiste, la pochette et la progression sur ton profil. Discord doit être ouvert.")}><Switch on={c.discordEnabled} label={tr("Présence Discord")} onchange={(on) => change(api.setDiscord(on))} /></Line>
      </div>

      <h2>{tr("Importer une liste")}</h2>
      <div class="m3-list"><Line icon="upload_file" shape="pentagon" title={tr("Fichier CSV d'un autre service")} note={tr("Un titre et un artiste par ligne, cherchés sur YouTube Music.")}>
        {#snippet below()}
          <div class="col"><label class="m3-field"><input bind:value={target} placeholder={tr("Nom de la playlist (vide = favoris)")} aria-label={tr("Nom de la playlist")} maxlength="60" /></label>
            <button class="m3-btn main" disabled={importing} onclick={() => file?.click()}>{importing ? tr("Import en cours…") : tr("Choisir un fichier")}</button><input bind:this={file} type="file" accept=".csv,text/csv,text/plain" onchange={pick} hidden />
            {#if report}<p role="status">{tr("{found} / {total} titres importés.", { found: report.found, total: report.total })}</p>{@render names("{n} introuvables", report.missing)}{@render names("{n} non cherchés, la connexion a coupé : réessaie pour ceux-là", report.failed, true)}{/if}</div>
        {/snippet}
      </Line></div>

      <h2>{tr("Sources")}</h2>
      <div class="m3-list">
        {#each sources as src (src.id)}<Line icon="dns" shape="cookie7" tone={2} title={src.name} note={src.base}><button class="m3-round" aria-label="{tr("Retirer")} {src.name}" title={tr("Retirer")} onclick={() => dropSource(src.id)}><Icon name="delete" /></button></Line>{/each}
        <Line icon="add" shape="cookie7" tone={3} title={tr("Ajouter un catalogue")} note={tr("L'adresse HTTPS d'un serveur « addon ». Il apparaît dans la recherche, et Unison n'exécute aucun code distant. À plusieurs, ses titres sont retrouvés sur YouTube Music pour ceux qui ne l'ont pas.")}>
          {#snippet below()}<form onsubmit={addSource}><label class="m3-field"><input bind:value={url} placeholder={tr("https://exemple.com/addon")} aria-label={tr("Adresse du catalogue")} /></label><button class="m3-btn" disabled={adding || !url.trim()}>{tr("Ajouter")}</button></form>{/snippet}
        </Line>
        <Line icon="cookie" shape="cookie9" tone={3} title={tr("Titres réservés aux adultes")} note={tr("yt-dlp peut utiliser les cookies de ton navigateur, uniquement quand un titre l'exige.")}>
          {#snippet below()}<div class="m3-chips">{#each BROWSERS as b}<button class="m3-chip" aria-pressed={c.ytCookiesBrowser === b} onclick={() => change(api.setTrayAndCookies(c.tray, b))}>{b ? b[0].toUpperCase() + b.slice(1) : tr("Aucun")}</button>{/each}</div>{/snippet}
        </Line>
      </div>

      <h2>{tr("À propos")}</h2>
      <div class="m3-list">
        <Line icon="system_update_alt" shape="softBurst" title="{tr("Unison pour PC")}{version ? ` ${version}` : ''}" note={tr("Logiciel libre, sous licence GPL-3.0.")}><button class="m3-btn low" onclick={() => update.check(true)} disabled={update.checking}>{update.checking ? tr("Recherche…#mise à jour") : tr("Mettre à jour")}</button></Line>
        <Line icon="info" shape="circle" tone={3} title="yt-dlp" note={tr("{command}. Garde-le à jour si la lecture s'arrête de fonctionner.", { command: c.ytDlp })} />
      </div>
    </div>
  </div>
{/if}

<style>
  .sets { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 22px; align-items: start; } .sets :global(h2) { margin: 30px 0 12px; } .sets > div > :global(h2:first-child) { margin-top: 0; }
  .me, .dots { background: var(--md-surface-container-high); padding: 20px 22px; } .m3-list > .me { display: flex; align-items: center; gap: 18px; border-radius: 30px 30px 8px 8px; } .me > div { flex: 1; min-width: 0; } .me b { color: #fff; font: 800 32px/1 var(--brand); } .me small { display: block; margin: 8px 0 0 18px; color: var(--md-on-surface-variant); }
  .m3-list > .dots { display: flex; flex-wrap: wrap; gap: 8px; color: #fff; border-radius: 8px 8px 30px 30px; } .dots button { border-radius: 50%; }
  .col { display: grid; gap: 8px; } form { display: flex; gap: 6px; } form .m3-field { flex: 1; min-width: 0; }
  summary { font-weight: 600; cursor: pointer; } ul { margin: 8px 0 0 20px; font-size: 14px; color: var(--md-on-surface-variant); user-select: text; }
  @container (max-width: 860px) { .sets { grid-template-columns: 1fr; } .sets > div + div > :global(h2:first-child) { margin-top: 30px; } }
</style>
