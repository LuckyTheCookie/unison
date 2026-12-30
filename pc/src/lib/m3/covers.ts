const SIZE = /=w\d+-h\d+[^/]*$/;

/** La même pochette, à la taille voulue quand YouTube sait la donner. */
export function coverAt(url: string | undefined, size: number): string {
  if (!url) return "";
  return /googleusercontent\.com|ggpht\.com/.test(url) ? url.replace(SIZE, `=w${size}-h${size}-l90-rj`) : url;
}
