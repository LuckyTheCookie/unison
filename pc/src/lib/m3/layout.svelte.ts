import { player } from "../player.svelte";

export type View = "queue" | "lyrics" | "devices" | "sleep";
const VIEWS: View[] = ["queue", "lyrics", "devices", "sleep"];
const saved = localStorage.getItem("m3.panel") as View;

/** Ce qui est ouvert autour du contenu : le menu déplié et le panneau de droite. */
class Shell {
  wide = $state(localStorage.getItem("m3.rail") === "1");
  panel = $state<View | null>(VIEWS.includes(saved) ? saved : null);

  toggleRail() {
    this.wide = !this.wide;
    localStorage.setItem("m3.rail", this.wide ? "1" : "0");
  }

  /** Ouvre [v] à droite, ou referme si c'est déjà lui. */
  toggle(v: View) {
    this.panel = this.panel === v ? null : v;
    localStorage.setItem("m3.panel", this.panel ?? "");
  }

  close() {
    this.panel = null;
    localStorage.setItem("m3.panel", "");
  }

  openPlayer() {
    if (player.current) player.nowPlayingOpen = true;
  }
}

export const shell = new Shell();
