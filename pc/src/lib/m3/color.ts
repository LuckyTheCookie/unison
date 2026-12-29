import { argbFromRgb, Hct, hexFromArgb, QuantizerCelebi, SchemeVibrant, Score } from "@material/material-color-utilities";

/** Violet d'Unison : la teinte quand rien ne joue, ou quand la pochette est en noir et blanc. */
export const UNISON_SEED = 0xff8e4dff;
/** Sous cette vivacité, la pochette est tenue pour grise. */
const MIN_CHROMA = 14;

/**
 * Lance [run] avec le tirage fixe d'Android (java.util.Random, même graine). Sans lui, la bibliothèque regroupe les
 * couleurs au hasard et une même pochette change de teinte d'une fois à l'autre.
 */
function steady<T>(run: () => T): T {
  const random = Math.random;
  const mask = (1n << 48n) - 1n;
  let s = 0x42688n ^ 0x5deece66dn;
  Math.random = () => Number((s = (s * 0x5deece66dn + 0xbn) & mask) >> 17n) / 2 ** 31;
  try { return run(); } finally { Math.random = random; }
}

/** La couleur la plus marquante d'une image ([rgb] : trois octets par point), choisie comme dans l'app Android (CoverSeed.kt). */
export function seedOf(rgb: Uint8Array): number {
  const pixels: number[] = [];
  for (let i = 0; i + 2 < rgb.length; i += 3) pixels.push(argbFromRgb(rgb[i], rgb[i + 1], rgb[i + 2]));
  if (!pixels.length) return UNISON_SEED;
  const best = Score.score(steady(() => QuantizerCelebi.quantize(pixels, 64)), { desired: 1, fallbackColorARGB: UNISON_SEED })[0] ?? UNISON_SEED;
  return Hct.fromInt(best).chroma < MIN_CHROMA ? UNISON_SEED : best;
}

const ROLES = [
  "primary", "onPrimary", "primaryContainer", "onPrimaryContainer", "secondary", "onSecondary", "secondaryContainer", "onSecondaryContainer",
  "tertiary", "onTertiary", "tertiaryContainer", "onTertiaryContainer", "surface", "onSurface", "onSurfaceVariant", "outlineVariant",
  "surfaceContainerLow", "surfaceContainer", "surfaceContainerHigh", "surfaceContainerHighest", "error", "onError",
] as const;
export type Role = (typeof ROLES)[number];

/** Le nom de la variable CSS d'un rôle : `--md-on-primary`. */
export const cssName = (role: Role) => "--md-" + role.replace(/[A-Z]/g, (c) => "-" + c.toLowerCase());

/** La palette Material vive et sombre tirée de [seed], comme expressiveSkin sur Android. */
export function schemeOf(seed: number): Record<Role, string> {
  const s = new SchemeVibrant(Hct.fromInt(seed), true, 0, "2025");
  return Object.fromEntries(ROLES.map((r) => [r, hexFromArgb(s[r])])) as Record<Role, string>;
}
