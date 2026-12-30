<script lang="ts">
  import { native, tr } from "../../i18n";
  import QRCode from "qrcode";
  import { goto } from "$app/navigation";
  import * as api from "$lib/api";
  import { blend } from "$lib/blend";
  import { intColor } from "$lib/format";
  import { player } from "$lib/player.svelte";
  import type { Member } from "$lib/types";
  import Head from "../Head.svelte";
  import Icon from "../Icon.svelte";
  import Line from "../Line.svelte";
  import Shape from "../Shape.svelte";
  import { shapeFor } from "../shapes";

  let link = $state("");
  let qr = $state("");
  let busy = $state(false);
  // Les champs dépendent de l'état : session ouverte, invité, refusé…
  const st = $derived(player.together as { state: string; joinUri?: string; hostName?: string; reason?: string });
  const members = $derived(player.snap.members);
  const blindTrack = $derived(!!player.current?.id.startsWith("blind:"));
  const mix = $derived(blend(player.snap));
  const problem = $derived(st.state === "rejected" ? native(st.reason ?? "") : st.state === "lost" ? tr("Connexion perdue avec l'hôte.") : "");

  /** Une action à la fois ; une erreur s'affiche en message. */
  async function run(action: () => Promise<unknown>) {
    if (busy) return;
    busy = true;
    try { await action(); } catch (e) { player.toast(String(e)); }
    busy = false;
  }

  $effect(() => {
    const uri = st.state === "hosting" ? st.joinUri : undefined;
    if (!uri) { qr = ""; return; }
    QRCode.toDataURL(uri, { margin: 1, width: 440, color: { dark: "#000000", light: "#ffffff" } }).then((u) => (qr = u)).catch(() => (qr = ""));
  });

  const join = () => run(async () => { await api.togetherJoin(link.trim()); link = ""; });
  async function paste() { try { link = await navigator.clipboard.readText(); } catch {} }
  function copy() { navigator.clipboard?.writeText(st.joinUri ?? ""); player.toast(tr("Lien copié")); }

  const contribute = () => run(async () => {
    const session = player.snap.sessionId;
    const tracks = (await api.favorites()).filter((t) => !t.id.startsWith("local:")).slice(0, 5);
    if (session !== player.snap.sessionId || !player.shared) return;
    if (tracks.length) await player.cmd({ t: "addMany", tracks });
    else player.toast(tr("Aucun favori partageable"));
  });
  const saveMix = () => run(async () => {
    if (!mix) return;
    const { tracks } = mix;
    await api.addToPlaylist(await api.createPlaylist("Unison Blend"), tracks);
    player.toast(tr("Unison Blend enregistré"));
  });
  const shared = $derived(mix ? [mix.percent !== null ? tr("{n} % des artistes choisis par plusieurs personnes", { n: mix.percent }) : "", mix.artists.length ? tr("Artistes en commun : {names}", { names: mix.artists.slice(0, 4).join(", ") }) : "", mix.common.length ? tr("Titres en commun : {names}", { names: mix.common.slice(0, 4).join(", ") }) : ""].filter(Boolean) : []);
</script>

{#snippet people(list: Member[])}
  <div class="people">{#each list as m (m.id)}<div class="who"><Shape shape={shapeFor(m.name)} size="92px" color={intColor(m.color)}><b>{m.name.slice(0, 1).toUpperCase()}</b></Shape><span class="ellipsis">{m.name}</span>{#if m.isHost}<small>{tr("Hôte")}</small>{/if}</div>{/each}</div>
{/snippet}
{#snippet together()}
  {#if members.length > 1 && !blindTrack}
    <h2>Unison Blend</h2>
    <div class="m3-list">
      <Line icon="library_add" shape="clover4" title={tr("Ajoutez chacun des titres")} note={tr("Le mix alterne vos choix, jusqu'à 10 par personne.")}><button class="m3-btn" disabled={busy} onclick={contribute}>{tr("Mes 5 premiers favoris")}</button></Line>
      {#if mix}<Line icon="group_fill" shape="heart" tone={1} title={tr("Votre mix : {n} titres", { n: mix.tracks.length })} note={shared.join(" · ")}><button class="m3-btn main" disabled={busy} onclick={saveMix}>{tr("Enregistrer")}</button></Line>{/if}
    </div>
  {/if}
{/snippet}

<Head title={tr("Ensemble")} shape="flower"><p class="lead">{tr("La même musique, au même instant, sur plusieurs appareils du même réseau.")}</p></Head>

{#if st.state === "hosting"}
  <div class="two">
    <div>
      <div class="m3-list">
        <Line icon="wifi" shape="cookie4" title={tr("Session ouverte")} note={members.length > 1 ? tr("{n} personnes écoutent ensemble", { n: members.length }) : tr("En attente d'invités")} />
        <Line icon="link" shape="cookie7" tone={2} title={tr("Copier le lien")} note={st.joinUri}><button class="m3-round" onclick={copy} aria-label={tr("Copier le lien")}><Icon name="content_copy" /></button></Line>
        <Line icon="trophy" shape="sunny" tone={1} title={tr("Blind test")} note={tr("Avec tous ceux qui sont là")}><button class="m3-btn" onclick={() => goto("/blind")}>{tr("Préparer")}</button></Line>
        <Line icon="logout" shape="pentagon" tone={3} title={tr("Fermer la session")} note={tr("Les invités seront déconnectés")}><button class="m3-btn low" disabled={busy} onclick={() => run(api.togetherLeave)}>{tr("Fermer")}</button></Line>
      </div>
      {@render together()}
    </div>
    <div class="invite">
      <h2>{tr("Invite tes amis")}</h2><p>{tr("Scanne ce code avec Unison sur Android.")}</p>
      {#if qr}<img src={qr} alt={tr("QR code de la session")} />{/if}
    </div>
  </div>
  <h2>{tr("Auditeurs")}</h2>{@render people(members)}
{:else if st.state === "guest"}
  <div class="m3-list">
    <Line icon="group_fill" shape="cookie4" title={tr("Tu écoutes avec {name}", { name: st.hostName ?? "" })} note={tr("La lecture reste calée sur l'hôte. Tu peux ajouter des titres à la file commune.")} />
    {#if player.current && !blindTrack}<Line icon="queue_music" shape="cookie7" tone={2} title={tr("Continuer ici")} note={tr("Quitter et remplacer ta file par celle du groupe, sans interrompre les autres.")}><button class="m3-btn" disabled={busy} onclick={() => run(api.togetherKeepQueue)}>{tr("Continuer ici")}</button></Line>{/if}
    <Line icon="logout" shape="pentagon" tone={3} title={tr("Quitter la session")}><button class="m3-btn low" disabled={busy} onclick={() => run(api.togetherLeave)}>{tr("Quitter")}</button></Line>
  </div>
  {@render together()}
  <h2>{tr("Auditeurs")}</h2>{@render people(members)}
{:else}
  <div class="cards">
    <section class="host">
      <Shape shape="cookie9" size="96px" color="var(--md-primary)" spin={30} steady><span class="mark on"><Icon name="wifi" size={46} /></span></Shape>
      <h2>{tr("Créer une session")}</h2><p>{tr("Tu deviens l'hôte : ta musique joue sur tous les appareils connectés, au même instant.")}</p>
      <button class="m3-btn huge inv" onclick={() => run(api.togetherHost)} disabled={busy}>{tr("Démarrer")}</button>
    </section>
    <section>
      <Shape shape="clover4" size="96px" color="var(--md-tertiary)"><span class="mark"><Icon name="link" size={46} /></span></Shape>
      <h2>{tr("Rejoindre")}</h2><p>{tr("Colle le lien reçu de l'hôte.")}</p>
      <label class="m3-field"><input bind:value={link} placeholder="unison://join?…" aria-label={tr("Lien de la session")} onkeydown={(e) => e.key === "Enter" && link.trim() && join()} /><button class="m3-round" onclick={paste} aria-label={tr("Coller")} title={tr("Coller")}><Icon name="content_paste" size={22} /></button></label>
      <button class="m3-btn huge" onclick={join} disabled={busy || !link.trim()}>{st.state === "joining" ? tr("Connexion…#session") : tr("Rejoindre")}</button>
      {#if problem}<p class="bad" role="alert">{problem}</p>{/if}
    </section>
  </div>
{/if}

<style>
  .lead { margin-top: 12px; font-size: 18px; color: var(--md-on-surface-variant); }
  .two { display: grid; grid-template-columns: minmax(0, 1.25fr) minmax(300px, 1fr); gap: 22px; align-items: start; }
  h2 { margin: 34px 0 14px; }
  .invite { display: flex; flex-direction: column; align-items: center; text-align: center; padding: 28px; border-radius: 40px; background: var(--md-primary-container); color: var(--md-on-primary-container); } .invite h2 { margin: 0 0 4px; } .invite img { width: min(260px, 100%); margin-top: 20px; border-radius: 28px; }
  .cards { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 16px; }
  section { display: flex; flex-direction: column; align-items: start; padding: 30px; border-radius: 40px; background: var(--md-surface-container-high); } section h2 { margin: 24px 0 8px; font-size: 34px; } section p { max-width: 44ch; } section :is(.m3-btn, .m3-field) { margin-top: 18px; } section .m3-field { align-self: stretch; } section .m3-btn { margin-top: auto; translate: 0 6px; } section p { margin-bottom: 22px; }
  .host { background: var(--md-primary-container); color: var(--md-on-primary-container); } .host .inv { background: var(--md-on-primary-container); color: var(--md-primary-container); }
  .mark { display: grid; place-items: center; height: 100%; color: var(--md-on-tertiary); } .mark.on { color: var(--md-on-primary); } .bad { margin: 20px 0 0; font-weight: 600; color: var(--md-error); }
  .people { display: flex; flex-wrap: wrap; gap: 22px; } .who { display: flex; flex-direction: column; align-items: center; width: 110px; font-weight: 600; text-align: center; } .who b { color: #fff; font: 800 40px/1 var(--brand); } .who span:not(:global(.shape)) { max-width: 100%; margin-top: 10px; } .who small { color: var(--md-on-surface-variant); }
  @container (max-width: 760px) { .two, .cards { grid-template-columns: 1fr; } }
</style>
