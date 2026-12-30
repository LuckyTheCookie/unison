<script lang="ts">
  import { native, tr } from "../i18n";
  import { onMount } from "svelte";
  import { openUrl } from "@tauri-apps/plugin-opener";
  import * as api from "../api";
  import Icon from "./Icon.svelte";
  import Line from "./Line.svelte";
  import { dialog } from "./question.svelte";

  const PRIVACY_URL = "https://unison.lthb.fr/confidentialite/";
  let connected = $state<string | null>(null);
  let email = $state("");
  let password = $state("");
  let busy = $state(false);
  let syncing = $state(false);
  let message = $state("");
  /** Cet ordinateur garde la bibliothèque d'un autre compte : on attend le choix avant de synchroniser. */
  let otherAccount = $state(false);
  const ready = $derived(!busy && email.includes("@") && password.length >= 6);

  onMount(async () => {
    connected = await api.accountEmail().catch(() => null);
    if (connected) otherAccount = await api.syncOtherAccount().catch(() => false);
  });

  /** Le serveur limite la taille et le nombre des playlists : celles qu'il refuse sont nommées. */
  const synced = (r: api.SyncReport) =>
    r.refused.length ? tr("Bibliothèque à jour, sauf ces playlists, trop longues ou trop nombreuses pour le compte : {names}", { names: r.refused.join(", ") }) : tr("Bibliothèque à jour");

  async function sync(run: () => Promise<api.SyncReport> = api.syncNow) {
    syncing = true; message = "";
    try {
      const report = await run();
      otherAccount = report.otherAccount;
      if (!otherAccount) message = synced(report);
    } catch (e) { message = native(String(e)); }
    syncing = false;
  }

  /** Garde ici ce qui vient de l'autre compte, ou l'efface. */
  async function adopt(keep: boolean) {
    if (!keep && !(await dialog.ask({ title: tr("Effacer cette bibliothèque ?"), text: tr("Les favoris, les playlists et l'historique de l'autre compte seront effacés de cet ordinateur."), yes: tr("Effacer#bibliothèque"), danger: true }))) return;
    await sync(async () => ({ ...(await api.syncAdopt(keep)), otherAccount: false }));
  }

  async function submit(create: boolean) {
    if (!ready) return;
    busy = true; message = "";
    try {
      const signedIn = create ? await api.accountSignUp(email, password) : await api.accountSignIn(email, password);
      if (signedIn) { password = ""; connected = await api.accountEmail(); sync(); }
      else message = tr("Regarde tes e-mails : clique sur le lien reçu, puis reviens te connecter.");
    } catch (e) { message = native(String(e)); }
    busy = false;
  }

  async function signOut() {
    try { await api.accountSignOut(); connected = null; message = ""; } catch (e) { message = native(String(e)); }
  }

  async function remove() {
    if (!(await dialog.ask({ title: tr("Supprimer ton compte ?"), text: tr("Ton compte et tout ce qui a été synchronisé (historique, favoris, playlists) seront effacés du serveur, définitivement. Ce qui est sur cet ordinateur reste."), yes: tr("Supprimer définitivement"), danger: true }))) return;
    busy = true; message = "";
    try { await api.accountDelete(); connected = null; message = tr("Compte supprimé."); } catch (e) { message = native(String(e)); }
    busy = false;
  }
</script>

<h2>{tr("Compte Unison")}</h2>
<div class="m3-list">
  {#if connected}
    <Line icon="person_fill" shape="cookie9" title={connected} note={otherAccount ? tr("Cet ordinateur a encore la bibliothèque d'un autre compte (favoris, playlists, historique). Que veux-tu en faire ?") : tr("Ton historique, tes favoris et tes playlists se synchronisent avec tes autres appareils.")}>
      {#snippet below()}
        <div class="acts">
          {#if otherAccount}
            <button class="m3-btn main" disabled={syncing} onclick={() => adopt(true)}>{tr("L'ajouter à ce compte")}</button>
            <button class="m3-btn" disabled={syncing} onclick={() => adopt(false)}>{tr("L'effacer de cet ordinateur")}</button>
          {:else}<button class="m3-btn main" disabled={syncing} onclick={() => sync()}><Icon name="refresh" size={22} />{syncing ? tr("Synchronisation…") : tr("Synchroniser")}</button>{/if}
          <button class="m3-btn low" onclick={signOut}><Icon name="logout" size={22} />{tr("Se déconnecter")}</button>
        </div>
      {/snippet}
    </Line>
    <Line icon="delete" shape="pentagon" tone={3} title={tr("Supprimer mon compte")} note={tr("Efface aussi du serveur tout ce qui a été synchronisé.")}><button class="m3-btn low bad" disabled={busy} onclick={remove}>{busy ? tr("Suppression…") : tr("Supprimer")}</button></Line>
  {:else}
    <Line icon="person" shape="cookie9" title={tr("Pas de compte connecté")} note={tr("Le même que sur le téléphone, pour retrouver ta bibliothèque d'un appareil à l'autre. Sans compte, rien ne quitte ton ordinateur.")}>
      {#snippet below()}
        <form onsubmit={(e) => { e.preventDefault(); submit(false); }}>
          <label class="m3-field"><Icon name="mail" size={22} /><input type="email" bind:value={email} placeholder={tr("E-mail")} aria-label={tr("E-mail")} maxlength="120" autocomplete="username" /></label>
          <label class="m3-field"><Icon name="lock" size={22} /><input type="password" bind:value={password} placeholder={tr("Mot de passe (6 caractères minimum)")} aria-label={tr("Mot de passe")} maxlength="120" autocomplete="current-password" /></label>
          <div class="acts"><button class="m3-btn main" disabled={!ready}>{busy ? tr("Connexion…") : tr("Se connecter")}</button><button class="m3-btn low" type="button" disabled={!ready} onclick={() => submit(true)}>{tr("Créer un compte")}</button></div>
          <small>{tr("En créant un compte, tu acceptes la politique de confidentialité.")}</small>
        </form>
      {/snippet}
    </Line>
  {/if}
</div>
{#if message}<p role="status">{message}</p>{/if}
<button class="link" onclick={() => openUrl(PRIVACY_URL)}>{tr("Politique de confidentialité")}</button>

<style>
  .acts { display: flex; flex-wrap: wrap; gap: 6px; } form { display: grid; gap: 8px; } small { color: var(--md-on-surface-variant); } .bad { color: var(--md-error) !important; }
  p { margin: 12px 8px 0; user-select: text; } .link { margin: 10px 8px 0; font-weight: 600; color: var(--md-primary); border-radius: 8px; } .link:hover { text-decoration: underline; }
</style>
