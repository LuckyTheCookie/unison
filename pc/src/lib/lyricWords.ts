/** Écritures sans espaces entre les mots : là, une ligne peut se couper partout. */
const NO_SPACES = /[\p{Script=Han}\p{Script=Hiragana}\p{Script=Katakana}\p{Script=Thai}\p{Script=Lao}\p{Script=Khmer}]/u;
/** Au-delà, mieux vaut couper que déborder. */
const LONGEST = 24;

/** Les morceaux chantés qui forment un même mot (« com » + « ing »), à garder sur la même ligne. */
export function joinSyllables<T extends { text: string }>(pieces: T[]): T[][] {
  const words: T[][] = [];
  let length = 0;
  for (const p of pieces) {
    const before = words.at(-1)?.at(-1)?.text;
    const same = !!before && !!p.text && !/\s$/.test(before) && !/^\s/.test(p.text) && !NO_SPACES.test(before + p.text) && length + p.text.length <= LONGEST;
    if (same) words.at(-1)!.push(p);
    else { words.push([p]); length = 0; }
    length += p.text.length;
  }
  return words;
}
