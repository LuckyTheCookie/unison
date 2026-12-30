<script lang="ts">
  import { LANGUAGES, tr, type Language } from "$lib/i18n";
  import { choice } from "$lib/i18n/choice.svelte";
  import { getVersion } from "@tauri-apps/api/app";
  import { update } from "$lib/update.svelte";
  import { onMount } from "svelte";
  import * as api from "$lib/api";
  import { player } from "$lib/player.svelte";
  import { colorInt, intColor } from "$lib/format";
  import type { Settings } from "$lib/types";
  import Account from "$lib/components/Account.svelte";
  import { look } from "$lib/m3/look.svelte";

  let s = $state<Settings | null>(null);
  const colors = ["#8b5cf6", "#ec4899", "#f97316", "#eab308", "#22c55e", "#06b6d4", "#3b82f6", "#ef4444"];
  const levels = [tr("Désactivé"), tr("Léger"), tr("Modéré"), tr("Fort"), tr("Très fort"), tr("Maximum")];
  let name = $state("");
  let importing = $state(false);
  let version = $state("");
  getVersion().then((v) => (version = v)).catch(() => {});
  let report = $state<api.ImportReport | null>(null);
  let target = $state("");
  let srcs = $state<api.SourceCfg[]>([]);
  let srcUrl = $state("");
  let srcBusy = $state(false);
  let browser = $state("");
  const browsers = ["", "firefox", "chrome", "chromium", "brave", "vivaldi", "edge"];
  onMount(async () => { s = await api.getSettings(); name = s.name; srcs = await api.sources(); browser = s.ytCookiesBrowser; });

  async function pick(e: Event) {
    const f = (e.currentTarget as HTMLInputElement).files?.[0];
    if (!f) return;
    importing = true; report = null;
    try { report = await api.importCsv(await f.text(), target.trim() || null); }
    catch (err) { player.toast(String(err)); }
    importing = false;
  }

  async function sys(tray: boolean) { s = await api.setTrayAndCookies(tray, browser); }

  async function addSrc() {
    if (!srcUrl.trim()) return;
    srcBusy = true;
    try { await api.addSource(srcUrl); srcUrl = ""; srcs = await api.sources(); player.toast(tr("Source ajoutée")); }
    catch (e) { player.toast(String(e)); }
    srcBusy = false;
  }

  async function discord(enabled: boolean) { s = await api.setDiscord(enabled); }

  async function saveProfile(color?: string) {
    if (!s) return;
    s = await api.setName(name || s.name, color ? colorInt(color) : s.color);
  }
</script>

<div class="page narrow">
  <div class="page-head"><h1>{tr("Paramètres")}</h1></div>

  {#if s}
    <Account />

    <section class="card glass">
      <h2>{tr("Profil")}</h2>
      <p class="muted">{tr("Ce nom et cette couleur sont montrés aux autres quand vous écoutez ensemble.")}</p>
      <div class="row">
        <input class="field" bind:value={name} onblur={() => saveProfile()} placeholder={tr("Ton nom")} maxlength="20" />
      </div>
      <div class="swatches">
        {#each colors as c}
          <button class="swatch" class:on={intColor(s.color).toLowerCase() === c} style="background:{c}" aria-label={c} onclick={() => saveProfile(c)}></button>
        {/each}
      </div>
    </section>

    <section class="card glass">
      <h2>{tr("Apparence")}</h2>
      <p class="muted">{tr("Le nouveau design, comme sur le téléphone : grandes formes, icônes grasses et couleurs de la pochette en cours.")}</p>
      <label class="toggle"><input type="checkbox" checked={look.material} onchange={(e) => look.set(e.currentTarget.checked)} /><span class="sw"></span>{tr("Interface Material 3 Expressive")}</label>
    </section>

    <section class="card glass">
      <h2>{tr("Langue")}</h2>
      <p class="muted">{tr("Sans choix, Unison suit la langue de l'ordinateur : français, ou anglais pour toutes les autres.")}</p>
      <div class="levels">
        <button class="chip" class:active={!choice.chosen} aria-pressed={!choice.chosen} onclick={() => choice.set(null)}>{tr("Langue de l'ordinateur")}</button>
        {#each Object.entries(LANGUAGES) as [l, label] (l)}<button class="chip" lang={l} class:active={choice.chosen === l} aria-pressed={choice.chosen === l} onclick={() => choice.set(l as Language)}>{label}</button>{/each}
      </div>
    </section>

    <section class="card glass">
      <h2>{tr("Lecture#réglages")}</h2>
      <p class="muted">{tr("Renforce les graves, avec un limiteur pour éviter la saturation.")}</p>
      <div class="levels">
        {#each levels as l, i}<button class="chip" class:active={player.bass === i} onclick={() => player.setBass(i)}>{l}</button>{/each}
      </div>
    </section>

    <section class="card glass">
      <h2>Discord</h2>
      <p class="muted">{tr("Affiche « Écoute Unison » sur ton profil Discord avec le titre, l'artiste, la pochette et la progression. Discord doit être ouvert.")}</p>
      <label class="toggle"><input type="checkbox" checked={s.discordEnabled} onchange={(e) => discord(e.currentTarget.checked)} /><span class="sw"></span>{tr("Activer la présence Discord")}</label>
    </section>

    <section class="card glass">
      <h2>{tr("Importer une liste")}</h2>
      <p class="muted">{tr("Un fichier CSV (titre, artiste) exporté d'un autre service. Chaque ligne est cherchée sur YouTube Music.")}</p>
      <input class="field" bind:value={target} placeholder={tr("Nom de la playlist (vide = favoris)")} maxlength="60" />
      <label class="btn file" class:busy={importing}>{importing ? tr("Import en cours…") : tr("Choisir un fichier CSV")}<input type="file" accept=".csv,text/csv,text/plain" onchange={pick} disabled={importing} hidden /></label>
      {#if report}
        <p class="rep">{tr("{found} / {total} titres importés.", { found: report.found, total: report.total })}</p>
        {#if report.missing.length}<details><summary class="muted">{tr("{n} introuvables", { n: report.missing.length })}</summary><ul>{#each report.missing.slice(0, 50) as m}<li class="muted">{m}</li>{/each}</ul></details>{/if}
        {#if report.failed.length}<details open><summary class="muted">{tr("{n} non cherchés, la connexion a coupé : réessaie pour ceux-là", { n: report.failed.length })}</summary><ul>{#each report.failed.slice(0, 50) as m}<li class="muted">{m}</li>{/each}</ul></details>{/if}
      {/if}
    </section>

    <section class="card glass">
      <h2>{tr("Sources importées")}</h2>
      <p class="muted">{tr("Ajoute un catalogue externe (adresse HTTPS d'un serveur « addon »). Il apparaît dans la recherche. Unison n'exécute aucun code distant. Dans une session partagée, les titres d'une source que les autres n'ont pas sont retrouvés sur YouTube Music.")}</p>
      <div class="join"><input class="field" bind:value={srcUrl} placeholder={tr("https://exemple.com/addon")} onkeydown={(e) => e.key === "Enter" && addSrc()} /><button class="btn primary" onclick={addSrc} disabled={srcBusy || !srcUrl.trim()}>{tr("Ajouter")}</button></div>
      {#each srcs as c (c.id)}
        <div class="src"><div><b>{c.name}</b><div class="muted small">{c.base}</div></div><button class="btn ghost" onclick={async () => { await api.removeSource(c.id); srcs = await api.sources(); }}>{tr("Retirer")}</button></div>
      {/each}
    </section>

    <section class="card glass">
      <h2>{tr("Système")}</h2>
      <label class="toggle"><input type="checkbox" checked={s.tray} onchange={(e) => sys(e.currentTarget.checked)} /><span class="sw"></span>{tr("Garder Unison dans la zone de notification à la fermeture")}</label>
    </section>

    <section class="card glass">
      <h2>{tr("Sources audio")}</h2>
      <p class="muted">{tr("Les flux YouTube Music sont résolus avec yt-dlp. Garde-le à jour s'il arrête de fonctionner.")}</p>
      <p class="muted">{tr("Titres réservés aux adultes : yt-dlp peut utiliser les cookies de ton navigateur, uniquement quand un titre l'exige.")}</p>
      <div class="chips">{#each browsers as b}<button class="chip" class:active={browser === b} onclick={() => { browser = b; sys(s!.tray); }}>{b || tr("Aucun")}</button>{/each}</div>
      <div class="kv"><span class="muted">{tr("Commande")}</span><code>{s.ytDlp}</code></div>
    </section>

    <section class="card glass about">
      <h2>{tr("À propos")}</h2>
      <p class="muted">{tr("Unison pour Linux · version {version} · logiciel libre sous licence GPL-3.0.", { version })}</p>
      <button class="btn" onclick={() => update.check(true)} disabled={update.checking}>{update.checking ? tr("Recherche…#mise à jour") : tr("Rechercher une mise à jour")}</button>
    </section>
  {/if}
</div>

<style>
  .narrow { max-width: 760px; margin: 0; }
  .card { padding: 26px; border-radius: 22px; margin-bottom: 18px; } .card h2 { margin-bottom: 4px; } .card p { margin-bottom: 16px; }
  .field { width: 100%; max-width: 360px; background: var(--surface); border: 1px solid var(--line); border-radius: 14px; padding: 12px 16px; font-weight: 650; outline: none; user-select: text; } .field:focus { border-color: var(--c1); }
  .swatches { display: flex; gap: 10px; margin-top: 16px; } .swatch { width: 34px; height: 34px; border-radius: 50%; border: 3px solid transparent; transition: transform 0.2s var(--ease); } .swatch:hover { transform: scale(1.12); } .swatch.on { border-color: #fff; box-shadow: 0 0 0 2px rgba(0,0,0,0.4) inset; }
  .levels { display: flex; flex-wrap: wrap; gap: 8px; }
  code { background: var(--surface-2); padding: 2px 8px; border-radius: 8px; font-size: 13px; user-select: text; }
  .file { margin-top: 12px; cursor: pointer; } .file.busy { opacity: 0.6; pointer-events: none; } .rep { margin-top: 14px; } details { margin-top: 8px; } details ul { margin: 8px 0 0 18px; font-size: 13px; user-select: text; }
  .toggle { display: flex; align-items: center; gap: 14px; margin-top: 14px; font-weight: 650; cursor: pointer; } .toggle input { display: none; }
  .sw { width: 42px; height: 25px; border-radius: 999px; background: var(--surface-3); position: relative; transition: background 0.25s; } .sw::after { content: ""; position: absolute; top: 3px; left: 3px; width: 19px; height: 19px; border-radius: 50%; background: #fff; transition: transform 0.3s var(--ease); } input:checked + .sw { background: var(--c1); } input:checked + .sw::after { transform: translateX(17px); }
  .chips { display: flex; flex-wrap: wrap; gap: 8px; margin: 4px 0 16px; }
  .join { display: flex; gap: 8px; } .src { display: flex; justify-content: space-between; align-items: center; padding: 12px 0; border-top: 1px solid var(--line); margin-top: 12px; } .small { font-size: 12px; user-select: text; }
  .kv { display: flex; gap: 14px; align-items: center; }
</style>
