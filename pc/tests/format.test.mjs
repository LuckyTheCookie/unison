import { test } from "node:test";
import assert from "node:assert/strict";
import { ago } from "../src/lib/format.ts";

test("when a track was played", () => {
  const now = new Date(2026, 11, 29, 14, 0).getTime();
  const at = (...d) => ago(new Date(...d).getTime(), now);
  assert.equal(ago(now + 5_000, now), "à l'instant");
  assert.equal(at(2026, 11, 29, 13, 48), "il y a 12 min");
  assert.equal(at(2026, 11, 29, 0, 10), "il y a 13 h");
  assert.equal(at(2026, 11, 28, 23, 50), "hier");
  assert.equal(at(2026, 11, 23, 9), "mercredi");
  assert.equal(at(2026, 11, 4, 9), "4 déc.");
  assert.equal(at(2025, 11, 4, 9), "4 déc. 2025");
});
