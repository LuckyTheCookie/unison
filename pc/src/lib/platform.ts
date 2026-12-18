import { MediaQuery } from "svelte/reactivity";

/** iPhone ou iPad : l'appli iOS (la version de bureau ne tourne que sous Linux et Windows). */
export const ios = typeof navigator !== "undefined" && /iPhone|iPad|iPod/.test(navigator.userAgent);

/** Écran tactile sans souris : les actions cachées derrière le survol restent visibles, l'appui long ouvre le menu. */
export const touch = typeof matchMedia !== "undefined" && matchMedia("(hover: none)").matches;

/** Mise en page de téléphone (onglets en bas, mini lecteur), décidée par la largeur. */
export const MOBILE_QUERY = "(max-width: 760px)";

/** Vrai tant que la mise en page de téléphone s'applique (suit la largeur de la fenêtre). */
export const phone = new MediaQuery(MOBILE_QUERY, false);

/**
 * Sur iPhone, les onglets et le mini lecteur sont de vrais composants UIKit posés sur la page (verre « Liquid Glass »
 * d'iOS 26) : la page cache alors les siens, faits en HTML pour les fenêtres étroites d'ordinateur.
 */
export const native = { get chrome() { return ios && phone.current; } };

/** Les onglets du téléphone, comme sur Android : Accueil, Rechercher, Bibliothèque. */
export const TABS = ["/", "/search", "/library"] as const;

/** L'onglet dont relève une page, ou `null` (réglages, Ensemble…). */
export function tabOf(path: string): number | null {
  if (path === "/") return 0;
  if (path.startsWith("/search")) return 1;
  if (["/library", "/playlist", "/collection", "/wrapped", "/blind"].some((p) => path.startsWith(p))) return 2;
  return null;
}

/** Pages plein écran, sans onglets : un Wrapped et son quiz. */
export const fullscreen = (path: string) => path.startsWith("/wrapped/story") || path.startsWith("/wrapped/quiz");

/**
 * Appui long sur un élément (tactile) : `run` reçoit la position du doigt. Un déplacement annule (c'est un défilement),
 * et le clic qui suit l'appui est avalé pour ne pas lancer aussi l'action normale.
 */
export function longpress(el: HTMLElement, run: (x: number, y: number) => void) {
  let timer = 0, startX = 0, startY = 0, fired = false;
  const cancel = () => clearTimeout(timer);
  const down = (e: PointerEvent) => {
    if (e.pointerType === "mouse") return;
    fired = false; startX = e.clientX; startY = e.clientY;
    cancel();
    timer = window.setTimeout(() => { fired = true; navigator.vibrate?.(10); run(startX, startY); }, 480);
  };
  const move = (e: PointerEvent) => { if (Math.hypot(e.clientX - startX, e.clientY - startY) > 10) cancel(); };
  const click = (e: MouseEvent) => { if (fired) { e.preventDefault(); e.stopPropagation(); fired = false; } };
  const menu = (e: Event) => e.preventDefault();
  el.addEventListener("pointerdown", down);
  el.addEventListener("pointermove", move);
  el.addEventListener("pointerup", cancel);
  el.addEventListener("pointercancel", cancel);
  el.addEventListener("click", click, true);
  el.addEventListener("contextmenu", menu);
  return {
    update(next: (x: number, y: number) => void) { run = next; },
    destroy() {
      cancel();
      el.removeEventListener("pointerdown", down);
      el.removeEventListener("pointermove", move);
      el.removeEventListener("pointerup", cancel);
      el.removeEventListener("pointercancel", cancel);
      el.removeEventListener("click", click, true);
      el.removeEventListener("contextmenu", menu);
    },
  };
}
