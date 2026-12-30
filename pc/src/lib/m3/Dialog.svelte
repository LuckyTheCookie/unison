<script lang="ts">
  import { tr } from "../i18n";
  import { dialog } from "./question.svelte";
  const show = (el: HTMLDialogElement) => { el.showModal(); };
  const select = (el: HTMLInputElement) => { el.focus(); el.select(); };
</script>

{#if dialog.open}
  {@const q = dialog.open}
  <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_noninteractive_element_interactions -->
  <dialog use:show oncancel={(e) => { e.preventDefault(); dialog.answer(false); }} onclick={(e) => e.target === e.currentTarget && dialog.answer(false)} onkeydown={(e) => e.stopPropagation()} aria-label={q.title}>
    <form onsubmit={(e) => { e.preventDefault(); dialog.answer(true); }}><h2>{q.title}</h2>{#if q.text}<p>{q.text}</p>{/if}
      {#if q.field}<label class="m3-field"><input use:select bind:value={dialog.text} placeholder={q.field} aria-label={q.field} /></label>{/if}
      <div class="acts"><button class="m3-btn low" type="button" onclick={() => dialog.answer(false)}>{tr("Annuler")}</button><button class="m3-btn" class:main={!q.danger} class:danger={q.danger} disabled={!!q.field && !dialog.text.trim()}>{q.yes}</button></div></form>
  </dialog>
{/if}

<style>
  dialog { margin: auto; width: min(460px, calc(100vw - 40px)); border: 0; border-radius: 36px; padding: 0; color: var(--md-on-surface); background: var(--md-surface-container-high); animation: pop 0.4s var(--spring); }
  dialog::backdrop { background: rgb(0 0 0 / 0.6); }
  form { padding: 28px; } p { margin-top: 10px; color: var(--md-on-surface-variant); } .m3-field { margin-top: 20px; } .acts { display: flex; justify-content: flex-end; gap: 6px; margin-top: 26px; }
  .danger { background: var(--md-error); color: var(--md-on-error); }
  @keyframes pop { from { transform: scale(0.85); opacity: 0; } }
</style>
