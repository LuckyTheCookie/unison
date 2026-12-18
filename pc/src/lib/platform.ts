/** iPhone ou iPad : l'appli iOS (la version de bureau ne tourne que sous Linux et Windows). */
export const ios = typeof navigator !== "undefined" && /iPhone|iPad|iPod/.test(navigator.userAgent);

/** Écran tactile sans souris : les actions cachées derrière le survol restent visibles, l'appui long ouvre le menu. */
export const touch = typeof matchMedia !== "undefined" && matchMedia("(hover: none)").matches;

/** Mise en page de téléphone (onglets en bas, mini lecteur), décidée par la largeur. */
export const MOBILE_QUERY = "(max-width: 760px)";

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
