// Tests the service with a local D1 database: `npm i --no-save miniflare@4 && node test.mjs` in this folder.
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { Miniflare } from "miniflare";

const here = (f) => readFileSync(new URL(f, import.meta.url), "utf8");
const mf = new Miniflare({ modules: true, script: here("_worker.js"), compatibilityDate: "2025-06-01", d1Databases: ["DB"], bindings: { SALT: "test" } });
const db = await mf.getD1Database("DB");
for (const s of here("schema.sql").replace(/^--.*$/gm, "").split(";").map((s) => s.trim()).filter(Boolean)) await db.prepare(s).run();

const song = "dQw4w9WgXcQ";
const key = (n) => `key-number-${n}-0123456789`;
const srt = (first) => `1\n00:00:20,000 --> 00:00:35,000\n${first}\n[غیر واضح تلاوت]\n\n2\n00:00:49,000 --> 00:01:30,000\nجے پیدا نہ ہوندے علی کعبے اندر\n\n3\n00:01:30,000 --> 00:01:34,000\n`;
async function call(method, path, { body, k, ip = "1.2.3.4" } = {}) {
  const r = await mf.dispatchFetch("http://x" + path, { method, headers: { "cf-connecting-ip": ip, ...(k ? { "x-lyrics-key": k } : {}), ...(body ? { "content-type": "application/json" } : {}) }, body: body && JSON.stringify(body) });
  return [r.status, await r.json()];
}
const put = (text, k, ip, s = song) => call("PUT", `/v1/songs/${s}`, { body: { text, title: "Manqabat", artist: "A", seconds: 1776 }, k, ip });
const items = async (s = song) => (await call("GET", `/v1/songs/${s}`))[1].items;

try {
  assert.deepEqual(await items(), []);
  const [st, one] = await put(srt("حیدریَم قلندر مست"), key(1), "1.1.1.1");
  assert.equal(st, 200);
  assert.equal((await items())[0].text, srt("حیدریَم قلندر مست").trim());
  // The same lyrics from someone else are kept once; other ones come after the first.
  assert.equal((await put(srt("حیدریَم قلندر مست"), key(2), "1.1.1.2"))[1].id, one.id);
  const two = (await put(srt("Another version"), key(3), "1.1.1.3"))[1];
  assert.deepEqual((await items()).map((i) => i.id), [one.id, two.id]);
  // Changing your own replaces them; nobody else's key can.
  assert.equal((await put(srt("Corrected"), key(1), "1.1.1.1"))[1].id, one.id);
  assert.match((await items())[0].text, /Corrected/);
  assert.equal((await call("DELETE", `/v1/songs/${song}`, { k: key(9) }))[1].removed, false);
  assert.equal((await items()).length, 2);
  // Reports: one per person; three hide it.
  for (const ip of ["2.0.0.1", "2.0.0.1", "2.0.0.1", "2.0.0.2"]) await call("POST", `/v1/lyrics/${one.id}/report`, { ip });
  assert.deepEqual((await items()).map((i) => i.id), [two.id, one.id]);
  await call("POST", `/v1/lyrics/${one.id}/report`, { ip: "2.0.0.3" });
  assert.deepEqual((await items()).map((i) => i.id), [two.id]);
  assert.equal((await call("POST", "/v1/lyrics/999/report"))[0], 200);
  // Taken back.
  assert.equal((await call("DELETE", `/v1/songs/${song}`, { k: key(3) }))[1].removed, true);
  assert.deepEqual(await items(), []);
  // What isn't lyrics is refused.
  for (const [bad, status] of [["just some words", 422], ["1\n00:00:20,000 --> 00:00:35,000\nVisit www.spam.example\n\n2\n00:00:36,000 --> 00:00:37,000\nx", 422], ["", 422],
    [srt("<b>x</b>").replace("00:00:20,000", "20"), 422], ["1\n00:00:20,000 --> 00:00:35,000\nOne line", 422], [srt("a".repeat(100_001)), 422], [srt("a\u0000b"), 422]])
    assert.equal((await put(bad, key(5), "3.0.0.1"))[0], status, bad.slice(0, 60));
  assert.equal((await put(srt("x"), "short", "3.0.0.1"))[0], 400);
  assert.equal((await put(srt("x"), key(5), "3.0.0.1", "not-a-video"+"!"))[0], 400);
  assert.equal((await call("PATCH", `/v1/songs/${song}`))[0], 405);
  assert.equal((await call("GET", "/v1/other"))[0], 404);
  // Too many from one address in a day.
  let last = 200;
  for (let i = 0; i < 61; i++) last = (await put(srt("Line " + i), key(7), "4.0.0.1"))[0];
  assert.equal(last, 429);
  assert.equal((await put(srt("Someone else"), key(8), "4.0.0.2"))[0], 200);
  // No address is stored as it is.
  const dump = JSON.stringify([(await db.prepare("SELECT * FROM uses").all()).results, (await db.prepare("SELECT * FROM reports").all()).results, (await db.prepare("SELECT * FROM lyrics").all()).results]);
  assert.ok(!/\b\d\.\d\.\d\.\d\b/.test(dump) && !dump.includes("key-number"));
  console.log("ok");
} finally { await mf.dispose(); }
