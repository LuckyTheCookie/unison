import { test } from "node:test";
import assert from "node:assert/strict";
import { build, songKey } from "../src/lib/smart.ts";
import { mix, spread } from "../src/lib/mix.ts";

// Les mêmes cas que SmartPlaylistsTest.kt et LibraryToolsTest.kt.
const DAY = 24 * 3_600_000;
const now = new Date(2026, 11, 23, 18, 0).getTime();
const track = (id, artist = `Artiste ${id}`) => ({ id, title: `Titre ${id}`, artist, album: "", cover: "", durationMs: 0, explicit: false });
const play = (id, playedAt) => ({ trackId: id, title: `Titre ${id}`, artist: `Artiste ${id}`, album: "", cover: "", durationMs: 0, playedAt });
const plays = (id, times, daysAgo = 2) => Array.from({ length: times }, (_, i) => play(id, now - daysAgo * DAY - i * 60_000));
const at = (id, hour, min = 0) => play(id, new Date(2026, 11, 10, hour, min).getTime());
const ids = (input) => Object.fromEntries(Object.entries(build(input, now)).map(([k, t]) => [k, t.map((x) => x.id)]));
const many = (list, f) => list.flatMap(f);

test("nothing without listening", () => assert.deepEqual(ids({}), {}));

test("the month ranks recent plays only", () => {
  const events = [...plays("a", 2), ...plays("b", 5), ...plays("c", 3), ...plays("d", 4), ...plays("once", 1), ...plays("old", 9, 40)];
  assert.deepEqual(ids({ events }).month, ["b", "d", "c", "a"]);
});

test("three tracks are not a playlist", () => assert.equal(ids({ events: many(["a", "b", "c"], (i) => plays(i, 2)) }).month, undefined));

test("forgotten favorites were played, but not lately", () => {
  const list = ["a", "b", "c", "d"];
  const events = [...many(list, (id) => plays(id, list.indexOf(id) + 1, 60)), ...plays("fresh", 1, 3)];
  const favorites = [...list, "fresh", "never", "elsewhere"].map((id) => track(id));
  const history = [{ track: track("elsewhere"), playedAt: now - DAY }];
  assert.deepEqual(ids({ events, favorites, history }).forgotten, ["d", "c", "b", "a"]);
});

test("discoveries are new, and played again", () => {
  const fresh = ["a", "b", "c", "d"];
  const recent = many([...fresh, "known"], (id) => plays(id, 2));
  assert.deepEqual(new Set(ids({ events: [...plays("known", 1, 90), ...recent] }).discoveries), new Set(fresh));
  // Journal commencé il y a deux jours : tout y est nouveau, rien n'est une découverte.
  assert.equal(ids({ events: recent }).discoveries, undefined);
});

test("classics come back on several days", () => {
  const over = (id, days, perDay) => many(Array.from({ length: days }, (_, d) => d + 1), (d) => plays(id, perDay, d));
  const events = [...over("a", 4, 2), ...over("b", 8, 3), ...over("c", 3, 1), ...over("d", 3, 2), ...plays("oneNight", 50, 1)];
  assert.deepEqual(ids({ events }).classics, ["b", "a", "d", "c"]);
});

test("the night follows local time", () => {
  const night = many([["a", 22], ["b", 23], ["c", 0], ["d", 4]], ([id, h]) => [at(id, h), at(id, h, 30)]);
  const around = [at("evening", 21, 59), at("evening", 21), at("morning", 5), at("morning", 5, 1)];
  assert.deepEqual(new Set(ids({ events: [...night, ...around] }).night), new Set(["a", "b", "c", "d"]));
});

test("unplayed skips everything heard", () => {
  const input = { events: plays("known", 1, 300), favorites: ["new", "old", "known"].map((i) => track(i)), playlisted: ["p1", "new", "p2", "seen"].map((i) => track(i)), history: [{ track: track("seen"), playedAt: now }] };
  assert.deepEqual(ids(input).unplayed, ["new", "old", "p1", "p2"]);
});

test("hidden tracks stay out", () => {
  const events = many(["a", "b", "c", "d", "e"], (id) => plays(id, 2));
  assert.deepEqual(new Set(ids({ events, hidden: new Set(["a"]) }).month), new Set(["b", "c", "d", "e"]));
});

test("a clip and its album version are the same song", () => {
  const key = (title, artist) => songKey({ ...track("x"), title, artist });
  assert.equal(key("Été (Clip officiel)", "Alice & Bob"), key("ete", "Alice"));
  assert.notEqual(key("Été", "Alice"), key("Été", "Bob"));
});

test("the mix takes each track once and respects its size", () => {
  const entries = [["1", "favorite"], ["1", "playlist"], ["2", "playlist"], ["4", "download"]].map(([id, from]) => ({ track: track(id), from }));
  assert.deepEqual(mix(entries).map((t) => t.id).sort(), ["1", "2", "4"]);
  assert.equal(mix(entries, Math.random, 2).length, 2);
  assert.deepEqual(mix([]), []);
});

test("a track kept in several places comes up more often", () => {
  const entries = [...["favorite", "playlist", "download"].map((from) => ({ track: track("loved"), from })), ...Array.from({ length: 9 }, (_, i) => ({ track: track(`d${i}`), from: "download" }))];
  let first = 0;
  for (let i = 0; i < 4000; i++) if (mix(entries, Math.random, 1)[0].id === "loved") first++;
  // 6,5 parts sur 20, contre une sur dix si tous se valaient.
  assert.ok(first > 1000 && first < 1600, `${first}`);
});

test("two tracks of an artist do not follow each other when avoidable", () => {
  const t = [track("1", "A"), track("2", "a"), track("3", "B"), track("4", "A")];
  assert.deepEqual(spread(t).map((x) => x.id), ["1", "3", "2", "4"]);
});
