<script lang="ts">
  import { tr } from "../i18n";
</script>

<div class="wait" role="status" aria-label={tr("Chargement")}><span></span></div>

<style>
  .wait { display: grid; place-items: center; padding: 72px; }
  span { width: 56px; height: 56px; background: var(--md-primary); clip-path: var(--sh-softBurst); animation: morph 3.6s var(--spring) infinite; }
  @keyframes morph { 0% { clip-path: var(--sh-softBurst); } 20% { clip-path: var(--sh-cookie9); transform: rotate(120deg); } 40% { clip-path: var(--sh-pentagon); transform: rotate(240deg); } 60% { clip-path: var(--sh-clover4); transform: rotate(420deg); } 80% { clip-path: var(--sh-sunny); transform: rotate(560deg); } 100% { clip-path: var(--sh-softBurst); transform: rotate(720deg); } }
</style>
