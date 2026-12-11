import { test } from "node:test"
import assert from "node:assert/strict"
import { choose, resetTime } from "./server.js"

const rotation = ["a/x#high", "b/y#high"], last = ["c/z#high"], soon = Date.now() / 1000 + 600

test("keeps a model with quota and moves on from one without", () => {
  assert.equal(choose("a/x#high", {}, rotation, last), "a/x#high")
  assert.equal(choose("a/x#high", { "a/x#high": soon }, rotation, last), "b/y#high")
  assert.equal(choose("b/y#high", { "b/y#high": soon }, rotation, last), "a/x#high")
  assert.equal(choose("other/model", { "other/model": soon }, rotation, last), "other/model")
})

test("uses the last resort only while the rotation is out, and leaves it once one resets", () => {
  assert.equal(choose("a/x#high", { "a/x#high": soon, "b/y#high": soon }, rotation, last), "c/z#high")
  assert.equal(choose("c/z#high", { "b/y#high": soon }, rotation, last), "a/x#high")
  assert.equal(choose("a/x#high", { "a/x#high": soon, "b/y#high": soon, "c/z#high": soon }, rotation, last), null)
})

test("reads reset times", () => {
  const at = new Date(2026, 11, 11, 3, 20)
  assert.equal(resetTime("resets in 2h5m", at), at / 1000 + 7500)
  assert.equal(resetTime("You've hit your 5-hour limit · resets 3:50am (Europe/Istanbul)", at), new Date(2026, 11, 11, 3, 50) / 1000)
  assert.equal(resetTime("resets 1am (Europe/Istanbul)", at), new Date(2026, 11, 12, 1, 0) / 1000)
  assert.equal(resetTime("resets at 2026-12-11T05:00:00Z", at), Date.parse("2026-12-11T05:00:00Z") / 1000)
  assert.equal(resetTime("quota exhausted", at), at / 1000 + 1800)
  assert.equal(resetTime("You've reached your monthly Google AI Ultra allowance in third-party apps.", at), new Date(2027, 0, 1) / 1000)
})
