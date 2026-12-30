// Stream Goat shared lyrics: lyrics a listener added to a song, for everyone else who plays it.
//
// GET    /v1/songs/{video id}          the lyrics shared for that song: {"items":[{"id","text"}]}, best first
// PUT    /v1/songs/{video id}          share lyrics: {"text","title","artist","seconds"} and an X-Lyrics-Key header
// DELETE /v1/songs/{video id}          take your own back (the same X-Lyrics-Key)
// POST   /v1/lyrics/{id}/report        these are wrong; after a few reports they're no longer handed out
//
// The key is random, made by the app for one song and kept on the uploader's device; only its hash is stored. Internet
// addresses are never stored: only a scrambled form (with the SALT secret), to count uploads per day.
// Bindings: DB (D1, see schema.sql), SALT (secret).

const SONG = /^[A-Za-z0-9_-]{11}$/;
const KEY = /^[A-Za-z0-9_-]{20,64}$/;
const TIME = /^\d{2,3}:\d{2}:\d{2},\d{3} --> \d{2,3}:\d{2}:\d{2},\d{3}$/;
const LINK = /https?:|www\.|\b[a-z0-9-]{2,}\.(com|net|org|me|io|ru|xyz|link|tv|info|app|site|online|shop)\b/i;
const MAX_TEXT = 100_000;      // characters
const MAX_BODY = 420_000;      // bytes (Urdu and Hindi take 2 to 3 per character)
const VERSIONS = 5;            // handed out for one song
const MAX_VERSIONS = 30;       // kept for one song
const PER_DAY = 60;            // uploads, removals and reports from one address
const HIDDEN_AT = 3;           // reports

const json = (body, status = 200, headers = {}) => new Response(JSON.stringify(body), {
  status, headers: { "content-type": "application/json; charset=utf-8", "x-content-type-options": "nosniff", "cache-control": "no-store", ...headers },
});
const no = (status, error) => json({ error }, status);

async function sha(text) {
  const d = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return [...new Uint8Array(d)].slice(0, 16).map((b) => b.toString(16).padStart(2, "0")).join("");
}

/** The sender's address; a home's whole IPv6 network counts as one. */
function address(request) {
  const ip = request.headers.get("cf-connecting-ip") || "0.0.0.0";
  return ip.includes(":") ? ip.split(":").slice(0, 4).join(":") : ip;
}

/** Counts one more use today; false when it's too many. */
async function allowed(request, env) {
  const day = Math.floor(Date.now() / 86_400_000);
  const who = await sha(`${env.SALT}|${day}|${address(request)}`);
  const row = await env.DB.prepare("INSERT INTO uses (who, day, n) VALUES (?1, ?2, 1) ON CONFLICT (who, day) DO UPDATE SET n = n + 1 RETURNING n").bind(who, day).first();
  if (row.n === 1) await env.DB.prepare("DELETE FROM uses WHERE day < ?1").bind(day).run();
  return row.n <= PER_DAY;
}

/** Lyrics as the apps send them (numbered lines with start and end times); why they can't be shared, or null. */
function problem(text) {
  if (typeof text !== "string" || !text.trim()) return "No lyrics";
  if (text.length > MAX_TEXT) return "Too long for a song's lyrics";
  if (/[\u0000-\u0008\u000b-\u001f\u007f]/.test(text)) return "Not lyrics";
  const cues = text.trim().split("\n\n");
  let words = 0;
  for (const cue of cues) {
    const rows = cue.split("\n");
    if (!/^\d{1,5}$/.test(rows[0]) || !TIME.test(rows[1] || "")) return "Only lyrics with times can be shared";
    if (rows.slice(2).some((r) => /\p{L}/u.test(r))) words++;
  }
  if (words < 2) return "Too short to share";
  if (LINK.test(text)) return "Lyrics with a web address in them aren't shared";
  return null;
}

const clip = (v, n) => (typeof v === "string" ? v.replace(/[\u0000-\u001f]/g, " ").trim().slice(0, n) : "");

async function find(song, env) {
  const { results } = await env.DB.prepare("SELECT id, text FROM lyrics WHERE song = ?1 AND reports < ?2 ORDER BY reports, id LIMIT ?3").bind(song, HIDDEN_AT, VERSIONS).all();
  return json({ items: results }, 200, { "cache-control": "public, max-age=120" });
}

async function share(song, request, env) {
  const key = request.headers.get("x-lyrics-key") || "";
  if (!KEY.test(key)) return no(400, "Bad request");
  if (Number(request.headers.get("content-length") || 0) > MAX_BODY) return no(413, "Too long for a song's lyrics");
  const raw = await request.text();
  if (raw.length > MAX_BODY) return no(413, "Too long for a song's lyrics");
  let body;
  try { body = JSON.parse(raw); } catch (e) { return no(400, "Bad request"); }
  const why = problem(body?.text);
  if (why) return no(422, why);
  if (!(await allowed(request, env))) return no(429, "That's a lot for one day: try again tomorrow");
  const text = body.text.trim();
  const [hash, owner] = [await sha(text), await sha(key)];
  const rows = (await env.DB.prepare("SELECT id, hash, owner FROM lyrics WHERE song = ?1").bind(song).all()).results;
  const mine = rows.find((r) => r.owner === owner);
  const same = rows.find((r) => r.hash === hash);
  if (same && same !== mine) {
    // Someone shared exactly these already: once is enough.
    if (mine) await remove(mine.id, env);
    return json({ id: same.id });
  }
  if (!mine && rows.length >= MAX_VERSIONS) return no(409, "This song has enough lyrics already");
  const title = clip(body.title, 200), artist = clip(body.artist, 200);
  const seconds = Number.isFinite(body.seconds) ? Math.min(Math.max(Math.round(body.seconds), 0), 86_400) : 0;
  const row = await env.DB.prepare(
    `INSERT INTO lyrics (song, text, hash, owner, title, artist, seconds, created) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)
     ON CONFLICT (song, owner) DO UPDATE SET reports = CASE WHEN hash = excluded.hash THEN reports ELSE 0 END,
       text = excluded.text, hash = excluded.hash, title = excluded.title, artist = excluded.artist, seconds = excluded.seconds RETURNING id`)
    .bind(song, text, hash, owner, title, artist, seconds, Date.now()).first();
  if (mine && mine.hash !== hash) await env.DB.prepare("DELETE FROM reports WHERE lyrics = ?1").bind(row.id).run();
  return json({ id: row.id });
}

async function remove(id, env) {
  await env.DB.batch([env.DB.prepare("DELETE FROM reports WHERE lyrics = ?1").bind(id), env.DB.prepare("DELETE FROM lyrics WHERE id = ?1").bind(id)]);
}

async function takeBack(song, request, env) {
  const key = request.headers.get("x-lyrics-key") || "";
  if (!KEY.test(key)) return no(400, "Bad request");
  if (!(await allowed(request, env))) return no(429, "That's a lot for one day: try again tomorrow");
  const row = await env.DB.prepare("SELECT id FROM lyrics WHERE song = ?1 AND owner = ?2").bind(song, await sha(key)).first();
  if (row) await remove(row.id, env);
  return json({ removed: !!row });
}

async function report(id, request, env) {
  if (!(await allowed(request, env))) return no(429, "That's a lot for one day: try again tomorrow");
  const who = await sha(`${env.SALT}|report|${id}|${address(request)}`);
  const added = await env.DB.prepare("INSERT OR IGNORE INTO reports (lyrics, who) SELECT id, ?2 FROM lyrics WHERE id = ?1").bind(id, who).run();
  if (added.meta.changes) await env.DB.prepare("UPDATE lyrics SET reports = reports + 1 WHERE id = ?1").bind(id).run();
  return json({ ok: true });
}

export default {
  async fetch(request, env) {
    const path = new URL(request.url).pathname;
    try {
      const song = path.match(/^\/v1\/songs\/([^/]+)$/)?.[1];
      if (song !== undefined) {
        if (!SONG.test(song)) return no(400, "Not a song");
        if (request.method === "GET") return await find(song, env);
        if (request.method === "PUT") return await share(song, request, env);
        if (request.method === "DELETE") return await takeBack(song, request, env);
        return no(405, "Method not allowed");
      }
      const id = path.match(/^\/v1\/lyrics\/(\d{1,12})\/report$/)?.[1];
      if (id !== undefined) return request.method === "POST" ? await report(Number(id), request, env) : no(405, "Method not allowed");
      if (path === "/") return new Response("Lyrics shared by Stream Goat listeners. https://github.com/sherazi5110/stream-goat\n", { headers: { "content-type": "text/plain; charset=utf-8" } });
      return no(404, "Not found");
    } catch (e) {
      console.error(e);
      return no(500, "Something went wrong: try again later");
    }
  },
};
