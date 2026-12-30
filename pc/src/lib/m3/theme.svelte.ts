import { untrack } from "svelte";
import * as api from "../api";
import { clipCovers } from "../clipCovers.svelte";
import { player } from "../player.svelte";
import { cssName, schemeOf, seedOf, UNISON_SEED, type Role } from "./color";
import { coverAt } from "./covers";

const known = new Map<string, number>();

async function seedFor(cover: string): Promise<number> {
  const seen = known.get(cover);
  if (seen !== undefined) return seen;
  const seed = seedOf(new Uint8Array(await api.coverPixels(coverAt(cover, 120))));
  if (known.size > 200) known.clear();
  known.set(cover, seed);
  return seed;
}

let shown = 0;
function paint(seed: number) {
  if (seed === shown) return;
  shown = seed;
  const root = document.documentElement.style;
  for (const [role, color] of Object.entries(schemeOf(seed))) root.setProperty(cssName(role as Role), color);
}

/** Donne à l'interface les couleurs de la pochette en cours ; à appeler depuis le cadre Material. */
export function followCover() {
  // Tout de suite des couleurs, celles de la pochette suivent dès qu'elle est lue.
  if (!shown) paint(UNISON_SEED);
  const cover = $derived(player.current?.cover ?? "");
  $effect(() => {
    const track = cover && untrack(() => player.current);
    if (!track) return paint(UNISON_SEED);
    let gone = false;
    clipCovers.find(track).then(seedFor).then((s) => !gone && paint(s), () => !gone && paint(UNISON_SEED));
    return () => { gone = true; };
  });
}
