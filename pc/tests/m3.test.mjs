import { readdirSync } from "node:fs";
import { test, after } from "node:test";
import assert from "node:assert/strict";
import { createServer } from "vite";

// La bibliothèque de couleurs de Google n'a pas d'extensions dans ses imports : elle passe par Vite, comme dans l'app.
const vite = await createServer({ configFile: false, logLevel: "error", server: { middlewareMode: true, ws: false }, appType: "custom", optimizeDeps: { noDiscovery: true }, ssr: { noExternal: true } });
after(() => vite.close());
const load = (f) => vite.ssrLoadModule(`/src/lib/m3/${f}.ts`);
const { seedOf, schemeOf, cssName, UNISON_SEED } = await load("color");
const { SHAPES, shapeFor, decorFor, hash } = await load("shapes");
const { ICON_NAMES, icon } = await load("icons");
const { coverAt } = await load("covers");

const flat = (...rgb) => new Uint8Array(Array.from({ length: 96 * 96 }, () => rgb).flat());
const lum = (hex) => {
  const [r, g, b] = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255).map((v) => (v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4));
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};
const contrast = (a, b) => { const [x, y] = [lum(a), lum(b)].sort((p, q) => q - p); return (x + 0.05) / (y + 0.05); };

test("a vivid cover gives its colour, a grey or empty one Unison's violet", () => {
  assert.equal(seedOf(flat(200, 30, 60)), 0xffc81e3c);
  for (const grey of [flat(120, 120, 120), flat(0, 0, 0), flat(255, 255, 255), new Uint8Array()]) assert.equal(seedOf(grey), UNISON_SEED);
});

test("text stays readable on its background, whatever the hue", () => {
  const pairs = [["primary", "onPrimary"], ["primaryContainer", "onPrimaryContainer"], ["secondaryContainer", "onSecondaryContainer"],
    ["tertiary", "onTertiary"], ["tertiaryContainer", "onTertiaryContainer"], ["surface", "onSurface"], ["surfaceContainerHighest", "onSurface"],
    ["surfaceContainerHighest", "onSurfaceVariant"], ["surface", "primary"]];
  for (let h = 0; h < 360; h += 15) {
    const f = (n) => { const k = (n + h / 60) % 6; return Math.round(255 * (1 - Math.max(0, Math.min(k, 4 - k, 1)))); };
    const s = schemeOf(((0xff << 24) | (f(5) << 16) | (f(3) << 8) | f(1)) >>> 0);
    for (const [a, b] of pairs) assert.ok(contrast(s[a], s[b]) >= 4.5, `${a}/${b} à ${h}° : ${contrast(s[a], s[b]).toFixed(2)}`);
  }
});

test("css names follow the roles", () => assert.equal(cssName("onPrimaryContainer"), "--md-on-primary-container"));

test("every shape has the same number of points, so that one can become another", () => {
  const points = Object.values(SHAPES).map((s) => s.split(",").length);
  assert.equal(new Set(points).size, 1);
  for (const s of Object.values(SHAPES)) assert.match(s, /^polygon\([\d.% ,-]+\)$/);
});

test("the same key always gets the same shape, and Java's hash", () => {
  assert.equal(hash("abc"), 96354);
  assert.equal(hash("dQw4w9WgXcQ"), hash("dQw4w9WgXcQ"));
  for (const k of ["", "a", "dQw4w9WgXcQ", "é".repeat(400)]) {
    assert.ok(shapeFor(k) in SHAPES);
    assert.ok(decorFor(k).every((s) => s in SHAPES));
  }
});

test("every icon has a drawing and its frame", () => {
  assert.ok(ICON_NAMES.length > 50);
  for (const n of ICON_NAMES) { const i = icon(n); assert.match(i.box, /^[-\d]+( [-\d]+){3}$/); assert.match(i.path, /^[Mm]/); }
});

test("covers are resized only where YouTube can do it", () => {
  assert.equal(coverAt("https://lh3.googleusercontent.com/abc=w120-h120-l90-rj", 544), "https://lh3.googleusercontent.com/abc=w544-h544-l90-rj");
  assert.equal(coverAt("https://i.ytimg.com/vi/x/hq720.jpg", 544), "https://i.ytimg.com/vi/x/hq720.jpg");
  assert.equal(coverAt("asset://localhost/a.png", 544), "asset://localhost/a.png");
  assert.equal(coverAt(undefined, 10), "");
});

test("no component shares its name with a module, which Windows cannot tell apart", () => {
  const walk = (dir) => readdirSync(dir, { withFileTypes: true }).flatMap((f) => (f.isDirectory() ? walk(`${dir}/${f.name}`) : [`${dir}/${f.name}`]));
  const seen = new Map();
  for (const file of walk("src")) {
    const key = file.toLowerCase().replace(/\.(ts|js)$/, "");
    assert.ok(!seen.has(key), `${file} et ${seen.get(key)}`);
    seen.set(key, file);
  }
});

test("a cover always gives the same colour", () => {
  // Beaucoup de teintes proches : c'est là que le regroupement hésite.
  let n = 7;
  const next = () => (n = (n * 48271) % 2147483647) % 256;
  const rgb = Uint8Array.from({ length: 96 * 96 * 3 }, (_, i) => (next() + (i % 3) * 20) >> 1);
  const random = Math.random;
  const seeds = new Set(Array.from({ length: 6 }, () => seedOf(rgb)));
  assert.equal(seeds.size, 1);
  assert.equal(Math.random, random);
});
