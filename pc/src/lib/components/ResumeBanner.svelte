<script lang="ts">
  import { onMount } from "svelte";
  import { listen } from "@tauri-apps/api/event";
  import * as api from "$lib/api";
  import { player } from "$lib/player.svelte";
  import Cover from "$lib/components/Cover.svelte";
  import RemoteCard from "$lib/components/RemoteCard.svelte";

  let offer = $state<api.ResumeOffer | null>(null);
  /** Le titre dont on a fermé la proposition. */
  let dismissed = $state("");
  const shown = $derived(offer && offer.track.id !== dismissed && !player.playing && !player.shared ? offer : null);

  /** Les autres appareils ouverts, et l'heure à laquelle leur état est arrivé ici (leur position avance depuis). */
  let devices = $state<{ device: api.RemoteDevice; at: number }[]>([]);
  /** Appareil fermé avec ✕ → le titre qu'il jouait : il revient dès qu'il joue autre chose. */
  let closed = $state<Record<string, string>>({});
  let picked = $state<string | null>(null);
  let now = $state(Date.now());

  /** Les appareils à piloter : ceux qui jouent, ou, si rien ne joue ici, ceux qui ont un titre en pause. */
  const candidates = $derived(
    player.shared ? [] : devices.filter(({ device: d }) => d.track && (d.playing || !player.playing) && closed[d.id] !== d.track.id),
  );
  const current = $derived(candidates.find((c) => c.device.id === picked) ?? candidates[0] ?? null);
  const remote = $derived.by(() => {
    if (!current?.device.track) return null;
    const d = current.device;
    const track = d.track!;
    const advanced = d.playing ? d.positionMs + Math.max(0, now - current.at) : d.positionMs;
    return { ...d, track, positionMs: track.durationMs > 0 ? Math.min(advanced, track.durationMs) : advanced };
  });
  const ticking = $derived(!!current?.device.playing);

  async function check() {
    // Hors ligne ou pas connecté : on ne propose rien.
    try { offer = await api.resumeOffer(); } catch { offer = null; }
  }

  function receive(list: api.RemoteDevice[]) {
    const at = Date.now();
    // Un appareil qui s'en va laisse peut-être une écoute à reprendre.
    const left = devices.some(({ device }) => !list.some((d) => d.id === device.id));
    devices = list.map((device) => ({ device, at }));
    now = at;
    if (left) check();
  }

  onMount(() => {
    check();
    api.remoteDevices().then(receive).catch(() => {});
    const unlisten = listen<api.RemoteDevice[]>("remote-devices", (e) => receive(e.payload));
    return () => { unlisten.then((f) => f()); };
  });

  // On vient d'arrêter la musique ici : c'est le moment de proposer celle d'un autre appareil.
  let wasPlaying = player.playing;
  $effect(() => {
    const playing = player.playing;
    if (wasPlaying && !playing) check();
    wasPlaying = playing;
  });

  $effect(() => {
    if (!ticking) return;
    const id = setInterval(() => (now = Date.now()), 1000);
    return () => clearInterval(id);
  });

  async function resume() {
    // La position a pu avancer depuis l'affichage.
    await check();
    if (!offer) return;
    await api.resumePlay(offer);
    offer = null;
  }

  const clock = (ms: number) => `${Math.floor(ms / 60000)}:${String(Math.floor(ms / 1000) % 60).padStart(2, "0")}`;
</script>

<svelte:window onfocus={check} />

{#if remote}
  <RemoteCard
    device={remote}
    others={candidates.map((c) => ({ id: c.device.id, name: c.device.name }))}
    onpick={(id) => (picked = id)}
    onclose={() => (closed = { ...closed, [remote.id]: remote.track.id })}
  />
{:else if shown}
  <div class="resume glass">
    <Cover src={shown.track.cover} size="46px" radius={12} />
    <div class="text">
      <div class="muted small">{shown.live ? "En cours" : "Écouté"} sur {shown.deviceName} · {clock(shown.positionMs)}</div>
      <div class="title">{shown.track.title} <span class="muted">· {shown.track.artist}</span></div>
    </div>
    <button class="btn primary" onclick={resume}>Reprendre ici</button>
    <button class="btn ghost" aria-label="Ignorer" onclick={() => (dismissed = shown.track.id)}>✕</button>
  </div>
{/if}

<style>
  .resume { position: fixed; z-index: 31; right: 16px; bottom: calc(var(--player-h) + 28px); display: flex; align-items: center; gap: 14px; padding: 10px 12px; border-radius: 20px; max-width: min(560px, calc(100vw - var(--sidebar) - 40px)); }
  .text { min-width: 0; flex: 1; }
  .small { font-size: 12px; }
  .title { font-weight: 650; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
</style>
