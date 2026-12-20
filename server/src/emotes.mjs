import { readdirSync, readFileSync, existsSync } from "node:fs";
import { join } from "node:path";

/**
 * Emotes: who is playing which one right now, and the custom emotes this
 * server hands out.
 *
 *   GET    /emotes/list               {emotes: [definition...]}  custom emotes for every client
 *   GET    /emotes/active?uuids=a,b   {now, plays: [{uuid, emote, at}]}  for the players you can see
 *   POST   /emotes/play  {emote}      Bearer: start one (replaces the one before)
 *   DELETE /emotes/play               Bearer: stop
 *
 * Plays live in memory only: an emote lasts seconds, and after a restart
 * nobody is mid-wave any more. Identity is the badges session token, the same
 * one the world tunnel takes.
 *
 * Custom emotes are JSON files (see EMOTES.md) in server/emotes/ of the
 * repository and in DATA_DIR/emotes/ on the machine; the client ships its
 * built-in ones itself.
 */
const ID = /^[a-z0-9_-]{1,32}$/;
const LONGEST_MS = 30_000;
const MIN_GAP_MS = 400;
const LIST_CACHE_MS = 30_000;

export function emotes({ identify, dirs = [], now = () => Date.now() }) {
  const plays = new Map();      // uuid (no dashes, lower case) -> {emote, at, until}
  const lastPlay = new Map();   // uuid -> ms, to keep a held key from flooding
  let listCache = null;
  let listAt = 0;

  function definitions() {
    if (listCache && now() - listAt < LIST_CACHE_MS) return listCache;
    const out = new Map();
    for (const dir of dirs) {
      if (!dir || !existsSync(dir)) continue;
      for (const file of readdirSync(dir)) {
        if (!file.endsWith(".json")) continue;
        try {
          const def = JSON.parse(readFileSync(join(dir, file), "utf8"));
          const clean = validate(def);
          if (clean) out.set(clean.id, clean);
        } catch { /* a broken file is skipped, not fatal */ }
      }
    }
    listCache = [...out.values()];
    listAt = now();
    return listCache;
  }

  function durationOf(id) {
    const def = definitions().find((d) => d.id === id);
    if (!def) return 10_000;
    return def.loop ? LONGEST_MS : Math.min(LONGEST_MS, Math.round(def.duration * 1000) + 500);
  }

  function sweep() {
    const t = now();
    for (const [uuid, play] of plays) if (play.until < t) plays.delete(uuid);
  }

  return {
    async fetch(request, path, url) {
      const method = request.method;
      if (path === "/list" && method === "GET") return json({ emotes: definitions() });

      if (path === "/active" && method === "GET") {
        sweep();
        const wanted = (url.searchParams.get("uuids") || "").split(",").map(key).filter(Boolean).slice(0, 100);
        const out = [];
        for (const uuid of wanted) {
          const play = plays.get(uuid);
          if (play) out.push({ uuid, emote: play.emote, at: play.at });
        }
        return json({ now: now(), plays: out });
      }

      if (path === "/play") {
        const token = (request.headers.get("Authorization") || "").replace(/^Bearer\s+/i, "");
        const me = identify(token);
        if (!me) return json({ ok: false, error: "sign in first" }, 401);
        const uuid = key(me.uuid);

        if (method === "DELETE") {
          plays.delete(uuid);
          return json({ ok: true });
        }
        if (method !== "POST") return json({ ok: false, error: "Not found" }, 404);

        const t = now();
        if (t - (lastPlay.get(uuid) || 0) < MIN_GAP_MS) return json({ ok: false, error: "too fast" }, 429);
        let body = {};
        try { body = await request.json(); } catch { /* empty body */ }
        const emote = String(body.emote || "").toLowerCase();
        if (!ID.test(emote)) return json({ ok: false, error: "bad emote id" }, 400);
        lastPlay.set(uuid, t);
        plays.set(uuid, { emote, at: t, until: t + durationOf(emote) });
        return json({ ok: true, at: t });
      }
      return json({ ok: false, error: "Not found" }, 404);
    },
    stats() { sweep(); return { playing: plays.size, custom: definitions().length }; },
  };
}

/** Keeps a definition only if it is one the client can play. */
export function validate(def) {
  if (!def || typeof def !== "object") return null;
  const id = String(def.id || "").toLowerCase();
  if (!ID.test(id)) return null;
  const duration = Number(def.duration);
  if (!(duration > 0 && duration <= 30)) return null;
  if (!Array.isArray(def.frames) || def.frames.length === 0 || def.frames.length > 200) return null;
  const parts = ["head", "body", "rightArm", "leftArm", "rightLeg", "leftLeg"];
  const frames = [];
  for (const f of def.frames) {
    const t = Number(f && f.t);
    if (!(t >= 0 && t <= duration)) return null;
    const frame = { t };
    for (const p of parts) {
      if (f[p] === undefined) continue;
      if (!Array.isArray(f[p]) || f[p].length !== 3 || !f[p].every((n) => Number.isFinite(Number(n)))) return null;
      frame[p] = f[p].map((n) => Math.max(-360, Math.min(360, Number(n))));
    }
    frames.push(frame);
  }
  return {
    id,
    name: String(def.name || id).slice(0, 24),
    duration,
    loop: Boolean(def.loop),
    frames,
  };
}

function key(uuid) {
  return String(uuid || "").replace(/-/g, "").toLowerCase();
}

function json(body, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}
