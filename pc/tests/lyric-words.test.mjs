import { test } from "node:test";
import assert from "node:assert/strict";
import { joinSyllables } from "../src/lib/lyricWords.ts";

const join = (...t) => joinSyllables(t.map((text) => ({ text }))).map((w) => w.map((p) => p.text).join("|"));

test("syllables of a word stay together, words do not", () => {
  assert.deepEqual(join("pas", "time ", "for ", "mu", "sic"), ["pas|time ", "for ", "mu|sic"]);
  assert.deepEqual(join("one", " two"), ["one", " two"]);
  assert.deepEqual(join(), []);
});

test("scripts without spaces, and endless words, can still be cut", () => {
  assert.deepEqual(join("君", "の", "名"), ["君", "の", "名"]);
  assert.deepEqual(join("a".repeat(20), "b".repeat(10)), ["a".repeat(20), "b".repeat(10)]);
});
