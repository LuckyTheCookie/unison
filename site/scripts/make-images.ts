/// <reference types="bun" />
// Builds the favicon, touch icon and social preview from the logo and the screenshots.
// Run with `bun scripts/make-images.ts` after changing them (Google Chrome draws the preview).
import sharp from 'sharp';
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';
import { en } from '../src/i18n/en';
import { fr } from '../src/i18n/fr';

const root = join(import.meta.dir, '..');
const icon = await readFile(join(root, 'public/images/icon.svg'));

await sharp(icon, { density: 400 }).resize(180, 180).png().toFile(join(root, 'public/images/apple-touch-icon.png'));
// A PNG inside .ico is valid for every current browser.
const png32 = await sharp(icon, { density: 300 }).resize(32, 32).png().toBuffer();
const header = Buffer.alloc(22);
header.writeUInt16LE(0, 0);
header.writeUInt16LE(1, 2);
header.writeUInt16LE(1, 4);
header.writeUInt8(32, 6);
header.writeUInt8(32, 7);
header.writeUInt16LE(1, 10);
header.writeUInt16LE(32, 12);
header.writeUInt32LE(png32.length, 14);
header.writeUInt32LE(22, 18);
await writeFile(join(root, 'public/favicon.ico'), Buffer.concat([header, png32]));

// Social preview, drawn by headless Chrome so it uses the site's own fonts.
const file = (path: string) => pathToFileURL(join(root, path)).href;
const phone = (name: string, style: string) => `<div class="phone" style="${style}"><img src="${file(`src/assets/screens/${name}.jpg`)}"></div>`;
const ring = (cx: number, color: string) => `<circle cx="${cx}" cy="310" r="230" stroke="${color}"/>`;
const page = (first: string, second: string) => `<!doctype html><meta charset="utf-8"><style>
@font-face{font-family:M;src:url(${file('node_modules/@fontsource-variable/montserrat/files/montserrat-latin-wght-normal.woff2')});font-weight:100 900}
@font-face{font-family:F;src:url(${file('node_modules/@fontsource-variable/fredoka/files/fredoka-latin-wght-normal.woff2')});font-weight:300 700}
body{margin:0;width:1200px;height:630px;overflow:hidden;position:relative;background:radial-gradient(90% 90% at 75% 45%,#45157a,#1a0b3d 70%);color:#fff}
h1{position:absolute;left:70px;top:150px;margin:0;font:600 124px/1 F}p{position:absolute;left:76px;top:315px;margin:0;font:800 50px/1.15 M;letter-spacing:-.03em}
p b{display:block;color:#ff6fb5}p i{display:block;font-style:normal;color:#7fd8ff}
svg{position:absolute;left:500px;top:40px;width:760px}.phone{position:absolute;box-sizing:border-box;padding:9px;border-radius:36px;background:#0a0614;overflow:hidden}.phone img{display:block;width:100%;border-radius:28px}
</style><h1>Unison</h1><p><b>${first}</b><i>${second}</i></p>
<svg viewBox="80 30 840 560" fill="none" stroke-width="66">${ring(360, '#ff6fb5')}${ring(640, '#7fd8ff')}</svg>
${phone('home', 'width:220px;left:610px;top:190px')}${phone('lyrics', 'width:220px;left:930px;top:190px')}${phone('player', 'width:260px;left:750px;top:80px')}`;
const work = await mkdtemp(join(tmpdir(), 'unison-og-'));
for (const [name, dict] of [['og', en], ['og-fr', fr]] as const) {
  const [first, second] = dict.hero.headline;
  await writeFile(join(work, `${name}.html`), page(first, second));
  const shot = join(work, `${name}.png`);
  const chrome = Bun.spawnSync([
    process.env.CHROME ?? 'google-chrome-stable',
    '--headless=new',
    '--hide-scrollbars',
    '--allow-file-access-from-files',
    `--user-data-dir=${join(work, 'profile')}`,
    '--window-size=1200,630',
    '--virtual-time-budget=3000',
    `--screenshot=${shot}`,
    pathToFileURL(join(work, `${name}.html`)).href,
  ]);
  if (!chrome.success) throw new Error(chrome.stderr.toString());
  await sharp(shot).jpeg({ quality: 86 }).toFile(join(root, `public/images/${name}.jpg`));
}
await rm(work, { recursive: true, force: true });
console.log('images written');
