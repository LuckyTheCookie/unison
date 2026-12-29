import { listen } from "@tauri-apps/api/event";
import * as api from "../api";

/** Les autres appareils du compte, et celui où joue la musique. */
class Remote {
  status = $state<api.RemoteStatus>({ target: null, devices: [] });
  target = $derived(this.status.devices.find((d) => d.id === this.status.target) ?? null);

  /** À appeler une fois par le cadre ; rend de quoi arrêter l'écoute. */
  follow() {
    api.remoteStatus().then((s) => (this.status = s), () => {});
    const un = listen<api.RemoteStatus>("remote-status", (e) => (this.status = e.payload));
    return () => { un.then((f) => f()); };
  }
}

export const remote = new Remote();
