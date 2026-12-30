import { test, after } from "node:test";
import assert from "node:assert/strict";
import { createServer } from "vite";
import { svelte } from "@sveltejs/vite-plugin-svelte";

const vite = await createServer({ configFile: false, logLevel: "error", plugins: [svelte({ configFile: false })], server: { middlewareMode: true, ws: false }, appType: "custom", optimizeDeps: { noDiscovery: true }, ssr: { noExternal: true } });
after(() => vite.close());
const { ClipCovers } = await vite.ssrLoadModule("/src/lib/clipCovers.svelte.ts");

const thumb = "https://i.ytimg.com/vi/7iNbnineUCI/hq720.jpg";
const album = "https://yt3.googleusercontent.com/a=w544-h544-l90-rj";
const clip = { id: "7iNbnineUCI", title: "A", artist: "B", album: "", cover: thumb, durationMs: 0, explicit: false };

test("a clip shows its album cover, after a single search", async () => {
  let n = 0;
  const c = new ClipCovers(async () => (n++, album));
  assert.equal(c.of(clip), "");
  assert.equal(c.of(clip), "");
  assert.equal(await c.find(clip), album);
  assert.equal(c.of(clip), album);
  assert.equal(n, 1);
});

test("a song keeps its cover without any search", () => {
  const c = new ClipCovers(() => assert.fail());
  assert.equal(c.of({ ...clip, cover: album }), album);
  assert.equal(c.of({ ...clip, id: "local:a" }), thumb);
  assert.equal(c.of(null), "");
});

test("without a sure song or a network, the clip keeps its picture", async () => {
  const none = new ClipCovers(async () => null);
  await none.find(clip);
  assert.equal(none.of(clip), thumb);
  let n = 0;
  const offline = new ClipCovers(async () => { n++; throw "réseau"; });
  assert.equal(await offline.find(clip), thumb);
  assert.equal(offline.of(clip), thumb);
  assert.equal(n, 1);
});
