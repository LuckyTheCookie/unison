<script lang="ts">
  import { tr } from "../i18n";
  import { cssName, schemeOf, UNISON_SEED, type Role } from "./color";
  import Icon from "./Icon.svelte";
  import type { IconName } from "./icons";
  import { look } from "./look.svelte";
  import Shape from "./Shape.svelte";
  import { defineShapes, type ShapeName } from "./shapes";

  /** L'annonce de l'interface Material, montrée une seule fois. Elle en porte déjà le style, même par-dessus l'ancien design. */
  const show = (el: HTMLDialogElement) => {
    defineShapes(el.style);
    for (const [role, color] of Object.entries(schemeOf(UNISON_SEED))) el.style.setProperty(cssName(role as Role), color);
    el.showModal();
  };

  const rail: IconName[] = ["home_fill", "search", "library_music", "group"];
  const covers: { shape: ShapeName; icon: IconName; tone: string }[] = [
    { shape: "cookie9", icon: "music_note", tone: "primary" },
    { shape: "clover4", icon: "favorite_fill", tone: "tertiary" },
    { shape: "sunny", icon: "headphones_fill", tone: "secondary" },
  ];
  // Les noms entre astérisques passent en gras, quelle que soit leur place dans la phrase traduite.
  const advice = $derived(tr("Tu pourras toujours changer d'avis dans {settings}, puis {appearance}.", { settings: `*${tr("Paramètres")}*`, appearance: `*${tr("Apparence")}*` }).split("*"));
</script>

<!-- Échap garde l'interface actuelle ; un clic à côté ne ferme rien, il compterait pour une réponse. -->
<dialog class="m3" use:show oncancel={(e) => { e.preventDefault(); look.set(false); }} onkeydown={(e) => e.stopPropagation()} aria-labelledby="announce-title" aria-describedby="announce-text">
  <div class="hero" aria-hidden="true">
    <div class="decor"><Shape shape="softBurst" size="300px" color="var(--md-primary-container)" spin={60} /></div>
    <div class="app">
      <div class="rail">{#each rail as name, i}<span class:on={i === 0}><Icon {name} size={16} /></span>{/each}</div>
      <div class="screen">
        <i class="title"></i>
        <div class="covers">
          {#each covers as c}
            <div><Shape shape={c.shape} size="84px" color="var(--md-{c.tone}-container)"><span style="color:var(--md-on-{c.tone}-container)"><Icon name={c.icon} size={30} /></span></Shape><i></i><i class="short"></i></div>
          {/each}
        </div>
        <div class="bar"><Shape shape="cookie12" size="28px" color="var(--md-primary)" /><i></i><span class="play"><Icon name="play_arrow" size={18} /></span></div>
      </div>
    </div>
  </div>

  <div class="body">
    <span class="tag"><Icon name="auto_awesome" size={16} />{tr("Nouvelle version")}</span>
    <h2 id="announce-title">{tr("Unison a un nouveau thème")}</h2>
    <p id="announce-text">{tr("Voici Material 3 Expressive, le même style que sur le téléphone : de grandes formes, des icônes plus grasses et les couleurs de la pochette en cours.")}</p>
    <p class="note"><Icon name="settings" size={20} /><span>{#each advice as part, n}{#if n % 2}<b>{part}</b>{:else}{part}{/if}{/each}</span></p>
    <div class="acts">
      <button class="m3-btn low" onclick={() => look.set(false)}>{tr("Garder l'interface actuelle")}</button>
      <!-- svelte-ignore a11y_autofocus -->
      <button class="m3-btn main" autofocus onclick={() => look.set(true)}><Icon name="palette" size={20} />{tr("Activer le thème")}</button>
    </div>
  </div>
</dialog>

<style>
  dialog {
    --spring: linear(0, 0.281 6.7%, 0.723 12.9%, 1.017, 1.149 24.3%, 1.163, 1.129 32.8%, 1.017 43.1%, 0.974 53.8%, 1.003 76.9%, 1);
    --brand: "Bricolage", system-ui, sans-serif;
    font-family: "Flex", system-ui, sans-serif; font-feature-settings: normal; font-variation-settings: "ROND" 100; font-size: 15px; font-weight: 500;
    margin: auto; width: min(560px, calc(100vw - 40px)); max-height: calc(100vh - 32px); overflow: hidden auto; border: 0; border-radius: 36px; padding: 0;
    color: var(--md-on-surface); background: var(--md-surface-container-high); animation: pop 0.5s var(--spring);
  }
  dialog::backdrop { background: rgb(0 0 0 / 0.65); animation: fade 0.3s; }
  .hero { position: relative; display: grid; place-items: center; height: 246px; overflow: hidden; background: var(--md-secondary-container); }
  .decor { position: absolute; right: -60px; top: -90px; }
  .app { position: relative; display: flex; width: 424px; height: 214px; margin-top: 32px; border-radius: 24px 24px 0 0; overflow: hidden; background: var(--md-surface); box-shadow: 0 18px 50px rgb(0 0 0 / 0.4); }
  .rail { display: flex; flex-direction: column; align-items: center; gap: 6px; width: 54px; padding-top: 18px; color: var(--md-on-surface-variant); }
  .rail span { display: grid; place-items: center; width: 38px; height: 26px; border-radius: 13px; } .rail .on { background: var(--md-primary); color: var(--md-on-primary); }
  .screen { flex: 1; padding: 20px 20px 0 10px; }
  i { display: block; height: 7px; border-radius: 4px; background: var(--md-surface-container-highest); }
  .title { width: 130px; height: 16px; border-radius: 8px; background: var(--md-on-surface); }
  .covers { display: flex; gap: 24px; margin-top: 16px; } .covers i { width: 68px; margin-top: 8px; } .covers .short { width: 42px; margin-top: 5px; }
  .bar { display: flex; align-items: center; gap: 12px; height: 44px; margin-top: 12px; padding: 0 8px; border-radius: 22px; background: var(--md-surface-container-high); } .bar i { flex: 1; background: var(--md-primary); }
  .play { display: grid; place-items: center; width: 30px; height: 30px; border-radius: 11px; background: var(--md-primary); color: var(--md-on-primary); }
  .body { padding: 24px 28px 28px; }
  .tag { display: inline-flex; align-items: center; gap: 6px; padding: 5px 12px 5px 9px; border-radius: 14px; font-size: 13px; font-weight: 700; background: var(--md-tertiary-container); color: var(--md-on-tertiary-container); }
  h2 { margin-top: 12px; } p { margin-top: 8px; color: var(--md-on-surface-variant); }
  .note { display: flex; align-items: center; gap: 12px; margin-top: 16px; padding: 12px 16px; border-radius: 20px; background: var(--md-surface-container-highest); } .note b { color: var(--md-on-surface); font-weight: 700; }
  .acts { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 8px; margin-top: 22px; }
  @media (max-height: 680px) { .hero { height: 200px; } }
  @keyframes pop { from { transform: scale(0.85); opacity: 0; } }
  @keyframes fade { from { opacity: 0; } }
</style>
